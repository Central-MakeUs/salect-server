package com.salect.combination.domain;

import static com.salect.combination.domain.Coupons.amountCoupon;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;

import com.salect.pricing.domain.CartCouponOffer;
import com.salect.wishlist.domain.ProductCategory;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.LongStream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.MockedStatic;

/** 저장한 조합과 같은 종류의 추천을 비교하는 기준을 손으로 계산한 값으로 확인한다. */
class CheaperCombinationsTest {

    private static final Instant SAVED_AT = Instant.parse("2026-12-25T03:00:00Z");
    private static final SavedCombinationKind MAX_DISCOUNT = SavedCombinationKind.MAX_DISCOUNT;
    private static final SavedCombinationKind MAX_COUNT = SavedCombinationKind.MAX_COUNT;
    private static final SavedCombinationKind VARIETY = SavedCombinationKind.VARIETY;

    private final List<CombinationItem> items = new ArrayList<>();
    private final List<CartCouponOffer> coupons = new ArrayList<>();

    @Test
    @DisplayName("최대 할인은 상품 수가 같고 더 싸면 분류 수가 줄어도 준다")
    void find_maxDiscount_sameCount_isGiven() {
        long top = add(ProductCategory.TOP, 30_000);
        long shoes = add(ProductCategory.SHOES, 20_000);
        long first = addDiscounted(ProductCategory.BAG, 20_000, 50);
        long second = addDiscounted(ProductCategory.BAG, 20_000, 50);

        assertThat(idsOf(find(MAX_DISCOUNT, 50_000, top, shoes))).containsExactly(first, second);
    }

    @Test
    @DisplayName("최대 할인은 상품 수가 많고 더 싸면 준다")
    void find_maxDiscount_moreItems_isGiven() {
        long expensive = add(ProductCategory.TOP, 30_000);
        long first = addDiscounted(ProductCategory.TOP, 10_000, 50);
        long second = addDiscounted(ProductCategory.TOP, 10_000, 50);

        assertThat(idsOf(find(MAX_DISCOUNT, 30_000, expensive))).containsExactly(first, second);
    }

    @Test
    @DisplayName("최대 할인은 더 싸도 상품 수가 적으면 주지 않는다")
    void find_maxDiscount_fewerItems_isEmpty() {
        long top = add(ProductCategory.TOP, 30_000);
        long shoes = addDiscounted(ProductCategory.SHOES, 20_000, 50);

        // 할인율이 높은 SHOES를 먼저 담으면 예산이 남지 않는다
        assertThat(find(MAX_DISCOUNT, 30_000, top, shoes)).isEmpty();
    }

    @ParameterizedTest
    @EnumSource(names = {"MAX_DISCOUNT", "MAX_COUNT", "VARIETY"})
    @DisplayName("저장한 상품의 예상가가 저장할 때와 모두 같으면 더 싼 추천이 있어도 주지 않고 계산하지 않는다")
    void find_unchangedPrices_isSkipped(SavedCombinationKind kind) {
        long top = add(ProductCategory.TOP, 20_000);
        long shoes = add(ProductCategory.SHOES, 20_000);
        add(ProductCategory.TOP, 5_000);
        add(ProductCategory.SHOES, 5_000);
        CartDiscount discount = new CartDiscount(coupons);
        Combination current = combine(discount, top, shoes);

        try (MockedStatic<Recommendation> recommendation =
                mockStatic(Recommendation.class, CALLS_REAL_METHODS)) {
            assertThat(
                            new CheaperCombinations(items, discount)
                                    .find(
                                            saved(kind, 40_000, Map.of(top, 20_000, shoes, 20_000)),
                                            current))
                    .isEmpty();
            recommendation.verify(() -> Recommendation.of(any(), any(), any()), never());
        }
    }

    @ParameterizedTest
    @EnumSource(names = {"MAX_DISCOUNT", "MAX_COUNT", "VARIETY"})
    @DisplayName("새 쿠폰이 저장한 조합에 적용되지 않으면, 더 담아 그 쿠폰을 쓸 수 있어도 주지 않는다")
    void find_newCouponNotApplied_isEmpty(SavedCombinationKind kind) {
        long top = add(ProductCategory.TOP, 20_000);
        add(ProductCategory.SHOES, 20_000);
        coupons.add(amountCoupon(40_000, null, 30_000));
        CartDiscount discount = new CartDiscount(coupons);

        assertThat(
                        new CheaperCombinations(items, discount)
                                .find(
                                        saved(kind, 40_000, Map.of(top, 20_000)),
                                        combine(discount, top)))
                .isEmpty();
    }

    @ParameterizedTest
    @EnumSource(names = {"MAX_DISCOUNT", "MAX_COUNT", "VARIETY"})
    @DisplayName("저장한 상품 중 하나라도 예상가가 저장할 때와 다르면 올랐든 내렸든 준다")
    void find_onePriceChanged_isGiven(SavedCombinationKind kind) {
        long top = add(ProductCategory.TOP, 20_000);
        long shoes = add(ProductCategory.SHOES, 20_000);
        // 할인율이 높아 최대 할인도 이 둘을 고른다
        long cheapTop = addDiscounted(ProductCategory.TOP, 15_000, 10);
        long cheapShoes = addDiscounted(ProductCategory.SHOES, 15_000, 10);
        CartDiscount discount = new CartDiscount(coupons);

        for (int savedPrice : List.of(19_999, 20_001)) {
            Optional<Combination> cheaper =
                    new CheaperCombinations(items, discount)
                            .find(
                                    saved(kind, 40_000, Map.of(top, savedPrice, shoes, 20_000)),
                                    combine(discount, top, shoes));

            assertThat(idsOf(cheaper)).containsExactly(cheapTop, cheapShoes);
        }
    }

    @Test
    @DisplayName("최다 구매는 상품 수가 같고 더 싸면 준다")
    void find_maxCount_sameCount_isGiven() {
        long cheap = add(ProductCategory.TOP, 10_000);
        long expensive = add(ProductCategory.TOP, 15_000);
        long other = add(ProductCategory.TOP, 10_000);

        assertThat(idsOf(find(MAX_COUNT, 30_000, cheap, expensive))).containsExactly(cheap, other);
    }

    @Test
    @DisplayName("최다 구매는 상품 수가 많고 더 싸면 준다")
    void find_maxCount_moreItems_isGiven() {
        long expensive = add(ProductCategory.TOP, 30_000);
        long first = add(ProductCategory.TOP, 10_000);
        long second = add(ProductCategory.TOP, 10_000);

        assertThat(idsOf(find(MAX_COUNT, 30_000, expensive))).containsExactly(first, second);
    }

    @Test
    @DisplayName("최다 구매는 더 싸도 상품 수가 적으면 주지 않는다")
    void find_maxCount_fewerItems_isEmpty() {
        long first = add(ProductCategory.TOP, 20_000);
        long second = add(ProductCategory.SHOES, 20_000);
        long third = add(ProductCategory.SHOES, 20_000);

        assertThat(find(MAX_COUNT, 50_000, first, second, third)).isEmpty();
    }

    @Test
    @DisplayName("최다 종류는 상품 수가 적어도 분류 수가 같고 더 싸면 준다")
    void find_variety_sameCategories_isGiven() {
        long top = add(ProductCategory.TOP, 10_000);
        long otherTop = add(ProductCategory.TOP, 11_000);
        long shoes = add(ProductCategory.SHOES, 10_000);

        assertThat(idsOf(find(VARIETY, 20_000, top, otherTop, shoes))).containsExactly(top, shoes);
    }

    @Test
    @DisplayName("최다 종류는 분류 수가 많고 더 싸면 준다")
    void find_variety_moreCategories_isGiven() {
        long expensive = add(ProductCategory.TOP, 30_000);
        long top = add(ProductCategory.TOP, 10_000);
        long shoes = add(ProductCategory.SHOES, 15_000);

        assertThat(idsOf(find(VARIETY, 30_000, expensive))).containsExactly(top, shoes);
    }

    @Test
    @DisplayName("최다 종류는 더 싸도 분류 수가 적으면 주지 않는다")
    void find_variety_fewerCategories_isEmpty() {
        long top = add(ProductCategory.TOP, 20_000);
        long shoes = add(ProductCategory.SHOES, 20_000);
        long bag = add(ProductCategory.BAG, 20_000);

        assertThat(find(VARIETY, 50_000, top, shoes, bag)).isEmpty();
    }

    @ParameterizedTest(name = "{0}원보다 {1}원 싸면 {2}")
    @CsvSource({
        // 3%는 8,970원이라 5,000원이 기준이다
        "299000, 4999, false",
        "299000, 5000, true",
        // 3%인 3,000원이 기준이다
        "100000, 2999, false",
        "100000, 3000, true",
        // 3%는 999.99원이다
        "33333, 999, false",
        "33333, 1000, true"
    })
    @DisplayName("세 종류 모두 5,000원 이상이거나 3% 이상 쌀 때만 준다")
    void find_difference_needsThreshold(int payment, int difference, boolean isGiven) {
        long saved = add(ProductCategory.TOP, payment);
        add(ProductCategory.TOP, payment - difference);

        for (SavedCombinationKind kind : List.of(MAX_DISCOUNT, MAX_COUNT, VARIETY)) {
            // 예산에는 하나만 든다
            assertThat(find(kind, payment, saved).isPresent()).as(kind.name()).isEqualTo(isGiven);
        }
    }

    @ParameterizedTest
    @EnumSource(names = {"MAX_DISCOUNT", "MAX_COUNT", "VARIETY"})
    @DisplayName("저장한 조합이 0원이면 주지 않는다")
    void find_freeCombination_isEmpty(SavedCombinationKind kind) {
        long saved = add(ProductCategory.TOP, 10_000);
        add(ProductCategory.TOP, 5_000);
        coupons.add(amountCoupon(null, null, 10_000));

        assertThat(combine(new CartDiscount(coupons), saved).price().paymentAmount()).isZero();
        assertThat(find(kind, 10_000, saved)).isEmpty();
    }

    @ParameterizedTest
    @EnumSource(names = {"MAX_DISCOUNT", "MAX_COUNT", "VARIETY"})
    @DisplayName("금액이 같으면 상품이 달라도 주지 않는다")
    void find_samePayment_isEmpty(SavedCombinationKind kind) {
        long first = add(ProductCategory.TOP, 10_000);
        long second = add(ProductCategory.TOP, 10_000);

        assertThat(find(kind, 10_000, first)).isEmpty();
        assertThat(find(kind, 10_000, second)).isEmpty();
    }

    @ParameterizedTest
    @EnumSource(names = {"MAX_DISCOUNT", "MAX_COUNT", "VARIETY"})
    @DisplayName("상품과 분류가 늘어도 더 비싸면 주지 않는다")
    void find_higherPayment_isEmpty(SavedCombinationKind kind) {
        long top = add(ProductCategory.TOP, 10_000);
        add(ProductCategory.SHOES, 10_000);

        assertThat(find(kind, 30_000, top)).isEmpty();
    }

    @ParameterizedTest
    @EnumSource(names = {"MAX_DISCOUNT", "MAX_COUNT", "VARIETY"})
    @DisplayName("쿠폰을 뺀 결제 금액으로 비교한다")
    void find_coupon_isApplied(SavedCombinationKind kind) {
        long top = add(ProductCategory.TOP, 10_000);
        long shoes = add(ProductCategory.SHOES, 10_000);
        coupons.add(amountCoupon(20_000, null, 15_000));

        Optional<Combination> cheaper = find(kind, 30_000, top);

        assertThat(idsOf(cheaper)).containsExactly(top, shoes);
        assertThat(cheaper.orElseThrow().price().paymentAmount()).isEqualTo(5_000);
    }

    @ParameterizedTest
    @EnumSource(names = {"CUSTOM", "MUST_BUY_ONLY"})
    @DisplayName("추천 종류가 아니면 더 싼 추천이 있어도 주지 않고 계산하지 않는다")
    void find_notRecommendedKind_isSkipped(SavedCombinationKind kind) {
        long expensive = add(ProductCategory.TOP, 30_000);
        add(ProductCategory.TOP, 10_000);

        assertSkipped(kind, 30_000, expensive);
    }

    @Test
    @DisplayName("예산 없이 저장했으면 주지 않고 계산하지 않는다")
    void find_withoutBudget_isSkipped() {
        long expensive = add(ProductCategory.TOP, 30_000);
        add(ProductCategory.TOP, 10_000);

        assertSkipped(MAX_COUNT, null, expensive);
    }

    @Test
    @DisplayName("남은 상품이 없으면 주지 않고 계산하지 않는다")
    void find_withoutRemainingItems_isSkipped() {
        add(ProductCategory.TOP, 10_000);

        assertSkipped(MAX_COUNT, 30_000);
    }

    @ParameterizedTest
    @EnumSource(names = {"MAX_DISCOUNT", "MAX_COUNT", "VARIETY"})
    @DisplayName("고정 상품만 사도 예산을 넘으면 주지 않는다")
    void find_mustBuyOverBudget_isEmpty(SavedCombinationKind kind) {
        items.add(new CombinationItem(1L, ProductCategory.TOP, 40_000, 40_000, 0, true));
        long shoes = add(ProductCategory.SHOES, 10_000);

        assertThat(find(kind, 30_000, 1L, shoes)).isEmpty();
    }

    @ParameterizedTest
    @EnumSource(names = {"MAX_DISCOUNT", "MAX_COUNT", "VARIETY"})
    @DisplayName("예산에 드는 조합이 없으면 주지 않는다")
    void find_nothingAffordable_isEmpty(SavedCombinationKind kind) {
        long top = add(ProductCategory.TOP, 40_000);
        add(ProductCategory.TOP, 35_000);

        assertThat(find(kind, 30_000, top)).isEmpty();
    }

    @Test
    @DisplayName("예산이 같으면 종류가 달라도 추천을 한 번만 계산하고, 예산이 다르면 따로 계산한다")
    void find_sameBudget_calculatesOnce() {
        long expensive = add(ProductCategory.TOP, 30_000);
        add(ProductCategory.TOP, 25_000);
        CartDiscount discount = new CartDiscount(coupons);
        CheaperCombinations cheaper = new CheaperCombinations(items, discount);
        Combination current = combine(discount, expensive);

        try (MockedStatic<Recommendation> recommendation =
                mockStatic(Recommendation.class, CALLS_REAL_METHODS)) {
            assertThat(cheaper.find(changed(MAX_DISCOUNT, 29_000, current), current)).isPresent();
            assertThat(cheaper.find(changed(MAX_COUNT, 29_000, current), current)).isPresent();
            assertThat(cheaper.find(changed(VARIETY, 29_000, current), current)).isPresent();
            recommendation.verify(() -> Recommendation.of(any(), any(), any()), times(1));

            assertThat(cheaper.find(changed(VARIETY, 20_000, current), current)).isEmpty();
            recommendation.verify(() -> Recommendation.of(any(), any(), any()), times(2));
        }
    }

    private void assertSkipped(SavedCombinationKind kind, Integer budget, long... ids) {
        try (MockedStatic<Recommendation> recommendation =
                mockStatic(Recommendation.class, CALLS_REAL_METHODS)) {
            assertThat(find(kind, budget, ids)).isEmpty();
            recommendation.verify(() -> Recommendation.of(any(), any(), any()), never());
        }
    }

    /** 저장한 뒤 상품의 예상가가 바뀐 조합으로 찾는다. */
    private Optional<Combination> find(SavedCombinationKind kind, Integer budget, long... ids) {
        CartDiscount discount = new CartDiscount(coupons);
        Combination current = combine(discount, ids);
        return new CheaperCombinations(items, discount)
                .find(changed(kind, budget, current), current);
    }

    /** current와 상품은 같고, 상품마다 저장할 때의 예상가만 다르다. */
    private static SavedCombination changed(
            SavedCombinationKind kind, Integer budget, Combination current) {
        return saved(
                kind,
                budget,
                current.items().stream()
                        .collect(
                                Collectors.toMap(
                                        CombinationItem::id, item -> item.unitPrice() + 1)));
    }

    private static SavedCombination saved(
            SavedCombinationKind kind, Integer budget, Map<Long, Integer> expectedPrices) {
        return new SavedCombination(42L, kind, budget, expectedPrices, SAVED_AT);
    }

    private Combination combine(CartDiscount discount, long... ids) {
        Set<Long> included = LongStream.of(ids).boxed().collect(Collectors.toSet());
        return Combination.of(
                items.stream().filter(item -> included.contains(item.id())).toList(), discount);
    }

    private static List<Long> idsOf(Optional<Combination> combination) {
        assertThat(combination).isPresent();
        return combination.get().items().stream().map(CombinationItem::id).toList();
    }

    private long add(ProductCategory category, int price) {
        return addDiscounted(category, price, 0);
    }

    private long addDiscounted(ProductCategory category, int price, int discountRate) {
        long id = items.size() + 1L;
        items.add(new CombinationItem(id, category, price, price, discountRate, false));
        return id;
    }
}
