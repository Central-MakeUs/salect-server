package com.salect.combination.domain;

import static com.salect.combination.domain.Coupons.amountCoupon;
import static com.salect.combination.domain.Coupons.withEnd;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import com.salect.pricing.domain.CartCouponOffer;
import com.salect.pricing.domain.CouponSource;
import com.salect.wishlist.domain.ProductCategory;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 적용한 행사 쿠폰이 끝난 뒤의 수를 손으로 계산한 값으로 확인한다. */
class AfterCouponEndsTest {

    private static final Instant FIRST_END = Instant.parse("2026-12-30T14:59:59Z");
    private static final Instant SECOND_END = Instant.parse("2026-12-31T14:59:59Z");

    private final List<CombinationItem> items = new ArrayList<>();
    private final List<CartCouponOffer> coupons = new ArrayList<>();

    @Test
    @DisplayName("쿠폰 없이 예산에 들지 않으면 상품 수와 분류 수가 줄어든다")
    void counts_couponNeeded_decrease() {
        addThreeItems();
        coupons.add(event(30_000, 10_000, FIRST_END));

        // 쿠폰을 쓰면 셋이 20,000원이고, 쿠폰이 없으면 둘이 20,000원이다
        assertThat(calculate(20_000)).isEqualTo(new Counts(3, 2, 3, 2));
    }

    @Test
    @DisplayName("쿠폰이 없어도 예산에 들면 수가 그대로다")
    void counts_couponNotNeeded_stay() {
        addThreeItems();
        coupons.add(event(30_000, 10_000, FIRST_END));

        assertThat(calculate(30_000)).isEqualTo(new Counts(3, 3, 3, 3));
    }

    @Test
    @DisplayName("더 늦게 끝나는 행사 쿠폰이 있으면 그 쿠폰을 쓴 수다")
    void counts_laterEventCoupon_isUsed() {
        addThreeItems();
        coupons.add(event(30_000, 20_000, FIRST_END));
        coupons.add(event(20_000, 10_000, SECOND_END));

        // 남은 쿠폰으로 둘은 10,000원, 셋은 20,000원이다
        assertThat(calculate(10_000)).isEqualTo(new Counts(3, 2, 3, 2));
    }

    @Test
    @DisplayName("더 늦게 끝나는 보유 쿠폰이 있으면 그 쿠폰을 쓴 수다")
    void counts_laterOwnedCoupon_isUsed() {
        addThreeItems();
        coupons.add(event(30_000, 20_000, FIRST_END));
        coupons.add(owned(20_000, 10_000, SECOND_END));

        assertThat(calculate(10_000)).isEqualTo(new Counts(3, 2, 3, 2));
    }

    @Test
    @DisplayName("같은 시각이나 더 일찍 끝나는 쿠폰은 함께 끝난 것으로 본다")
    void counts_couponsEndingTogetherOrEarlier_areNotUsed() {
        addThreeItems();
        coupons.add(event(30_000, 20_000, SECOND_END));
        coupons.add(event(20_000, 10_000, SECOND_END));
        coupons.add(owned(20_000, 10_000, SECOND_END));
        coupons.add(owned(20_000, 10_000, FIRST_END));

        assertThat(calculate(10_000)).isEqualTo(new Counts(3, 1, 3, 1));
    }

    @Test
    @DisplayName("쿠폰을 쓰지 않았으면 null이고 다시 계산하지 않는다")
    void counts_withoutCoupon_areNull() {
        addThreeItems();
        CartDiscount discount = spy(new CartDiscount(coupons));

        assertThat(calculate(20_000, discount)).isEqualTo(new Counts(2, null, 2, null));
        verify(discount, never()).endingAfter(any());
    }

    @Test
    @DisplayName("보유 쿠폰을 썼으면 더 늦게 끝나는 행사 쿠폰이 있어도 null이고 다시 계산하지 않는다")
    void counts_ownedCouponApplied_areNull() {
        addThreeItems();
        coupons.add(event(30_000, 5_000, SECOND_END));
        coupons.add(owned(30_000, 10_000, FIRST_END));
        CartDiscount discount = spy(new CartDiscount(coupons));

        assertThat(calculate(20_000, discount)).isEqualTo(new Counts(3, null, 3, null));
        verify(discount, never()).endingAfter(any());
    }

    @Test
    @DisplayName("쿠폰이 끝나면 고정 상품만으로 예산을 넘을 때 null이다")
    void counts_mustBuyOverBudgetAfterwards_areNull() {
        add(ProductCategory.TOP, 30_000, true);
        add(ProductCategory.SHOES, 1_000, false);
        coupons.add(event(null, 10_000, FIRST_END));

        assertThat(calculate(21_000)).isEqualTo(new Counts(2, null, 2, null));
    }

    @Test
    @DisplayName("고정 상품이 예산을 넘는지는 남은 쿠폰을 뺀 금액으로 본다")
    void counts_mustBuyWithinBudgetByRemainingCoupon_areGiven() {
        add(ProductCategory.TOP, 30_000, true);
        add(ProductCategory.SHOES, 1_000, false);
        coupons.add(event(null, 10_000, FIRST_END));
        coupons.add(owned(null, 9_000, SECOND_END));

        // 고정 상품만 21,000원, 둘은 22,000원이다
        assertThat(calculate(21_000)).isEqualTo(new Counts(2, 1, 2, 1));
    }

    @Test
    @DisplayName("쿠폰이 끝나면 담을 수 있는 상품이 없을 때 null이다")
    void counts_nothingAffordableAfterwards_areNull() {
        add(ProductCategory.TOP, 30_000, false);
        coupons.add(event(null, 10_000, FIRST_END));

        assertThat(calculate(20_000)).isEqualTo(new Counts(1, null, 1, null));
    }

    @Test
    @DisplayName("상품 수는 최다 구매에만, 분류 수는 최다 종류에만 있다")
    void counts_otherKinds_areNull() {
        addThreeItems();
        coupons.add(event(30_000, 10_000, FIRST_END));
        CartDiscount discount = new CartDiscount(coupons);
        AfterCouponEnds after = new AfterCouponEnds(20_000, items, discount);
        Combination combination = Combination.of(items, discount);

        for (CombinationKind kind : CombinationKind.values()) {
            PickedCombination picked = new PickedCombination(kind, combination);
            assertThat(after.itemCount(picked))
                    .as(kind.name())
                    .isEqualTo(kind == CombinationKind.MAX_COUNT ? 2 : null);
            assertThat(after.categoryCount(picked))
                    .as(kind.name())
                    .isEqualTo(kind == CombinationKind.VARIETY ? 2 : null);
        }
    }

    @Test
    @DisplayName("다시 고른 수가 지금보다 크면 지금 수로 줄인다")
    void counts_largerThanNow_areCapped() {
        addThreeItems();
        coupons.add(event(null, 1_000, FIRST_END));
        CartDiscount discount = new CartDiscount(coupons);
        AfterCouponEnds after = new AfterCouponEnds(30_000, items, discount);
        // 근사로 골라 하나만 담은 경우
        Combination small = Combination.of(items.subList(0, 1), discount);

        assertThat(after.itemCount(new PickedCombination(CombinationKind.MAX_COUNT, small)))
                .isEqualTo(1);
        assertThat(after.categoryCount(new PickedCombination(CombinationKind.VARIETY, small)))
                .isEqualTo(1);
    }

    @Test
    @DisplayName("두 목적의 쿠폰이 끝나는 시각이 같으면 한 번만 다시 계산한다")
    void counts_sameEnd_calculateOnce() {
        addThreeItems();
        coupons.add(event(30_000, 10_000, FIRST_END));
        CartDiscount discount = spy(new CartDiscount(coupons));

        assertThat(calculate(20_000, discount)).isEqualTo(new Counts(3, 2, 3, 2));
        verify(discount, times(1)).endingAfter(any());
    }

    @Test
    @DisplayName("두 목적의 쿠폰이 끝나는 시각이 다르면 저마다 그 시각의 뒤로 계산한다")
    void counts_differentEnds_calculateSeparately() {
        add(ProductCategory.TOP, 1_000, false);
        add(ProductCategory.TOP, 1_000, false);
        add(ProductCategory.TOP, 1_000, false);
        add(ProductCategory.SHOES, 10_000, false);
        // 최다 구매는 TOP 셋을 0원에, 최다 종류는 TOP 하나와 SHOES를 1,000원에 산다
        coupons.add(
                new CartCouponOffer(
                        CouponSource.EVENT,
                        null,
                        null,
                        3,
                        3_000,
                        null,
                        null,
                        FIRST_END,
                        FIRST_END));
        coupons.add(event(11_000, 10_000, SECOND_END));

        // 첫 쿠폰만 끝나면 11,000원을 채운 TOP 하나와 SHOES 둘, 둘 다 끝나면 TOP 하나다
        assertThat(calculate(1_000)).isEqualTo(new Counts(3, 2, 2, 1));
    }

    private Counts calculate(int budget) {
        return calculate(budget, new CartDiscount(coupons));
    }

    private Counts calculate(int budget, CartDiscount discount) {
        Recommendation recommendation = Recommendation.of(budget, items, discount);
        assertThat(recommendation.status()).isEqualTo(RecommendationStatus.RECOMMENDED);
        PickedCombination maxCount = recommendation.combinations().get(1);
        PickedCombination variety = recommendation.combinations().get(2);
        AfterCouponEnds after = new AfterCouponEnds(budget, items, discount);
        return new Counts(
                maxCount.combination().items().size(),
                after.itemCount(maxCount),
                (int)
                        variety.combination().items().stream()
                                .map(CombinationItem::category)
                                .distinct()
                                .count(),
                after.categoryCount(variety));
    }

    private void addThreeItems() {
        add(ProductCategory.TOP, 10_000, false);
        add(ProductCategory.SHOES, 10_000, false);
        add(ProductCategory.BAG, 10_000, false);
    }

    private void add(ProductCategory category, int price, boolean isMustBuy) {
        items.add(new CombinationItem(items.size() + 1L, category, price, price, 0, isMustBuy));
    }

    private static CartCouponOffer event(Integer minAmount, int discountAmount, Instant end) {
        return withEnd(amountCoupon(minAmount, null, discountAmount), CouponSource.EVENT, end);
    }

    private static CartCouponOffer owned(Integer minAmount, int discountAmount, Instant end) {
        return withEnd(amountCoupon(minAmount, null, discountAmount), CouponSource.OWNED, end);
    }

    private record Counts(
            int itemCount, Integer itemCountAfter, int categoryCount, Integer categoryCountAfter) {}
}
