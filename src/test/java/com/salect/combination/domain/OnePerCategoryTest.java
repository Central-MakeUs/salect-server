package com.salect.combination.domain;

import static com.salect.combination.domain.Coupons.amountCoupon;
import static org.assertj.core.api.Assertions.assertThat;

import com.salect.wishlist.domain.ProductCategory;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.stream.IntStream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 느린 입력에서도 만들어 보는 조합의 수가 정한 만큼을 크게 넘지 않는지 확인한다. 고르는 규칙은 CombinationPickerTest에서 본다. */
class OnePerCategoryTest {

    private static final ProductCategory[] CATEGORIES = ProductCategory.values();

    @Test
    @DisplayName("쿠폰 조건을 겨우 채우는 구간에만 예산에 드는 조합이 있어도, 예산마다 만들어 보는 조합은 40만 개를 넘지 않는다")
    void pick_narrowCouponRange_isBounded() {
        List<CombinationItem> candidates = new ArrayList<>();
        for (int i = 0; i < 500; i++) {
            int price = 30_000 + i * 7_919 % 4_000 / 10 * 100;
            candidates.add(candidate(i, price, price / 1_000 + i % 8));
        }
        CartDiscount discount = new CartDiscount(List.of(amountCoupon(300_001, null, 120_000)));

        for (int i = 0; i < 10; i++) {
            long budget = 180_021 - 2 * i;
            OnePerCategory search =
                    new OnePerCategory(
                            discount, budget, List.of(), candidates, PartialSearch.MAX_VISITS);

            assertAffordable(search.pick().orElseThrow(), discount, budget);
            assertThat(search.visits()).as("예산 %d", budget).isLessThan(400_000);
        }
    }

    @Test
    @DisplayName("쿠폰 조건과 예산 사이에 만들 수 있는 합계가 없어도 만들어 보는 조합은 40만 개를 넘지 않고, 쿠폰 없는 조합을 준다")
    void pick_unreachableCouponRange_isBounded() {
        List<CombinationItem> candidates = new ArrayList<>();
        for (int i = 0; i < 500; i++) {
            int price = 10_000 + i * 7_919 % 291 * 1_000;
            candidates.add(candidate(i, price, Math.min(99, price / 3_000 + i % 8)));
        }
        // 단가는 1,000원 단위라 1,000,001원과 1,000,999원 사이의 합계가 없다
        CartDiscount discount = new CartDiscount(List.of(amountCoupon(1_000_001, null, 400_000)));

        for (int i = 0; i < 10; i++) {
            long budget = 600_999 - 1_000 * i;
            OnePerCategory search =
                    new OnePerCategory(
                            discount, budget, List.of(), candidates, PartialSearch.MAX_VISITS);

            List<CombinationItem> picked = search.pick().orElseThrow();
            assertAffordable(picked, discount, budget);
            assertThat(picked).hasSize(8);
            assertThat(search.visits()).as("예산 %d", budget).isLessThan(400_000);
        }
    }

    @Test
    @DisplayName("상한에 닿아 찾아보지 못해도, 분류마다 가장 싼 상품에 최소 금액 쿠폰을 써서 예산에 들면 그 조합을 준다")
    void pick_limitReached_usesCheapestPerCategoryWithCoupon() {
        List<CombinationItem> candidates =
                List.of(
                        candidate(0, 60_000, 0),
                        candidate(1, 70_000, 0),
                        candidate(8, 65_000, 50),
                        candidate(9, 80_000, 50));
        CartDiscount discount = new CartDiscount(List.of(amountCoupon(130_000, null, 80_000)));

        for (long maxVisits : List.of(0L, 1L)) {
            OnePerCategory search =
                    new OnePerCategory(discount, 50_000, List.of(), candidates, maxVisits);

            assertThat(search.pick().orElseThrow())
                    .extracting(CombinationItem::unitPrice)
                    .containsExactly(60_000, 70_000);
        }
    }

    @Test
    @DisplayName("할인율이 크게 음수이고 제각각이어도 기억하는 할인율 합은 1만 가지를 넘지 않고, 예산이 넉넉하면 분류마다 할인율이 가장 높은 상품을 고른다")
    void pick_hugeNegativeRates_isBounded() {
        List<CombinationItem> candidates = new ArrayList<>();
        for (int i = 0; i < 180; i++) {
            int category = i % 3;
            int order = (i * 37 + 11) % 180;
            // 분류마다 자릿수를 달리해 할인율 합이 겹치지 않게 한다
            int rate = -1_000 - (order + 1) * (int) Math.pow(200, category);
            candidates.add(
                    new CombinationItem(
                            i + 1L, CATEGORIES[category], 10_000 + i, 10_000 + i, rate, false));
        }
        List<CombinationItem> highestRates =
                IntStream.range(0, 3)
                        .mapToObj(
                                category ->
                                        candidates.stream()
                                                .filter(
                                                        item ->
                                                                item.category()
                                                                        == CATEGORIES[category])
                                                .max(
                                                        Comparator.comparingInt(
                                                                CombinationItem::discountRate))
                                                .orElseThrow())
                        .toList();

        for (CartDiscount discount :
                List.of(
                        new CartDiscount(List.of()),
                        new CartDiscount(List.of(amountCoupon(30_300, null, 5_000))))) {
            OnePerCategory search =
                    new OnePerCategory(
                            discount, 100_000, List.of(), candidates, PartialSearch.MAX_VISITS);

            assertThat(search.pick().orElseThrow())
                    .containsExactlyInAnyOrderElementsOf(highestRates);
            assertThat(search.maxReachableSize()).isLessThan(10_000);
        }
    }

    private static CombinationItem candidate(int index, int price, int discountRate) {
        ProductCategory category = CATEGORIES[index % CATEGORIES.length];
        return new CombinationItem(index + 1L, category, price, price, discountRate, false);
    }

    private static void assertAffordable(
            List<CombinationItem> picked, CartDiscount discount, long budget) {
        assertThat(picked).extracting(CombinationItem::category).doesNotHaveDuplicates();
        assertThat(Combination.of(picked, discount).price().paymentAmount())
                .isLessThanOrEqualTo(budget);
    }
}
