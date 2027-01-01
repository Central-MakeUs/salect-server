package com.salect.terms.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

/** 약관 설정이 잘못되면 동의를 잘못 받지 않도록 서버가 뜨지 않는지 확인한다. */
class TermsPropertiesTest {

    private static final List<String> VALID =
            List.of(
                    "items[0].type=SERVICE",
                    "items[0].version=1",
                    "items[0].title=service",
                    "items[0].url=https://example.com/service",
                    "items[0].required=true",
                    "items[0].is-agreement-needed=true",
                    "items[1].type=AGE_OVER_14",
                    "items[1].version=1",
                    "items[1].title=age",
                    "items[1].required=true",
                    "items[1].is-agreement-needed=true",
                    "items[2].type=BENEFIT_NOTIFICATION",
                    "items[2].version=1",
                    "items[2].title=benefit",
                    "items[2].required=false",
                    "items[2].is-agreement-needed=true",
                    "items[3].type=PRIVACY",
                    "items[3].version=1",
                    "items[3].title=privacy",
                    "items[3].required=false",
                    "items[3].is-agreement-needed=false");

    @Test
    @DisplayName("종류마다 하나씩 있으면 링크가 없는 항목이 있어도 시작한다")
    void valid_starts() {
        runner(VALID).run(context -> assertThat(context).hasNotFailed());
    }

    @Test
    @DisplayName("약관 설정이 비어 있으면 시작에 실패한다")
    void empty_failsToStart() {
        runner(List.of()).run(context -> assertThat(context).hasFailed());
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 1, 2, 3})
    @DisplayName("빠진 종류가 있으면 시작에 실패한다")
    void missingType_failsToStart(int missing) {
        List<String> properties = new ArrayList<>();
        for (String property : VALID) {
            int index = property.charAt("items[".length()) - '0';
            if (index != missing) {
                // 번호가 비면 그것만으로 실패하므로 뒤를 당긴다
                int shifted = index > missing ? index - 1 : index;
                properties.add("items[" + shifted + property.substring("items[0".length()));
            }
        }

        runner(properties).run(context -> assertThat(context).hasFailed());
    }

    @ParameterizedTest
    @CsvSource({
        "동의를 받지 않는데 필수, items[3].required=true",
        "동의를 받지 않는 혜택 알림, items[2].is-agreement-needed=false",
        "필수인 혜택 알림, items[2].required=true",
        "선택인 이용약관, items[0].required=false",
        "선택인 나이 확인, items[1].required=false",
        "동의를 받는 개인정보 처리방침, items[3].is-agreement-needed=true",
        "빈 링크, items[0].url=",
        "빈 제목, items[0].title=",
        "빈 버전, items[0].version="
    })
    @DisplayName("값이 잘못되면 시작에 실패한다")
    void invalidValue_failsToStart(String description, String property) {
        runner(VALID)
                .withPropertyValues("salect.terms." + property)
                .run(context -> assertThat(context).as(description).hasFailed());
    }

    @Test
    @DisplayName("같은 종류가 두 번 있으면 시작에 실패한다")
    void duplicatedType_failsToStart() {
        runner(VALID)
                .withPropertyValues(
                        "salect.terms.items[4].type=SERVICE",
                        "salect.terms.items[4].version=2",
                        "salect.terms.items[4].title=service",
                        "salect.terms.items[4].is-agreement-needed=true")
                .run(context -> assertThat(context).hasFailed());
    }

    private static ApplicationContextRunner runner(List<String> properties) {
        return new ApplicationContextRunner()
                .withUserConfiguration(Config.class)
                .withPropertyValues(
                        properties.stream()
                                .map(property -> "salect.terms." + property)
                                .toArray(String[]::new));
    }

    @EnableConfigurationProperties(TermsProperties.class)
    static class Config {}
}
