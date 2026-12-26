package com.salect.combination.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.salect.combination.dto.SampleCombinationItemRequest;
import com.salect.wishlist.domain.ProductCategory;
import java.io.PrintWriter;
import java.io.StringWriter;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.test.context.ConfigDataApplicationContextInitializer;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.validation.autoconfigure.ValidationAutoConfiguration;
import org.springframework.context.annotation.Import;

/** 예시 상품 설정을 읽고, 틀리면 서버가 뜨지 않는지 실제 application.yml까지 읽어 확인한다. */
@ExtendWith(OutputCaptureExtension.class)
class SampleProductsConfigurationTest {

    private final ApplicationContextRunner contextRunner =
            new ApplicationContextRunner()
                    .withInitializer(new ConfigDataApplicationContextInitializer())
                    .withUserConfiguration(SampleProductsConfiguration.class);

    @Test
    @DisplayName("환경 변수가 없으면 예시 상품 없이 서버가 뜨고 예산은 100,000원이다")
    void context_withoutVariable_startsWithoutItems() {
        contextRunner.run(
                context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context.getBean(SampleProducts.class).items()).isEmpty();
                    assertThat(context.getBean(SampleCombinationProperties.class).budget())
                            .isEqualTo(100_000);
                });
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "  ", "[]"})
    @DisplayName("값이 비어 있으면 예시 상품 없이 서버가 뜬다")
    void context_emptyItems_startsWithoutItems(String items) {
        run(items)
                .run(
                        context -> {
                            assertThat(context).hasNotFailed();
                            assertThat(context.getBean(SampleProducts.class).items()).isEmpty();
                        });
    }

    @Test
    @DisplayName("적은 순서대로 읽고, 이름은 담을 때와 같이 정리하며 분류가 없으면 ETC다")
    void context_validItems_areReadInOrder() {
        run("[{\"brand\": \" \", \"name\": \" 가짜  니트 \", \"salePrice\": 10000},"
                        + " {\"brand\": \"브랜드\", \"name\": \"가짜 바지\", \"category\": \"PANTS\","
                        + " \"salePrice\": 20000, \"couponPrice\": 19000}]")
                .run(
                        context ->
                                assertThat(context.getBean(SampleProducts.class).items())
                                        .containsExactly(
                                                new SampleCombinationItemRequest(
                                                        null,
                                                        "가짜 니트",
                                                        ProductCategory.ETC,
                                                        10_000,
                                                        null),
                                                new SampleCombinationItemRequest(
                                                        "브랜드",
                                                        "가짜 바지",
                                                        ProductCategory.PANTS,
                                                        20_000,
                                                        19_000)));
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "not json",
                "null",
                "{}",
                "[null]",
                "[{\"name\": \"가짜 니트\", \"category\": \"NOPE\", \"salePrice\": 10000}]",
                "[{\"name\": \"가짜 니트\", \"saleprice\": 1, \"salePrice\": 10000}]",
                "[{\"name\": \" \", \"salePrice\": 10000}]",
                "[{\"name\": \"가짜 니트\"}]",
                "[{\"name\": \"가짜 니트\", \"salePrice\": 0}]",
                "[{\"name\": \"가짜 니트\", \"salePrice\": 100000001}]",
                "[{\"name\": \"가짜 니트\", \"salePrice\": 100.5}]",
                "[{\"name\": \"가짜 니트\", \"salePrice\": 100, \"couponPrice\": 101}]"
            })
    @DisplayName("형식이나 값이 틀리면 서버가 뜨지 않고, 오류에 상품 이름을 남기지 않는다")
    void context_invalidItems_failsToStart(String items) {
        assertThat(failureOf(run(items)))
                .contains("SAMPLE_COMBINATION_ITEMS")
                .doesNotContain("가짜 니트");
    }

    @Test
    @DisplayName("예시 상품이 100개를 넘으면 서버가 뜨지 않는다")
    void context_tooManyItems_failsToStart() {
        String item = "{\"name\": \"가짜 니트\", \"salePrice\": 1}";
        run("[" + (item + ",").repeat(99) + item + "]")
                .run(context -> assertThat(context).hasNotFailed());

        assertThat(failureOf(run("[" + (item + ",").repeat(100) + item + "]")))
                .contains("SAMPLE_COMBINATION_ITEMS");
    }

    @ParameterizedTest
    @ValueSource(ints = {0, -1})
    @DisplayName("예산이 1원보다 적으면 서버가 뜨지 않는다")
    void context_invalidBudget_failsToStart(int budget) {
        assertThat(
                        failureOf(
                                contextRunner.withPropertyValues(
                                        "salect.sample-combination.budget=" + budget)))
                .contains("salect.sample-combination.budget");
    }

    @Test
    @DisplayName("설정이 틀려 서버가 멈출 때 로그에도 값이 나오지 않는다")
    void application_failsToStart_doesNotLogItems(CapturedOutput output) {
        assertThatThrownBy(
                        () ->
                                new SpringApplicationBuilder(SampleProductsConfiguration.class)
                                        .web(WebApplicationType.NONE)
                                        .run(
                                                "--SAMPLE_COMBINATION_ITEMS=[{\"name\":"
                                                        + " \"가짜 니트\", \"salePrice\": \"많이\"}]"))
                .isInstanceOf(Exception.class);

        assertThat(output.getAll())
                .contains("SAMPLE_COMBINATION_ITEMS")
                .doesNotContain("가짜 니트", "많이");
    }

    private ApplicationContextRunner run(String items) {
        return contextRunner.withPropertyValues("SAMPLE_COMBINATION_ITEMS=" + items);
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

    // @Configuration을 달면 이 패키지를 스캔하는 다른 테스트에 섞인다
    @Import({SampleProducts.class, ValidationAutoConfiguration.class})
    static class SampleProductsConfiguration {}
}
