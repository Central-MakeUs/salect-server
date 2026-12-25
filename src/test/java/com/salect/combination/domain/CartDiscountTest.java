package com.salect.combination.domain;

import static com.salect.combination.domain.Coupons.amountCoupon;
import static com.salect.combination.domain.Coupons.rateCoupon;
import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class CartDiscountTest {

    @Test
    @DisplayName("쿠폰이 없으면 합계가 그대로 결제 금액이다")
    void price_withoutCoupons_isTotal() {
        assertThat(discount().price(30_000, 2)).isEqualTo(new CartPrice(30_000, 0, null));
    }

    @ParameterizedTest
    @CsvSource({"49999, 2, 0", "50000, 1, 0", "50000, 2, 3000", "50001, 3, 3000"})
    @DisplayName("합계와 개수 조건을 모두 채워야 쿠폰을 쓴다")
    void price_conditions_areInclusive(long total, int count, long saved) {
        CartCouponOffer coupon = amountCoupon(50_000, 2, 3_000);

        assertThat(discount(coupon).price(total, count))
                .isEqualTo(new CartPrice(total - saved, saved, saved == 0 ? null : coupon));
    }

    @ParameterizedTest
    @CsvSource({"99, 9", "19999, 1999", "99999, 9999", "100000, 10000", "200000, 10000"})
    @DisplayName("할인율 쿠폰은 1원 미만을 버리고 최대 할인액까지만 깎는다")
    void price_rateCoupon_floorsAndCaps(long total, long saved) {
        assertThat(discount(rateCoupon(null, null, 10, 10_000)).price(total, 1).savedAmount())
                .isEqualTo(saved);
    }

    @Test
    @DisplayName("할인액은 합계를 넘지 않는다")
    void price_amountOverTotal_isFree() {
        CartCouponOffer coupon = amountCoupon(null, null, 5_000);

        assertThat(discount(coupon).price(3_000, 1)).isEqualTo(new CartPrice(0, 3_000, coupon));
    }

    @Test
    @DisplayName("조건을 채운 쿠폰 중 가장 많이 깎는 한 장만 쓴다")
    void price_manyCoupons_usesBestOnly() {
        CartCouponOffer rate = rateCoupon(null, null, 10, null);
        CartDiscount discount =
                discount(
                        amountCoupon(null, null, 3_000), rate, amountCoupon(100_000, null, 50_000));

        assertThat(discount.price(80_000, 1)).isEqualTo(new CartPrice(72_000, 8_000, rate));
    }

    @Test
    @DisplayName("할인액이 같으면 앞에 있는 쿠폰을 쓴다")
    void price_sameDiscount_usesFirst() {
        CartCouponOffer first = amountCoupon(null, null, 1_000);
        CartCouponOffer second = rateCoupon(null, null, 10, null);

        assertThat(discount(first, second).price(10_000, 1).coupon()).isSameAs(first);
        assertThat(discount(second, first).price(10_000, 1).coupon()).isSameAs(second);
    }

    @Test
    @DisplayName("버림해서 0원이 되는 쿠폰은 쓰지 않은 것으로 본다")
    void price_zeroDiscount_usesNoCoupon() {
        assertThat(discount(rateCoupon(null, null, 1, null)).price(99, 1))
                .isEqualTo(new CartPrice(99, 0, null));
    }

    @Test
    @DisplayName("합계가 int 범위를 넘어도 정확하다")
    void price_hugeTotal_doesNotOverflow() {
        assertThat(
                        discount(rateCoupon(null, null, 30, null))
                                .price(50_000_000_000L, 500)
                                .paymentAmount())
                .isEqualTo(35_000_000_000L);
    }

    @Test
    @DisplayName("예산에 들 수 있는 가장 큰 합계는 조건과 관계없이 가장 유리한 쿠폰으로 정한다")
    void maxAffordableTotal_countsUnmetCoupons() {
        CartDiscount amount = discount(amountCoupon(100_000, 3, 20_000));
        assertThat(amount.maxAffordableTotal(50_000, 1_000_000)).isEqualTo(70_000);
        assertThat(amount.maxAffordableTotal(50_000, 60_000)).isEqualTo(60_000);
        assertThat(discount().maxAffordableTotal(50_000, 1_000_000)).isEqualTo(50_000);
        // 100,001원의 50%는 버림해서 50,000원이라 50,001원을 내야 한다
        assertThat(discount(rateCoupon(null, null, 50, null)).maxAffordableTotal(50_000, 1_000_000))
                .isEqualTo(100_000);
    }

    private static CartDiscount discount(CartCouponOffer... coupons) {
        return new CartDiscount(List.of(coupons));
    }
}
