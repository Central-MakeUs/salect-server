package com.salect.product.domain;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class PriceOutlierTest {

    @ParameterizedTest
    @CsvSource({
        "30000, 60000, true",
        "30001, 60000, false",
        "60000, 60000, false",
        "119999, 60000, false",
        "120000, 60000, true",
        "30000, 60001, true",
        "30001, 60001, false",
        "120001, 60001, false",
        "120002, 60001, true"
    })
    @DisplayName("보통 가격의 절반 이하이거나 2배 이상이면 이상한 가격이다")
    void isOutlier_boundaries(int salePrice, int usualPrice, boolean expected) {
        assertThat(PriceOutlier.isOutlier(salePrice, usualPrice)).isEqualTo(expected);
    }

    @ParameterizedTest
    @CsvSource({"2000000000, 1500000000, false", "1500000000, 2000000000, false"})
    @DisplayName("가격의 2배가 int 범위를 넘어도 잘못 판단하지 않는다")
    void isOutlier_hugePrices_doesNotOverflow(int salePrice, int usualPrice, boolean expected) {
        assertThat(PriceOutlier.isOutlier(salePrice, usualPrice)).isEqualTo(expected);
    }
}
