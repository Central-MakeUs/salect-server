package com.salect.global.security;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.PrintWriter;
import java.io.StringWriter;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.context.ConfigDataApplicationContextInitializer;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

/** 서명 키가 없거나 약하면 서버가 뜨지 않는지, 실제 application*.yml까지 읽어 확인한다. */
class JwtConfigTest {

    private final ApplicationContextRunner contextRunner =
            new ApplicationContextRunner()
                    .withInitializer(new ConfigDataApplicationContextInitializer())
                    .withUserConfiguration(JwtConfig.class);

    @ParameterizedTest
    @ValueSource(strings = {"dev", "prod"})
    @DisplayName("dev·prod는 서명 키 환경변수가 없으면 시작하지 않는다")
    void context_deployedWithoutSecret_failsToStart(String profile) {
        contextRunner
                .withPropertyValues("spring.profiles.active=" + profile)
                .run(context -> assertThat(context).hasFailed());
    }

    @Test
    @DisplayName("서명 키가 32바이트보다 짧으면 시작하지 않고, 오류에 키를 노출하지 않는다")
    void context_shortSecret_failsWithoutLeakingSecret() {
        String shortSecret = "only-31-bytes-long-secret-value";
        contextRunner
                .withPropertyValues("spring.profiles.active=prod", "JWT_SECRET=" + shortSecret)
                .run(
                        context -> {
                            assertThat(context).hasFailed();
                            StringWriter trace = new StringWriter();
                            context.getStartupFailure().printStackTrace(new PrintWriter(trace));
                            assertThat(trace.toString())
                                    .contains("32바이트")
                                    .doesNotContain(shortSecret);
                        });
    }

    @Test
    @DisplayName("prod도 32바이트 이상의 키를 환경변수로 넣으면 시작한다")
    void context_validSecret_starts() {
        contextRunner
                .withPropertyValues(
                        "spring.profiles.active=prod",
                        "JWT_SECRET=exactly-32-bytes-long-secret-val")
                .run(context -> assertThat(context).hasNotFailed());
    }
}
