package com.salect.combination.domain;

import static com.salect.combination.domain.Coupons.amountCoupon;
import static com.salect.combination.domain.Coupons.rateCoupon;
import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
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

    @Test
    @DisplayName("더 유리한 쿠폰이 있는 쿠폰을 빼고 계산해도 모두 비교한 할인액과 같다")
    void discountAmount_manyCoupons_matchesFullComparison() {
        Random random = new Random(20261226L);
        int reduced = 0;
        for (int round = 0; round < 1_000; round++) {
            List<CartCouponOffer> coupons = randomCoupons(random);
            CartDiscount discount = new CartDiscount(coupons);
            reduced += coupons.size() - UsefulCoupons.of(coupons).size();
            for (long total : totalsAround(coupons, random)) {
                for (int count : new int[] {1, 2, 3, 5, 200}) {
                    CartPrice expected = priceByFormula(coupons, total, count);
                    String description = "%s, %d원 %d개".formatted(coupons, total, count);
                    assertThat(discount.discountAmount(total, count))
                            .as(description)
                            .isEqualTo(expected.savedAmount());
                    assertThat(discount.price(total, count)).as(description).isEqualTo(expected);
                }
            }
        }
        // 아무것도 빼지 않고 통과하지 않게 한다
        assertThat(reduced).isGreaterThan(3_000);
    }

    @Test
    @DisplayName("다른 쿠폰보다 유리할 수 없는 쿠폰만 비교에서 빼고, 내용이 같으면 하나만 남긴다")
    void usefulCoupons_dropOnlyUseless() {
        assertThat(usefulCount(amountCoupon(null, null, 5_000), amountCoupon(null, null, 5_000)))
                .isEqualTo(1);
        assertThat(usefulCount(amountCoupon(10_000, 2, 5_000), amountCoupon(null, null, 5_000)))
                .isEqualTo(1);
        assertThat(usefulCount(amountCoupon(10_000, 1, 5_000), amountCoupon(9_000, 2, 5_000)))
                .isEqualTo(2);
        assertThat(usefulCount(rateCoupon(null, null, 10, 5_000), amountCoupon(null, null, 5_000)))
                .isEqualTo(1);
        assertThat(usefulCount(rateCoupon(null, null, 10, null), amountCoupon(null, null, 5_000)))
                .isEqualTo(2);
        // 50,000원부터는 10%가 항상 5,000원 이상이다
        assertThat(usefulCount(rateCoupon(null, null, 10, null), amountCoupon(50_000, null, 5_000)))
                .isEqualTo(1);
        assertThat(usefulCount(rateCoupon(null, null, 10, null), amountCoupon(49_999, null, 5_000)))
                .isEqualTo(2);
        assertThat(usefulCount(rateCoupon(null, null, 10, 5_000), rateCoupon(null, null, 9, 5_001)))
                .isEqualTo(2);
    }

    private static int usefulCount(CartCouponOffer... coupons) {
        return UsefulCoupons.of(List.of(coupons)).size();
    }

    private static List<CartCouponOffer> randomCoupons(Random random) {
        int maxAmount = random.nextBoolean() ? 50 : 100_000;
        List<CartCouponOffer> coupons = new ArrayList<>();
        for (int i = random.nextInt(25); i > 0; i--) {
            Integer minAmount = random.nextInt(3) == 0 ? null : 1 + random.nextInt(maxAmount * 2);
            Integer minCount = random.nextBoolean() ? null : 1 + random.nextInt(5);
            coupons.add(
                    random.nextBoolean()
                            ? amountCoupon(minAmount, minCount, 1 + random.nextInt(maxAmount))
                            : rateCoupon(
                                    minAmount,
                                    minCount,
                                    1 + random.nextInt(random.nextInt(5) == 0 ? 100 : 30),
                                    random.nextInt(3) == 0 ? null : 1 + random.nextInt(maxAmount)));
        }
        return coupons;
    }

    /** 결과가 바뀌는 곳은 쿠폰의 금액 조건 앞뒤다. */
    private static List<Long> totalsAround(List<CartCouponOffer> coupons, Random random) {
        List<Long> totals = new ArrayList<>(List.of(1L, 99L, 10_000_000L));
        for (CartCouponOffer coupon : coupons) {
            if (coupon.minAmount() != null) {
                totals.add(coupon.minAmount() - 1L);
                totals.add((long) coupon.minAmount());
            }
            totals.add((long) random.nextInt(300_000));
        }
        return totals;
    }

    /** 실제 코드의 계산을 쓰지 않고 쿠폰을 하나씩 모두 비교한 정답. */
    private static CartPrice priceByFormula(List<CartCouponOffer> coupons, long total, int count) {
        long best = 0;
        CartCouponOffer bestCoupon = null;
        for (CartCouponOffer coupon : coupons) {
            boolean isShort =
                    coupon.minAmount() != null && total < coupon.minAmount()
                            || coupon.minCount() != null && count < coupon.minCount();
            long amount =
                    coupon.discountAmount() != null
                            ? coupon.discountAmount()
                            : total * coupon.discountRate() / 100;
            if (coupon.maxDiscountAmount() != null) {
                amount = Math.min(amount, coupon.maxDiscountAmount());
            }
            amount = Math.min(amount, total);
            if (!isShort && amount > best) {
                best = amount;
                bestCoupon = coupon;
            }
        }
        return new CartPrice(total - best, best, bestCoupon);
    }

    private static CartDiscount discount(CartCouponOffer... coupons) {
        return new CartDiscount(List.of(coupons));
    }
}
