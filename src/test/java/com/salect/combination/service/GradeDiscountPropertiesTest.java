package com.salect.combination.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.salect.combination.domain.UnitPricing;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.ConfigDataApplicationContextInitializer;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

/** application.yml의 등급 할인율을 읽고, 값이 잘못되면 서버가 뜨지 않는지 확인한다. */
class GradeDiscountPropertiesTest {

    private final ApplicationContextRunner runner =
            new ApplicationContextRunner().withUserConfiguration(Config.class);

    @ParameterizedTest
    @CsvSource({
        ", 100000",
        "1, 100000",
        "2, 100000",
        "3, 99500",
        "4, 99000",
        "5, 98500",
        "6, 98000",
        "7, 97500",
        "8, 97000",
        "9, 96000"
    })
    @DisplayName("application.yml의 할인율로 등급마다 100,000원의 단가를 계산하고, 등급이 없으면 깎지 않는다")
    void unitPricingOf_usesApplicationYml(Integer grade, int unitPrice) {
        runner.withInitializer(new ConfigDataApplicationContextInitializer())
                .run(
                        context ->
                                assertThat(
                                                context.getBean(GradeDiscountProperties.class)
                                                        .unitPricingOf(grade)
                                                        .unitPrice(100_000, null))
                                        .isEqualTo(unitPrice));
    }

    @Test
    @DisplayName("0%와 100%, 소수 둘째 자리까지는 쓸 수 있다")
    void rates_boundaries_areAccepted() {
        run("0,100,0.01,0.010,99.99,0,0,0,0")
                .run(
                        context -> {
                            GradeDiscountProperties properties =
                                    context.getBean(GradeDiscountProperties.class);
                            assertThat(properties.unitPricingOf(2))
                                    .isEqualTo(new UnitPricing(10_000));
                            assertThat(properties.unitPricingOf(3)).isEqualTo(new UnitPricing(1));
                            assertThat(properties.unitPricingOf(4)).isEqualTo(new UnitPricing(1));
                            assertThat(properties.unitPricingOf(5))
                                    .isEqualTo(new UnitPricing(9_999));
                        });
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "",
                "0,0,0,0,0,0,0,0",
                "0,0,0,0,0,0,0,0,0,0",
                "0,0,0,0,0,0,0,0,-0.01",
                "0,0,0,0,0,0,0,0,100.01",
                "0,0,0,0,0,0,0,0,0.505",
                "0,0,0,0,0,0,0,0,abc",
                "0,0,0,0,,0,0,0,0"
            })
    @DisplayName("9개가 아니거나 0~100을 벗어나거나 소수 둘째 자리를 넘으면 서버가 뜨지 않는다")
    void rates_invalid_failsToStart(String rates) {
        run(rates).run(context -> assertThat(context).hasFailed());
    }

    @Test
    @DisplayName("할인율 설정이 없으면 서버가 뜨지 않는다")
    void rates_missing_failsToStart() {
        runner.run(context -> assertThat(context).hasFailed());
    }

    private ApplicationContextRunner run(String rates) {
        return runner.withPropertyValues("salect.musinsa-grade.discount-rates=" + rates);
    }

    @EnableConfigurationProperties(GradeDiscountProperties.class)
    static class Config {}
}
