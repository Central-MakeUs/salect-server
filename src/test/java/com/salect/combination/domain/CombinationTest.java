package com.salect.combination.domain;

import static com.salect.combination.domain.Coupons.amountCoupon;
import static com.salect.combination.domain.Coupons.rateCoupon;
import static org.assertj.core.api.Assertions.assertThat;

import com.salect.pricing.domain.CartCouponOffer;
import com.salect.pricing.domain.UnitPricing;
import com.salect.wishlist.domain.ProductCategory;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.stream.LongStream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.RepeatedTest;
import org.junit.jupiter.api.RepetitionInfo;
import org.junit.jupiter.api.Test;

class CombinationTest {

    @Test
    @DisplayName("아낀 금액은 상품 쿠폰을 뺀 등급 할인과 주문 쿠폰 할인의 합이고, 쿠폰 조건은 등급 할인 전 합계로 본다")
    void of_countsGradeAndCartCouponDiscounts() {
        CartCouponOffer coupon = amountCoupon(90_000, null, 5_000);
        List<CombinationItem> items = List.of(item(1, 90_000, 88_200));

        assertThat(Combination.of(items, new CartDiscount(List.of(coupon))).price())
                .isEqualTo(new CartPrice(83_200, 6_800, coupon));
        assertThat(
                        Combination.of(
                                        items,
                                        new CartDiscount(
                                                List.of(amountCoupon(90_001, null, 5_000))))
                                .price())
                .isEqualTo(new CartPrice(88_200, 1_800, null));
    }

    @Test
    @DisplayName("쿠폰 적용가에서 등급 할인, 주문 쿠폰을 차례로 빼고 그 둘만 아낀 금액으로 센다")
    void of_allDiscounts_startsFromCouponPrice() {
        CartCouponOffer coupon = rateCoupon(null, null, 10, null);
        CombinationItem item =
                CombinationItem.of(
                        1L, ProductCategory.TOP, 50_000, 45_000, null, false, new UnitPricing(200));

        assertThat(Combination.of(List.of(item), new CartDiscount(List.of(coupon))).price())
                .isEqualTo(new CartPrice(39_690, 5_310, coupon));
    }

    @Test
    @DisplayName("상품 쿠폰만 있으면 아낀 금액은 0이다")
    void of_onlyProductCoupon_savesNothing() {
        CombinationItem item =
                CombinationItem.of(
                        1L, ProductCategory.TOP, 50_000, 45_000, null, false, new UnitPricing(0));

        assertThat(Combination.of(List.of(item), new CartDiscount(List.of())).price())
                .isEqualTo(new CartPrice(45_000, 0, null));
    }

    @Test
    @DisplayName("상품별 추가 할인 예상가는 단가에서 쿠폰 할인의 몫을 뺀 값이고 상품과 순서가 같다")
    void expectedPrices_splitCouponDiscount() {
        Combination combination =
                Combination.of(
                        List.of(item(1, 80_000, 80_000), item(2, 20_000, 20_000)),
                        new CartDiscount(List.of(amountCoupon(null, null, 5_000))));

        assertThat(combination.expectedPrices()).containsExactly(76_000, 19_000);
    }

    @Test
    @DisplayName("상품 번호별 예상가는 상품의 순서가 달라도 같고, 합은 예상 결제 금액과 같다")
    void expectedPricesById_ignoresOrder() {
        CombinationItem first = item(1, 50_000, 50_000);
        CombinationItem second = item(2, 50_000, 50_000);
        CartDiscount discount = new CartDiscount(List.of(amountCoupon(null, null, 5_001)));

        Combination combination = Combination.of(List.of(second, first), discount);

        assertThat(combination.expectedPricesById())
                .isEqualTo(Map.of(1L, 47_499, 2L, 47_500))
                .isEqualTo(Combination.of(List.of(first, second), discount).expectedPricesById());
        // 응답에 쓰는 값은 앞의 상품에서 1원을 뺀다
        assertThat(combination.expectedPrices()).containsExactly(47_499, 47_500);
    }

    @Test
    @DisplayName("고정 상품은 같은 분류에 여럿이어도 되고, 나머지는 고정 상품이 없는 분류에 하나씩이어야 한다")
    void isOnePerCategory_checksUnpinnedItems() {
        CartDiscount discount = new CartDiscount(List.of());
        CombinationItem top = item(1, 10_000, 10_000);
        CombinationItem otherTop = item(2, 10_000, 10_000);
        CombinationItem pinnedTop =
                new CombinationItem(3L, ProductCategory.TOP, 10_000, 10_000, 0, true);
        CombinationItem otherPinnedTop =
                new CombinationItem(4L, ProductCategory.TOP, 10_000, 10_000, 0, true);
        CombinationItem shoes =
                new CombinationItem(5L, ProductCategory.SHOES, 10_000, 10_000, 0, false);

        assertThat(Combination.of(List.of(top, shoes), discount).isOnePerCategory()).isTrue();
        assertThat(
                        Combination.of(List.of(pinnedTop, otherPinnedTop, shoes), discount)
                                .isOnePerCategory())
                .isTrue();
        assertThat(Combination.of(List.of(top, otherTop), discount).isOnePerCategory()).isFalse();
        assertThat(Combination.of(List.of(pinnedTop, top), discount).isOnePerCategory()).isFalse();
    }

    @Test
    @DisplayName("쿠폰을 쓰지 않으면 추가 할인 예상가는 단가다")
    void expectedPrices_withoutCoupon_areUnitPrices() {
        Combination combination =
                Combination.of(List.of(item(1, 80_000, 80_000)), new CartDiscount(List.of()));

        assertThat(combination.expectedPrices()).containsExactly(80_000);
    }

    @Test
    @DisplayName("아낀 금액을 등급 할인과 주문 쿠폰으로 나눈다")
    void discounts_allKinds_areSeparated() {
        Combination combination =
                Combination.of(
                        List.of(item(1, 90_000, 88_200), item(2, 20_000, 19_600)),
                        new CartDiscount(List.of(amountCoupon(null, null, 5_000))));

        assertThat(combination.discounts()).isEqualTo(new DiscountBreakdown(2_200, 5_000));
    }

    @Test
    @DisplayName("할인이 없으면 둘 다 0이다")
    void discounts_none_areZero() {
        Combination combination =
                Combination.of(List.of(item(1, 10_000, 10_000)), new CartDiscount(List.of()));

        assertThat(combination.discounts()).isEqualTo(new DiscountBreakdown(0, 0));
    }

    @RepeatedTest(200)
    @DisplayName("가격, 등급, 쿠폰이 무엇이든 둘의 합은 아낀 금액과 같다")
    void discounts_anyInput_sumToSavedAmount(RepetitionInfo repetition) {
        Random random = new Random(repetition.getCurrentRepetition());
        UnitPricing unitPricing = new UnitPricing(Coupons.randomGradeDiscountBasisPoints(random));
        List<CombinationItem> items =
                LongStream.rangeClosed(1, 1 + random.nextInt(20))
                        .mapToObj(
                                id ->
                                        CombinationItem.of(
                                                id,
                                                ProductCategory.TOP,
                                                1 + random.nextInt(200_000),
                                                random.nextBoolean()
                                                        ? 1 + random.nextInt(200_000)
                                                        : null,
                                                null,
                                                false,
                                                unitPricing))
                        .toList();
        List<CartCouponOffer> coupons =
                List.of(
                        amountCoupon(random.nextInt(300_000), null, 1 + random.nextInt(50_000)),
                        rateCoupon(null, 1 + random.nextInt(20), 1 + random.nextInt(100), 30_000));

        Combination combination = Combination.of(items, new CartDiscount(coupons));

        DiscountBreakdown discounts = combination.discounts();
        assertThat(discounts.gradeDiscountAmount() + discounts.cartCouponDiscountAmount())
                .isEqualTo(combination.price().savedAmount());
    }

    private static CombinationItem item(long id, int priceBeforeGradeDiscount, int unitPrice) {
        return new CombinationItem(
                id, ProductCategory.TOP, priceBeforeGradeDiscount, unitPrice, 0, false);
    }
}
