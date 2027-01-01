package com.salect.combination.domain;

import static com.salect.combination.domain.Coupons.amountCoupon;
import static com.salect.combination.domain.Coupons.rateCoupon;
import static org.assertj.core.api.Assertions.assertThat;

import com.salect.pricing.domain.CartCouponOffer;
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
        assertThat(discount().price(cart(30_000, 2))).isEqualTo(new CartPrice(30_000, 0, null));
    }

    @ParameterizedTest
    @CsvSource({"49999, 2, 0", "50000, 1, 0", "50000, 2, 3000", "50001, 3, 3000"})
    @DisplayName("합계와 개수 조건을 모두 채워야 쿠폰을 쓴다")
    void price_conditions_areInclusive(long total, int count, long saved) {
        CartCouponOffer coupon = amountCoupon(50_000, 2, 3_000);

        assertThat(discount(coupon).price(cart(total, count)))
                .isEqualTo(new CartPrice(total - saved, saved, saved == 0 ? null : coupon));
    }

    @ParameterizedTest
    @CsvSource({"99, 9", "19999, 1999", "99999, 9999", "100000, 10000", "200000, 10000"})
    @DisplayName("할인율 쿠폰은 1원 미만을 버리고 최대 할인액까지만 깎는다")
    void price_rateCoupon_floorsAndCaps(long total, long saved) {
        assertThat(discount(rateCoupon(null, null, 10, 10_000)).price(cart(total, 1)).savedAmount())
                .isEqualTo(saved);
    }

    @Test
    @DisplayName("할인액은 합계를 넘지 않는다")
    void price_amountOverTotal_isFree() {
        CartCouponOffer coupon = amountCoupon(null, null, 5_000);

        assertThat(discount(coupon).price(cart(3_000, 1)))
                .isEqualTo(new CartPrice(0, 3_000, coupon));
    }

    @Test
    @DisplayName("조건을 채운 쿠폰 중 가장 많이 깎는 한 장만 쓴다")
    void price_manyCoupons_usesBestOnly() {
        CartCouponOffer rate = rateCoupon(null, null, 10, null);
        CartDiscount discount =
                discount(
                        amountCoupon(null, null, 3_000), rate, amountCoupon(100_000, null, 50_000));

        assertThat(discount.price(cart(80_000, 1))).isEqualTo(new CartPrice(72_000, 8_000, rate));
    }

    @Test
    @DisplayName("할인액이 같으면 앞에 있는 쿠폰을 쓴다")
    void price_sameDiscount_usesFirst() {
        CartCouponOffer first = amountCoupon(null, null, 1_000);
        CartCouponOffer second = rateCoupon(null, null, 10, null);

        assertThat(discount(first, second).price(cart(10_000, 1)).coupon()).isSameAs(first);
        assertThat(discount(second, first).price(cart(10_000, 1)).coupon()).isSameAs(second);
    }

    @Test
    @DisplayName("버림해서 0원이 되는 쿠폰은 쓰지 않은 것으로 본다")
    void price_zeroDiscount_usesNoCoupon() {
        assertThat(discount(rateCoupon(null, null, 1, null)).price(cart(99, 1)))
                .isEqualTo(new CartPrice(99, 0, null));
    }

    @Test
    @DisplayName("합계가 int 범위를 넘어도 정확하다")
    void price_hugeTotal_doesNotOverflow() {
        assertThat(
                        discount(rateCoupon(null, null, 30, null))
                                .price(cart(50_000_000_000L, 500))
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
    @DisplayName("예산에 드는 범위는 쿠폰을 쓰지 않을 때와 상품 수 조건을 채운 쿠폰마다 있다")
    void affordableRanges_skipsCouponsShortOfItems() {
        CartDiscount discount =
                discount(amountCoupon(100_000, 3, 20_000), rateCoupon(null, null, 10, null));

        assertThat(discount.affordableRanges(50_000, 3, 1_000_000))
                .containsExactlyInAnyOrder(
                        new AffordableRange(0, 50_000),
                        new AffordableRange(100_000, 70_000),
                        // 55,556원의 10%는 버림해서 5,555원이라 50,001원을 내야 한다
                        new AffordableRange(0, 55_555));
        assertThat(discount.affordableRanges(50_000, 2, 1_000_000))
                .containsExactlyInAnyOrder(
                        new AffordableRange(0, 50_000), new AffordableRange(0, 55_555));
        assertThat(discount.affordableRanges(50_000, 2, 40_000))
                .containsOnly(new AffordableRange(0, 40_000));
    }

    @ParameterizedTest
    @CsvSource({"49999, 49999, 0", "50000, 49000, 5000", "50500, 49490, 5000"})
    @DisplayName("쿠폰의 금액 조건은 단가 합계가 아니라 등급 할인 전 합계로 본다")
    void price_minAmount_usesTotalBeforeGradeDiscount(
            long totalBeforeGradeDiscount, long unitPriceTotal, long saved) {
        CartDiscount discount = discount(amountCoupon(50_000, null, 5_000));
        CartTotals cart = new CartTotals(totalBeforeGradeDiscount, unitPriceTotal, 1);

        assertThat(discount.price(cart).savedAmount()).isEqualTo(saved);
        assertThat(discount.discountAmount(cart)).isEqualTo(saved);
    }

    @Test
    @DisplayName("할인율 쿠폰의 할인액은 등급 할인을 뺀 단가 합계로 계산하고, 할인액은 그 합계를 넘지 않는다")
    void price_discount_usesUnitPriceTotal() {
        CartTotals cart = new CartTotals(50_500, 49_490, 1);

        assertThat(discount(rateCoupon(50_000, null, 10, null)).price(cart).savedAmount())
                .isEqualTo(4_949);
        assertThat(discount(amountCoupon(50_000, null, 50_000)).price(cart).paymentAmount())
                .isZero();
    }

    @Test
    @DisplayName("모든 등급 할인율에서, 더 유리한 쿠폰이 있는 쿠폰을 빼고 계산해도 모두 비교한 할인액과 같다")
    void discountAmount_manyCoupons_matchesFullComparison() {
        Random random = new Random(20261226L);
        int reduced = 0;
        int usableOnlyBeforeGradeDiscount = 0;
        for (int round = 0; round < 1_000; round++) {
            List<CartCouponOffer> coupons = randomCoupons(random);
            CartDiscount discount = new CartDiscount(coupons);
            reduced += coupons.size() - UsefulCoupons.of(coupons).size();
            for (long total : totalsAround(coupons, random)) {
                int basisPoints = Coupons.randomGradeDiscountBasisPoints(random);
                long unitPriceTotal = total - total * basisPoints / 10_000;
                for (int count : new int[] {1, 2, 3, 5, 200}) {
                    CartTotals cart = new CartTotals(total, unitPriceTotal, count);
                    CartPrice expected = priceByFormula(coupons, total, unitPriceTotal, count);
                    String description = "%s, %s".formatted(coupons, cart);
                    assertThat(discount.discountAmount(cart))
                            .as(description)
                            .isEqualTo(expected.savedAmount());
                    assertThat(discount.price(cart)).as(description).isEqualTo(expected);
                    usableOnlyBeforeGradeDiscount +=
                            Coupons.isUsableOnlyBeforeGradeDiscount(
                                            expected.coupon(), unitPriceTotal)
                                    ? 1
                                    : 0;
                }
            }
        }
        // 아무것도 빼지 않거나 두 합계가 조건의 같은 쪽에만 있는 입력으로 통과하지 않게 한다
        assertThat(reduced).isGreaterThan(3_000);
        assertThat(usableOnlyBeforeGradeDiscount).isGreaterThan(3_000);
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
        // 등급 할인을 뺀 합계는 50,000원보다 작을 수 있어 10%가 5,000원이 안 될 수 있다
        assertThat(usefulCount(rateCoupon(null, null, 10, null), amountCoupon(50_000, null, 5_000)))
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
    private static CartPrice priceByFormula(
            List<CartCouponOffer> coupons, long totalBeforeGradeDiscount, long total, int count) {
        long best = 0;
        CartCouponOffer bestCoupon = null;
        for (CartCouponOffer coupon : coupons) {
            boolean isShort =
                    coupon.minAmount() != null && totalBeforeGradeDiscount < coupon.minAmount()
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

    /** 등급 할인이 없는 장바구니. */
    private static CartTotals cart(long total, int count) {
        return new CartTotals(total, total, count);
    }

    private static CartDiscount discount(CartCouponOffer... coupons) {
        return new CartDiscount(List.of(coupons));
    }
}
