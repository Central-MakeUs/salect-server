package com.salect.product.domain;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class PriceLevelTest {

    @ParameterizedTest
    @CsvSource({
        "54000, 60000, CHEAP",
        "54001, 60000, AVERAGE",
        "60000, 60000, AVERAGE",
        "65999, 60000, AVERAGE",
        "66000, 60000, EXPENSIVE",
        "54000, 60001, CHEAP",
        "54001, 60001, AVERAGE",
        "66001, 60001, AVERAGE",
        "66002, 60001, EXPENSIVE"
    })
    @DisplayName("보통 가격의 90% 이하면 저렴한 편, 110% 이상이면 비싼 편, 그 사이는 평이한 편이다")
    void of_boundaries(int salePrice, int usualPrice, PriceLevel expected) {
        assertThat(PriceLevel.of(salePrice, 40_000, usualPrice)).isEqualTo(expected);
    }

    @ParameterizedTest
    @CsvSource({"57999, CHEAP", "58000, AVERAGE"})
    @DisplayName("최저가보다 싸면 보통 가격과 비슷해도 저렴한 편이고, 최저가와 같으면 보통 가격과 견준다")
    void of_lowestPrice_isComparedFirst(int salePrice, PriceLevel expected) {
        assertThat(PriceLevel.of(salePrice, 58_000, 60_000)).isEqualTo(expected);
    }

    @Test
    @DisplayName("보통 가격이 없으면 최저가보다 쌀 때만 저렴한 편이고, 아니면 판단하지 않는다")
    void of_noUsualPrice_isCheapOnlyBelowLowest() {
        assertThat(PriceLevel.of(39_999, 40_000, null)).isEqualTo(PriceLevel.CHEAP);
        assertThat(PriceLevel.of(40_000, 40_000, null)).isNull();
    }

    @ParameterizedTest
    @CsvSource({
        "1800000000, CHEAP",
        "1800000001, AVERAGE",
        "2000000000, AVERAGE",
        "2147483647, AVERAGE"
    })
    @DisplayName("가격의 10배가 int 범위를 넘어도 잘못 판단하지 않는다")
    void of_hugePrices_doesNotOverflow(int salePrice, PriceLevel expected) {
        assertThat(PriceLevel.of(salePrice, 1, 2_000_000_000)).isEqualTo(expected);
    }
}
