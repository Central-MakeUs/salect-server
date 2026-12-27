package com.salect.pricing.domain;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class UnitPricingTest {

    @ParameterizedTest
    @CsvSource({"100000, , 100000", "100000, 90000, 90000", "100000, 100000, 100000"})
    @DisplayName("쿠폰 적용가가 있으면 그 가격, 없으면 판매가다")
    void unitPrice_withoutGradeDiscount_usesCouponPrice(
            int salePrice, Integer couponPrice, int unitPrice) {
        assertThat(new UnitPricing(0).unitPrice(salePrice, couponPrice)).isEqualTo(unitPrice);
    }

    @Test
    @DisplayName("쿠폰 적용가가 판매가보다 비싸면 판매가를 쓴다")
    void unitPrice_couponPriceOverSalePrice_usesSalePrice() {
        assertThat(new UnitPricing(0).unitPrice(10_000, 12_000)).isEqualTo(10_000);
    }

    @ParameterizedTest
    @CsvSource({
        // 199원의 0.5%는 0.995원이라 깎지 않는다
        "50, 199, 199",
        "50, 200, 199",
        "50, 39900, 39701",
        "150, 33333, 32834",
        "400, 100000000, 96000000",
        "10000, 777, 0"
    })
    @DisplayName("등급 할인액은 1원 미만을 버린다")
    void unitPrice_gradeDiscount_isFloored(int basisPoints, int salePrice, int unitPrice) {
        assertThat(new UnitPricing(basisPoints).unitPrice(salePrice, null)).isEqualTo(unitPrice);
    }

    @Test
    @DisplayName("등급 할인은 쿠폰 적용가에서 뺀다")
    void unitPrice_couponAndGrade_areCombined() {
        assertThat(new UnitPricing(200).unitPrice(100_000, 90_000)).isEqualTo(88_200);
    }

    @ParameterizedTest
    @CsvSource({
        "0, 60000, , 0",
        "50, 199, , 0",
        "50, 200, , 1",
        "400, 60000, , 2400",
        "400, 60000, 50000, 2000",
        "400, 60000, 70000, 2400",
        "400, 100000000, , 4000000"
    })
    @DisplayName("등급 할인액은 쿠폰 적용가와 판매가 중 작은 값에 할인율을 곱하고 1원 미만을 버린 값이다")
    void gradeDiscountAmount_isFlooredFromCheaperPrice(
            int basisPoints, int salePrice, Integer couponPrice, int discountAmount) {
        assertThat(new UnitPricing(basisPoints).gradeDiscountAmount(salePrice, couponPrice))
                .isEqualTo(discountAmount);
    }

    @ParameterizedTest
    @CsvSource({"100000, , 100000", "100000, 90000, 90000", "100000, 120000, 100000"})
    @DisplayName("등급 할인 전 금액은 쿠폰 적용가와 판매가 중 작은 값이다")
    void priceBeforeGradeDiscount_isCheaperPrice(int salePrice, Integer couponPrice, int price) {
        assertThat(new UnitPricing(200).priceBeforeGradeDiscount(salePrice, couponPrice))
                .isEqualTo(price);
    }
}
