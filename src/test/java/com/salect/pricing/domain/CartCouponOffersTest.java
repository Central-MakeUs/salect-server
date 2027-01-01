package com.salect.pricing.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class CartCouponOffersTest {

    @Test
    @DisplayName("최소 금액을 채웠을 때의 할인액으로 비교해, 지금 가격으로는 못 쓰는 쿠폰이라도 더 많이 깎으면 고른다")
    void findBestFor_unmetMinAmount_comparesAtMinAmount() {
        CartCouponOffer tenPercent = rate(50_000, null, 10, null);
        CartCouponOffer eightPercent = rate(100_000, null, 8, null);

        assertThat(offers(tenPercent, eightPercent).findBestFor(58_800)).isSameAs(eightPercent);
    }

    @Test
    @DisplayName("예상가가 최소 금액보다 크면 예상가에서 깎는 금액으로 비교한다")
    void findBestFor_priceOverMinAmount_comparesAtPrice() {
        CartCouponOffer amount = amount(null, null, 5_500);
        CartCouponOffer tenPercent = rate(50_000, null, 10, null);

        assertThat(offers(amount, tenPercent).findBestFor(54_999)).isSameAs(amount);
        assertThat(offers(amount, tenPercent).findBestFor(55_010)).isSameAs(tenPercent);
    }

    @Test
    @DisplayName("할인율이 높아도 최대 할인액까지만 깎는 것으로 비교한다")
    void findBestFor_maxDiscountAmount_capsDiscount() {
        CartCouponOffer capped = rate(null, null, 50, 3_000);
        CartCouponOffer amount = amount(null, null, 3_001);

        assertThat(offers(capped, amount).findBestFor(60_000)).isSameAs(amount);
    }

    @Test
    @DisplayName("최소 금액이 없는 금액 할인은 예상가까지만 깎는 것으로 비교한다")
    void findBestFor_amountOverPrice_isLimitedToPrice() {
        CartCouponOffer overPrice = amount(null, null, 10_000);
        CartCouponOffer withMinAmount = amount(20_000, null, 4_000);

        assertThat(offers(overPrice, withMinAmount).findBestFor(3_000)).isSameAs(withMinAmount);
    }

    @Test
    @DisplayName("최소 개수는 비교에 쓰지 않는다")
    void findBestFor_minCount_isIgnored() {
        CartCouponOffer threeItems = amount(null, 3, 5_000);

        assertThat(offers(amount(null, null, 4_000), threeItems).findBestFor(50_000))
                .isSameAs(threeItems);
    }

    @Test
    @DisplayName("할인액이 같으면 앞의 쿠폰을 고른다")
    void findBestFor_sameDiscount_picksFirst() {
        CartCouponOffer amount = amount(null, null, 5_000);
        CartCouponOffer tenPercent = rate(null, null, 10, null);

        assertThat(offers(amount, tenPercent).findBestFor(50_000)).isSameAs(amount);
        assertThat(offers(tenPercent, amount).findBestFor(50_000)).isSameAs(tenPercent);
    }

    @Test
    @DisplayName("쿠폰이 없거나 깎는 금액이 0원이면 null이다")
    void findBestFor_nothingToDiscount_isNull() {
        assertThat(offers().findBestFor(50_000)).isNull();
        assertThat(offers(rate(null, null, 1, null)).findBestFor(99)).isNull();
        assertThat(offers(amount(null, null, 1_000)).findBestFor(0)).isNull();
    }

    @Test
    @DisplayName("예상가가 아주 커도 할인액이 넘치지 않는다")
    void findBestFor_hugePrice_doesNotOverflow() {
        CartCouponOffer hundredPercent = rate(null, null, 100, null);

        assertThat(
                        offers(amount(null, null, 100_000_000), hundredPercent)
                                .findBestFor(Integer.MAX_VALUE))
                .isSameAs(hundredPercent);
    }

    private static CartCouponOffers offers(CartCouponOffer... coupons) {
        return new CartCouponOffers(List.of(coupons));
    }

    private static CartCouponOffer amount(Integer minAmount, Integer minCount, int amount) {
        return offer(minAmount, minCount, amount, null, null);
    }

    private static CartCouponOffer rate(
            Integer minAmount, Integer minCount, int rate, Integer maxDiscountAmount) {
        return offer(minAmount, minCount, null, rate, maxDiscountAmount);
    }

    private static CartCouponOffer offer(
            Integer minAmount,
            Integer minCount,
            Integer discountAmount,
            Integer discountRate,
            Integer maxDiscountAmount) {
        return new CartCouponOffer(
                CouponSource.EVENT,
                null,
                minAmount,
                minCount,
                discountAmount,
                discountRate,
                maxDiscountAmount,
                Instant.parse("2026-12-31T14:59:59Z"),
                Instant.parse("2026-12-25T03:00:00Z"));
    }
}
