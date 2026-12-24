package com.salect.auth.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;

import com.salect.global.config.ClockConfig;
import com.salect.wishlist.service.WishlistService;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.test.context.ConfigDataApplicationContextInitializer;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.validation.autoconfigure.ValidationAutoConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;

/** 데모 로그인을 켰는데 설정이 틀리면 서버가 뜨지 않는지, 실제 application.yml까지 읽어 확인한다. */
@ExtendWith(OutputCaptureExtension.class)
class DemoLoginConfigurationTest {

    private static final String PASSWORD = "test-only-password-0123456789";
    private static final String ITEM =
            "{\"brand\": \"브랜드\", \"name\": \"니트\", \"category\": \"TOP\","
                    + " \"subCategory\": \"니트\", \"salePrice\": 10000}";

    private final ApplicationContextRunner contextRunner =
            new ApplicationContextRunner()
                    .withInitializer(new ConfigDataApplicationContextInitializer())
                    .withUserConfiguration(DemoLoginConfiguration.class);

    @Test
    @DisplayName("환경변수가 하나도 없으면 꺼진 채로 서버가 뜬다")
    void context_withoutVariables_startsDisabled() {
        contextRunner.run(
                context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context.getBean(DemoLoginProperties.class).enabled()).isFalse();
                });
    }

    @Test
    @DisplayName("꺼져 있으면 나머지 값이 틀려도 서버가 뜬다")
    void context_disabledWithInvalidValues_starts() {
        run("false", "", "short", "not json").run(context -> assertThat(context).hasNotFailed());
    }

    @ParameterizedTest
    @ValueSource(ints = {1, 20})
    @DisplayName("켜고 값이 모두 맞으면 예시 상품 1개부터 20개까지 서버가 뜬다")
    void context_validValues_starts(int itemCount) {
        run("true", "test-reviewer", PASSWORD, items(itemCount))
                .run(context -> assertThat(context).hasNotFailed());
    }

    @ParameterizedTest
    @CsvSource({"0", "11", "101"})
    @DisplayName("아이디가 추측하기 쉽게 짧거나 로그인 요청에 쓸 수 없게 길면 서버가 뜨지 않는다")
    void context_invalidId_failsToStart(int length) {
        assertFails(run("true", "a".repeat(length), PASSWORD, items(1)), "DEMO_LOGIN_ID");
    }

    @ParameterizedTest
    @CsvSource({"0", "19", "101"})
    @DisplayName("비밀번호가 20자보다 짧거나 100자보다 길면 서버가 뜨지 않는다")
    void context_invalidPassword_failsToStart(int length) {
        String password = "Zq7".repeat(40).substring(0, length);

        assertFails(run("true", "test-reviewer", password, items(1)), "DEMO_LOGIN_PASSWORD");
        if (length > 0) {
            assertThat(failureOf(run("true", "test-reviewer", password, items(1))))
                    .doesNotContain(password);
        }
    }

    @Test
    @DisplayName("비밀번호는 20자부터 쓸 수 있다")
    void context_shortestPassword_starts() {
        run("true", "a".repeat(12), "p".repeat(20), items(1))
                .run(context -> assertThat(context).hasNotFailed());
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "",
                "not json",
                "null",
                "[]",
                "{}",
                "[null]",
                "[{\"name\": \"니트\", \"category\": \"NOPE\", \"salePrice\": 10000}]",
                "[{\"name\": \"니트\", \"subcategory\": \"오타\", \"salePrice\": 10000}]",
                "[{\"name\": \" \", \"category\": \"TOP\", \"salePrice\": 10000}]",
                "[{\"name\": \"니트\", \"category\": \"TOP\"}]",
                "[{\"name\": \"니트\", \"category\": \"TOP\", \"salePrice\": 0}]",
                "[{\"name\": \"니트\", \"category\": \"TOP\", \"salePrice\": 100.5}]"
            })
    @DisplayName("예시 상품의 형식이나 값이 틀리면 서버가 뜨지 않는다")
    void context_invalidItems_failsToStart(String items) {
        assertFails(run("true", "test-reviewer", PASSWORD, items), "DEMO_LOGIN_ITEMS");
    }

    @Test
    @DisplayName("예시 상품이 20개를 넘으면 서버가 뜨지 않는다")
    void context_tooManyItems_failsToStart() {
        assertFails(run("true", "test-reviewer", PASSWORD, items(21)), "DEMO_LOGIN_ITEMS");
    }

    @ParameterizedTest
    @ValueSource(strings = {"Zq7Zq7Zq7Zq7Zq7Zq7Z", PASSWORD})
    @DisplayName("설정이 틀려 서버가 멈출 때 로그에도 비밀번호가 나오지 않는다")
    void application_failsToStart_doesNotLogPassword(String password, CapturedOutput output) {
        assertThatThrownBy(
                        () ->
                                new SpringApplicationBuilder(DemoLoginConfiguration.class)
                                        .web(WebApplicationType.NONE)
                                        .run(
                                                "--DEMO_LOGIN_ENABLED=true",
                                                "--DEMO_LOGIN_ID=test-reviewer",
                                                "--DEMO_LOGIN_PASSWORD=" + password,
                                                "--DEMO_LOGIN_ITEMS=not json"))
                .isInstanceOf(Exception.class);

        assertThat(output.getAll()).contains("DEMO_LOGIN_").doesNotContain(password);
    }

    @Test
    @DisplayName("설정 객체를 문자열로 바꿔도 비밀번호가 나오지 않는다")
    void toString_hidesPassword() {
        assertThat(new DemoLoginProperties(true, "test-reviewer", PASSWORD, items(1)).toString())
                .doesNotContain(PASSWORD);
    }

    private ApplicationContextRunner run(String enabled, String id, String password, String items) {
        return contextRunner.withPropertyValues(
                "DEMO_LOGIN_ENABLED=" + enabled,
                "DEMO_LOGIN_ID=" + id,
                "DEMO_LOGIN_PASSWORD=" + password,
                "DEMO_LOGIN_ITEMS=" + items);
    }

    private static void assertFails(ApplicationContextRunner runner, String variable) {
        assertThat(failureOf(runner)).contains(variable);
    }

    private static String failureOf(ApplicationContextRunner runner) {
        StringWriter trace = new StringWriter();
        runner.run(
                context -> {
                    assertThat(context).hasFailed();
                    context.getStartupFailure().printStackTrace(new PrintWriter(trace));
                });
        return trace.toString();
    }

    private static String items(int count) {
        return IntStream.range(0, count)
                .mapToObj(i -> ITEM)
                .collect(Collectors.joining(",", "[", "]"));
    }

    // @Configuration을 달면 이 패키지를 스캔하는 다른 테스트에 가짜 빈이 섞인다
    @Import({DemoWishlist.class, ClockConfig.class, ValidationAutoConfiguration.class})
    static class DemoLoginConfiguration {

        @Bean
        WishlistService wishlistService() {
            return mock(WishlistService.class);
        }
    }
}
