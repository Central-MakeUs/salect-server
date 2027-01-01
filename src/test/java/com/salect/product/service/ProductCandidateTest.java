package com.salect.product.service;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class ProductCandidateTest {

    @ParameterizedTest
    @CsvSource({
        "울 니트 -챠..., 울 니트 - 챠콜",
        "울 니트 - 챠..., 울 니트 -챠콜",
        "울니트_챠..., 울 니트 챠콜",
        "울 니트_..., 울니트"
    })
    @DisplayName("잘린 이름이 전체 이름의 앞부분인지 볼 때 공백과 밑줄은 보지 않는다")
    void isCutFrom_spacingDiffers_isTrue(String truncated, String fullName) {
        assertThat(candidate(truncated).isCutFrom(candidate(fullName))).isTrue();
    }

    @ParameterizedTest
    @CsvSource({"울 니트-챠..., 울 니트 챠콜", "KNIT..., Knit Black", "니트 챠..., 울 니트 챠콜"})
    @DisplayName("다른 기호와 영문 대소문자는 구분하고, 이름의 처음부터 맞아야 한다")
    void isCutFrom_otherDifference_isFalse(String truncated, String fullName) {
        assertThat(candidate(truncated).isCutFrom(candidate(fullName))).isFalse();
    }

    @Test
    @DisplayName("잘린 이름끼리 비슷한지 볼 때도 공백과 밑줄은 보지 않는다")
    void isSimilar_spacingDiffers_isTrue() {
        assertThat(candidate("울 니트 - 챠...").isSimilar(candidate("울니트_-..."))).isTrue();
        assertThat(
                        new ProductCandidate(null, "울 니트...")
                                .isSimilar(new ProductCandidate(null, "울니트...")))
                .isTrue();
        assertThat(
                        new ProductCandidate(null, "울 니트...")
                                .isSimilar(new ProductCandidate(null, "울...")))
                .isFalse();
    }

    private static ProductCandidate candidate(String name) {
        return new ProductCandidate("브랜드", name);
    }
}
