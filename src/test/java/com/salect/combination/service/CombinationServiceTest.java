package com.salect.combination.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.BDDMockito.given;

import com.salect.combination.domain.CombinationKind;
import com.salect.combination.domain.CouponSource;
import com.salect.combination.domain.RecommendationStatus;
import com.salect.combination.dto.AppliedCartCouponResponse;
import com.salect.combination.dto.CombinationItemResponse;
import com.salect.combination.dto.CombinationRecommendationsResponse;
import com.salect.combination.dto.CombinationResponse;
import com.salect.combination.dto.WishlistAmountResponse;
import com.salect.coupon.domain.OwnedCoupon;
import com.salect.event.domain.CartCoupon;
import com.salect.pricing.domain.UnitPricing;
import com.salect.product.domain.PriceReliability;
import com.salect.support.MutableClock;
import com.salect.wishlist.domain.ProductCategory;
import com.salect.wishlist.dto.PriceComparisonResponse;
import com.salect.wishlist.dto.WishlistItemResponse;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

/** 상태 다섯 가지와 응답의 금액을 확인한다. */
class CombinationServiceTest {

    private static final Long USER_ID = 42L;
    private static final Instant NOW = Instant.parse("2026-12-25T13:00:00Z");
    private static final Instant VALID_UNTIL = Instant.parse("2026-12-31T14:59:59Z");
    private static final Instant COLLECTED_AT = Instant.parse("2026-12-25T03:00:00Z");

    private final CombinationInputReader inputReader = Mockito.mock(CombinationInputReader.class);
    private final MutableClock clock = new MutableClock();
    private final CombinationService service = new CombinationService(inputReader, clock);
    private final List<WishlistItemResponse> items = new ArrayList<>();
    private final List<CartCoupon> coupons = new ArrayList<>();
    private final List<OwnedCoupon> ownedCoupons = new ArrayList<>();
    private UnitPricing unitPricing = new UnitPricing(0);

    @Test
    @DisplayName("예산이 없으면 상품이 있어도 BUDGET_REQUIRED이고, 담은 전체 금액은 준다")
    void recommend_withoutBudget_requiresBudget() {
        addItem(ProductCategory.TOP, 30_000, null, true);
        addItem(ProductCategory.TOP, 20_000, null, false);
        addCoupon(null, null, 1_000);

        assertThat(recommend(null))
                .isEqualTo(
                        new CombinationRecommendationsResponse(
                                RecommendationStatus.BUDGET_REQUIRED,
                                NOW,
                                null,
                                new WishlistAmountResponse(2, 49_000, null),
                                20_000,
                                true,
                                false,
                                List.of()));
    }

    @Test
    @DisplayName("예산과 상품이 모두 없으면 BUDGET_REQUIRED가 먼저다")
    void recommend_withoutBudgetAndItems_requiresBudget() {
        assertThat(recommend(null).status()).isEqualTo(RecommendationStatus.BUDGET_REQUIRED);
    }

    @Test
    @DisplayName("담은 상품이 없으면 EMPTY_WISHLIST이고 전체 금액은 0개 0원이다")
    void recommend_withoutItems_isEmptyWishlist() {
        assertThat(recommend(50_000))
                .isEqualTo(
                        new CombinationRecommendationsResponse(
                                RecommendationStatus.EMPTY_WISHLIST,
                                NOW,
                                50_000,
                                new WishlistAmountResponse(0, 0, 50_000L),
                                null,
                                false,
                                false,
                                List.of()));
    }

    @Test
    @DisplayName("고정 상품만으로 예산을 넘으면 고정 상품 조합 하나와 넘은 금액을 준다")
    void recommend_mustBuyOverBudget_returnsMustBuyOnly() {
        WishlistItemResponse first = addItem(ProductCategory.TOP, 30_000, null, true);
        WishlistItemResponse second = addItem(ProductCategory.TOP, 25_000, null, true);
        addItem(ProductCategory.TOP, 1_000, null, false);
        addCoupon(50_000, 2, 4_000);

        CombinationRecommendationsResponse response = recommend(50_000);

        assertThat(response.status()).isEqualTo(RecommendationStatus.MUST_BUY_OVER_BUDGET);
        assertThat(response.isSameForAllKinds()).isFalse();
        assertThat(response.combinations())
                .containsExactly(
                        new CombinationResponse(
                                CombinationKind.MUST_BUY_ONLY,
                                51_000,
                                4_000,
                                -1_000,
                                0,
                                4_000,
                                new AppliedCartCouponResponse(
                                        CouponSource.EVENT,
                                        null,
                                        50_000,
                                        2,
                                        4_000,
                                        null,
                                        null,
                                        VALID_UNTIL,
                                        COLLECTED_AT),
                                0,
                                null,
                                null,
                                List.of(
                                        CombinationItemResponse.from(first, 27_818),
                                        CombinationItemResponse.from(second, 23_182))));
    }

    @Test
    @DisplayName("고정 상품의 결제 금액이 쿠폰을 뺀 뒤 예산과 같으면 추천한다")
    void recommend_mustBuyWithinBudgetByCoupon_isRecommended() {
        addItem(ProductCategory.TOP, 30_000, null, true);
        addCoupon(null, null, 5_000);

        assertThat(recommend(25_000).status()).isEqualTo(RecommendationStatus.RECOMMENDED);
        assertThat(recommend(24_999).status()).isEqualTo(RecommendationStatus.MUST_BUY_OVER_BUDGET);
    }

    @Test
    @DisplayName("고정 상품이 없고 예산에 드는 조합이 없으면 NO_AFFORDABLE_COMBINATION이다")
    void recommend_nothingFits_isNoAffordable() {
        addItem(ProductCategory.TOP, 30_000, null, false);
        addItem(ProductCategory.TOP, 20_000, null, false);

        assertThat(recommend(19_999))
                .isEqualTo(
                        new CombinationRecommendationsResponse(
                                RecommendationStatus.NO_AFFORDABLE_COMBINATION,
                                NOW,
                                19_999,
                                new WishlistAmountResponse(2, 50_000, -30_001L),
                                20_000,
                                false,
                                false,
                                List.of()));
    }

    @Test
    @DisplayName("추천은 정해진 순서로 3개를 주고, 할인율이 없는 상품은 0으로 본다")
    void recommend_returnsThreeKindsInOrder() {
        WishlistItemResponse expensive = addItem(ProductCategory.TOP, 30_000, -1, false);
        WishlistItemResponse discounted = addItem(ProductCategory.OUTER, 25_000, 20, false);
        WishlistItemResponse unknown = addItem(ProductCategory.OUTER, 5_000, null, false);
        WishlistItemResponse small = addItem(ProductCategory.OUTER, 6_000, -2, false);

        CombinationRecommendationsResponse response = recommend(41_000);

        assertThat(response.status()).isEqualTo(RecommendationStatus.RECOMMENDED);
        assertThat(response.wishlist()).isEqualTo(new WishlistAmountResponse(4, 66_000, -25_000L));
        assertThat(response.isSameForAllKinds()).isFalse();
        assertThat(response.combinations())
                .containsExactly(
                        combination(
                                CombinationKind.MAX_DISCOUNT,
                                36_000,
                                5_000,
                                1,
                                discounted,
                                unknown,
                                small),
                        combination(
                                CombinationKind.MAX_COUNT,
                                36_000,
                                5_000,
                                1,
                                discounted,
                                unknown,
                                small),
                        combination(CombinationKind.VARIETY, 35_000, 6_000, 0, expensive, unknown));
    }

    @Test
    @DisplayName("셋이 모두 같으면 isSameForAllKinds가 true이고 그래도 3개를 준다")
    void recommend_sameCombinations_isMarked() {
        addItem(ProductCategory.TOP, 30_000, null, false);

        CombinationRecommendationsResponse response = recommend(30_000);

        assertThat(response.isSameForAllKinds()).isTrue();
        assertThat(response.combinations())
                .extracting(CombinationResponse::kind)
                .containsExactly(
                        CombinationKind.MAX_DISCOUNT,
                        CombinationKind.MAX_COUNT,
                        CombinationKind.VARIETY);
    }

    @Test
    @DisplayName("쿠폰 적용가, 등급 할인, 보유 쿠폰을 모두 뺀 금액으로 추천하고, 아낀 금액을 할인 종류별로 나눠 준다")
    void recommend_allDiscounts_areApplied() {
        WishlistItemResponse first = addItem(ProductCategory.TOP, 100_000, 90_000, null, true);
        addItem(ProductCategory.SHOES, 60_000, null, null, false);
        unitPricing = new UnitPricing(200);
        ownedCoupons.add(
                new OwnedCoupon(
                        USER_ID,
                        "생일 할인",
                        5_000,
                        null,
                        50_000,
                        null,
                        null,
                        LocalDate.of(2027, 1, 15)));

        // 단가는 88,200원과 58,800원이다
        CombinationRecommendationsResponse response = recommend(83_200);

        assertThat(response.status()).isEqualTo(RecommendationStatus.RECOMMENDED);
        assertThat(response.wishlist()).isEqualTo(new WishlistAmountResponse(2, 142_000, -58_800L));
        assertThat(response.cheapestSalePrice()).isEqualTo(60_000);
        assertThat(response.isCartCouponAvailable()).isFalse();
        assertThat(response.combinations())
                .hasSize(3)
                .allSatisfy(
                        combination -> {
                            assertThat(combination.paymentAmount()).isEqualTo(83_200);
                            assertThat(combination.savedAmount()).isEqualTo(6_800);
                            assertThat(combination.gradeDiscountAmount()).isEqualTo(1_800);
                            assertThat(combination.cartCouponDiscountAmount()).isEqualTo(5_000);
                            assertThat(combination.remainingBudget()).isZero();
                            assertThat(combination.cartCoupon().name()).isEqualTo("생일 할인");
                            assertThat(combination.items())
                                    .containsExactly(CombinationItemResponse.from(first, 83_200));
                        });
        assertThat(recommend(83_199).status()).isEqualTo(RecommendationStatus.MUST_BUY_OVER_BUDGET);
    }

    @Test
    @DisplayName("가장 싼 가격은 쿠폰 적용가로 보고, 쿠폰이 없으면 판매가로 본다")
    void recommend_cheapestSalePrice_usesCouponPrice() {
        addItem(ProductCategory.TOP, 15_000, null, false);
        addItem(ProductCategory.TOP, 30_000, 14_000, null, false);
        assertThat(recommend(null).cheapestSalePrice()).isEqualTo(14_000);

        addItem(ProductCategory.TOP, 13_000, null, false);
        assertThat(recommend(null).cheapestSalePrice()).isEqualTo(13_000);
    }

    @Test
    @DisplayName("고정 상품만 담은 조합도 아낀 금액을 할인 종류별로 나눠 준다")
    void recommend_mustBuyOnly_separatesDiscounts() {
        addItem(ProductCategory.TOP, 100_000, 90_000, null, true);
        unitPricing = new UnitPricing(200);
        addCoupon(50_000, null, 5_000);

        assertThat(recommend(83_199).combinations())
                .singleElement()
                .satisfies(
                        combination -> {
                            assertThat(combination.kind()).isEqualTo(CombinationKind.MUST_BUY_ONLY);
                            assertThat(combination.savedAmount()).isEqualTo(6_800);
                            assertThat(combination.gradeDiscountAmount()).isEqualTo(1_800);
                            assertThat(combination.cartCouponDiscountAmount()).isEqualTo(5_000);
                        });
    }

    @Test
    @DisplayName("쿠폰의 최소 금액은 등급 할인을 빼기 전 합계로 보고, 그 쿠폰으로 예산에 들면 추천한다")
    void recommend_couponMinimum_usesTotalBeforeGradeDiscount() {
        WishlistItemResponse item = addItem(ProductCategory.TOP, 50_500, null, false);
        unitPricing = new UnitPricing(200);
        addCoupon(50_000, null, 5_000);

        // 단가는 49,490원이다
        CombinationRecommendationsResponse response = recommend(44_490);

        assertThat(response.status()).isEqualTo(RecommendationStatus.RECOMMENDED);
        assertThat(response.wishlist()).isEqualTo(new WishlistAmountResponse(1, 44_490, 0L));
        assertThat(response.combinations())
                .hasSize(3)
                .allSatisfy(
                        combination ->
                                assertThat(combination.items())
                                        .containsExactly(
                                                CombinationItemResponse.from(item, 44_490)));
    }

    @Test
    @DisplayName("최저가보다 싼 상품만 세고, 같은 상품, 비싼 상품, 기록이 부족한 상품은 세지 않는다")
    void recommend_belowLowestPriceCount_comparesPrices() {
        // 할인율은 반올림해서 0이지만 최저가 10,000원보다 1원 싸다
        addItem(ProductCategory.TOP, 9_999, 0, false);
        addItem(ProductCategory.OUTER, 8_000, 20, false);
        addItem(ProductCategory.SHOES, 10_000, 0, false);
        // 판매가로 비교하므로 쿠폰 적용가가 더 싸도 세지 않는다
        addItem(ProductCategory.BAG, 10_001, 9_000, 0, false);
        addItem(ProductCategory.ACCESSORY, 1_000, null, false);

        assertThat(recommend(100_000).combinations())
                .hasSize(3)
                .allSatisfy(
                        combination -> {
                            assertThat(combination.items()).hasSize(5);
                            assertThat(combination.belowLowestPriceCount()).isEqualTo(2);
                        });
    }

    @Test
    @DisplayName("최저가보다 싼 상품은 조합에 담은 것만 세고, 고정 상품만 담은 조합에서도 센다")
    void recommend_belowLowestPriceCount_countsOnlyPickedItems() {
        addItem(ProductCategory.TOP, 9_000, 10, true);
        addItem(ProductCategory.TOP, 5_000, 50, false);

        assertThat(recommend(8_999).combinations())
                .singleElement()
                .satisfies(
                        combination -> {
                            assertThat(combination.kind()).isEqualTo(CombinationKind.MUST_BUY_ONLY);
                            assertThat(combination.belowLowestPriceCount()).isEqualTo(1);
                        });
    }

    @Test
    @DisplayName("쿠폰이 끝난 뒤의 수는 최다 구매에 상품 수만, 최다 종류에 분류 수만 준다")
    void recommend_afterCouponEnds_isGivenPerKind() {
        addItem(ProductCategory.TOP, 10_000, null, false);
        addItem(ProductCategory.SHOES, 10_000, null, false);
        addItem(ProductCategory.BAG, 10_000, null, false);
        addCoupon(30_000, null, 10_000);

        // 쿠폰을 쓰면 3개 20,000원이고, 끝나면 2개다
        assertThat(recommend(20_000).combinations())
                .extracting(
                        CombinationResponse::kind,
                        CombinationResponse::itemCountAfterCouponEnds,
                        CombinationResponse::categoryCountAfterCouponEnds)
                .containsExactly(
                        tuple(CombinationKind.MAX_DISCOUNT, null, null),
                        tuple(CombinationKind.MAX_COUNT, 2, null),
                        tuple(CombinationKind.VARIETY, null, 2));
    }

    @Test
    @DisplayName("고정 상품만 담은 조합은 행사 쿠폰을 써도 쿠폰이 끝난 뒤의 수가 둘 다 null이다")
    void recommend_mustBuyOnly_hasNoCountAfterCouponEnds() {
        addItem(ProductCategory.TOP, 30_000, null, true);
        addCoupon(null, null, 5_000);

        assertThat(recommend(20_000).combinations())
                .singleElement()
                .satisfies(
                        combination -> {
                            assertThat(combination.cartCoupon()).isNotNull();
                            assertThat(combination.itemCountAfterCouponEnds()).isNull();
                            assertThat(combination.categoryCountAfterCouponEnds()).isNull();
                        });
    }

    @Test
    @DisplayName("500개가 모두 1억 원이어도 전체 금액이 넘치지 않는다")
    void recommend_hugeWishlist_doesNotOverflow() {
        for (int i = 0; i < 500; i++) {
            addItem(ProductCategory.TOP, 100_000_000, null, false);
        }

        assertThat(recommend(1).wishlist())
                .isEqualTo(new WishlistAmountResponse(500, 50_000_000_000L, -49_999_999_999L));
    }

    private CombinationRecommendationsResponse recommend(Integer budget) {
        clock.set(NOW);
        given(inputReader.read(USER_ID, NOW))
                .willReturn(
                        new CombinationInput(budget, unitPricing, items, coupons, ownedCoupons));
        return service.recommend(USER_ID);
    }

    private static CombinationResponse combination(
            CombinationKind kind,
            long paymentAmount,
            long remainingBudget,
            int belowLowestPriceCount,
            WishlistItemResponse... items) {
        return new CombinationResponse(
                kind,
                paymentAmount,
                0,
                remainingBudget,
                0,
                0,
                null,
                belowLowestPriceCount,
                null,
                null,
                List.of(items).stream()
                        .map(item -> CombinationItemResponse.from(item, item.salePrice()))
                        .toList());
    }

    private WishlistItemResponse addItem(
            ProductCategory category, int salePrice, Integer discountRate, boolean isMustBuy) {
        return addItem(category, salePrice, null, discountRate, isMustBuy);
    }

    private WishlistItemResponse addItem(
            ProductCategory category,
            int salePrice,
            Integer couponPrice,
            Integer discountRate,
            boolean isMustBuy) {
        long id = items.size() + 1L;
        PriceComparisonResponse comparison =
                discountRate == null
                        ? new PriceComparisonResponse(
                                PriceReliability.INSUFFICIENT, null, null, null)
                        : new PriceComparisonResponse(
                                PriceReliability.OBSERVED, 10_000, null, discountRate);
        WishlistItemResponse item =
                new WishlistItemResponse(
                        id,
                        "브랜드",
                        "상품 " + id,
                        category,
                        null,
                        salePrice,
                        couponPrice,
                        unitPricing.gradeDiscountAmount(salePrice, couponPrice),
                        unitPricing.unitPrice(salePrice, couponPrice),
                        null,
                        isMustBuy,
                        NOW,
                        comparison,
                        null,
                        null,
                        null);
        items.add(item);
        return item;
    }

    private void addCoupon(Integer minAmount, Integer minCount, int discountAmount) {
        CartCoupon coupon = new CartCoupon(1L, "coupon-" + coupons.size());
        coupon.change(
                minAmount,
                minCount,
                discountAmount,
                null,
                null,
                true,
                COLLECTED_AT,
                VALID_UNTIL,
                COLLECTED_AT);
        coupons.add(coupon);
    }
}
