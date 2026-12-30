package com.salect.combination.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.BDDMockito.given;

import com.salect.combination.domain.CouponSource;
import com.salect.combination.dto.AppliedCartCouponResponse;
import com.salect.combination.dto.CombinationItemResponse;
import com.salect.combination.dto.CombinationPreviewResponse;
import com.salect.coupon.domain.OwnedCoupon;
import com.salect.event.domain.CartCoupon;
import com.salect.global.error.BusinessException;
import com.salect.global.error.ErrorCode;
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
import java.util.stream.LongStream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

/** 고른 상품만으로 계산한 금액과, 예산·번호의 경계를 확인한다. */
class CombinationPreviewServiceTest {

    private static final Long USER_ID = 42L;
    private static final Instant NOW = Instant.parse("2026-12-25T13:00:00Z");
    private static final Instant VALID_UNTIL = Instant.parse("2026-12-31T14:59:59Z");
    private static final Instant COLLECTED_AT = Instant.parse("2026-12-25T03:00:00Z");

    private static final LocalDate LAST_DAY = LocalDate.of(2027, 1, 15);

    private final CombinationInputReader inputReader = Mockito.mock(CombinationInputReader.class);
    private final MutableClock clock = new MutableClock();
    private final CombinationPreviewService service =
            new CombinationPreviewService(inputReader, clock);
    private final List<WishlistItemResponse> items = new ArrayList<>();
    private final List<CartCoupon> coupons = new ArrayList<>();
    private final List<OwnedCoupon> ownedCoupons = new ArrayList<>();
    private UnitPricing unitPricing = new UnitPricing(0);

    @Test
    @DisplayName("고른 상품만으로 쿠폰을 적용한 금액과 남는 예산을 계산한다")
    void preview_selectedItems_returnsAmounts() {
        WishlistItemResponse first = addItem(30_000, false);
        addItem(90_000, false);
        WishlistItemResponse third = addItem(25_000, false);
        addCoupon(50_000, 2, 4_000);
        addCoupon(null, 3, 9_000);

        assertThat(preview(100_000, 1, 3))
                .isEqualTo(
                        new CombinationPreviewResponse(
                                NOW,
                                100_000,
                                51_000,
                                4_000,
                                49_000L,
                                0,
                                0,
                                4_000,
                                true,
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
                                List.of(
                                        CombinationItemResponse.from(first, 27_818),
                                        CombinationItemResponse.from(third, 23_182))));
    }

    @Test
    @DisplayName("쿠폰 적용가, 등급 할인, 주문 쿠폰을 차례로 빼고, 아낀 금액은 판매가에서 뺀 전체 금액이며 할인 종류별로도 나눠 준다")
    void preview_allDiscounts_areAppliedInOrder() {
        WishlistItemResponse item = addItem(100_000, 90_000, false);
        unitPricing = new UnitPricing(200);
        addCoupon(50_000, null, 5_000);

        CombinationPreviewResponse response = preview(100_000, 1);

        assertThat(response.paymentAmount()).isEqualTo(83_200);
        assertThat(response.savedAmount()).isEqualTo(16_800);
        assertThat(response.productCouponDiscountAmount()).isEqualTo(10_000);
        assertThat(response.gradeDiscountAmount()).isEqualTo(1_800);
        assertThat(response.cartCouponDiscountAmount()).isEqualTo(5_000);
        assertThat(response.remainingBudget()).isEqualTo(16_800);
        assertThat(response.items()).containsExactly(CombinationItemResponse.from(item, 83_200));
    }

    @Test
    @DisplayName("쿠폰의 최소 금액은 등급 할인을 빼기 전 합계로 본다")
    void preview_couponMinimum_usesTotalBeforeGradeDiscount() {
        WishlistItemResponse item = addItem(50_500, false);
        unitPricing = new UnitPricing(200);
        addOwnedCoupon("생일 할인", 50_000, 5_000, LAST_DAY);

        CombinationPreviewResponse response = preview(null, 1);

        // 단가는 49,490원이다
        assertThat(response.cartCoupon().name()).isEqualTo("생일 할인");
        assertThat(response.paymentAmount()).isEqualTo(44_490);
        assertThat(response.savedAmount()).isEqualTo(6_010);
        assertThat(response.items()).containsExactly(CombinationItemResponse.from(item, 44_490));
    }

    @Test
    @DisplayName("쿠폰의 최소 금액은 판매가가 아니라 상품 쿠폰까지 적용한 금액으로 본다")
    void preview_couponMinimum_usesCouponPrice() {
        addItem(50_500, 49_900, false);
        unitPricing = new UnitPricing(200);
        addOwnedCoupon("생일 할인", 50_000, 5_000, LAST_DAY);

        assertThat(preview(null, 1).cartCoupon()).isNull();

        addOwnedCoupon("첫 구매 할인", 49_900, 4_000, LAST_DAY);

        assertThat(preview(null, 1).cartCoupon().name()).isEqualTo("첫 구매 할인");
    }

    @Test
    @DisplayName("쿠폰 적용가가 판매가보다 비싸면 쿠폰의 최소 금액은 판매가로 본다")
    void preview_couponPriceOverSalePrice_usesSalePriceForMinimum() {
        addItem(49_900, 50_500, false);
        addOwnedCoupon("생일 할인", 50_000, 5_000, LAST_DAY);

        assertThat(preview(null, 1).cartCoupon()).isNull();
    }

    @Test
    @DisplayName("보유 쿠폰이 더 많이 깎으면 보유 쿠폰만 쓰고 이름과 만료일의 마지막 시각을 준다")
    void preview_ownedCouponIsBetter_usesIt() {
        addItem(30_000, false);
        addCoupon(null, null, 3_000);
        addOwnedCoupon("생일 할인", 10_000, 3_001, LAST_DAY);

        CombinationPreviewResponse response = preview(null, 1);

        assertThat(response.paymentAmount()).isEqualTo(26_999);
        assertThat(response.cartCoupon())
                .isEqualTo(
                        new AppliedCartCouponResponse(
                                CouponSource.OWNED,
                                "생일 할인",
                                10_000,
                                null,
                                3_001,
                                null,
                                null,
                                Instant.parse("2027-01-15T14:59:59Z"),
                                null));
    }

    @Test
    @DisplayName("할인액이 같으면 행사 쿠폰을 먼저 쓰고, 보유 쿠폰끼리는 읽은 순서를 지킨다")
    void preview_sameDiscount_prefersEventThenOrder() {
        addItem(30_000, false);
        addOwnedCoupon("생일 할인", null, 3_000, LAST_DAY);
        addOwnedCoupon("첫 구매 할인", null, 3_000, LAST_DAY);

        assertThat(preview(null, 1).cartCoupon().name()).isEqualTo("생일 할인");

        addCoupon(null, null, 3_000);

        assertThat(preview(null, 1).cartCoupon().source()).isEqualTo(CouponSource.EVENT);
    }

    @Test
    @DisplayName("보유 쿠폰만 있으면 적용은 하지만 isCartCouponAvailable은 false다")
    void preview_ownedCouponOnly_isNotEventCoupon() {
        addItem(30_000, false);
        addOwnedCoupon("생일 할인", null, 3_000, LAST_DAY);

        CombinationPreviewResponse response = preview(null, 1);

        assertThat(response.isCartCouponAvailable()).isFalse();
        assertThat(response.cartCoupon().source()).isEqualTo(CouponSource.OWNED);
    }

    @Test
    @DisplayName("고정 상품을 고르지 않으면 넣지 않고 계산한다")
    void preview_withoutMustBuy_excludesIt() {
        addItem(30_000, true);
        addItem(20_000, false);

        CombinationPreviewResponse response = preview(100_000, 2);

        assertThat(response.paymentAmount()).isEqualTo(20_000);
        assertThat(idsOf(response)).containsExactly(2L);
    }

    @Test
    @DisplayName("예산을 넘으면 남는 예산이 음수다")
    void preview_overBudget_isNegative() {
        addItem(30_000, false);

        assertThat(preview(29_999, 1).remainingBudget()).isEqualTo(-1L);
    }

    @Test
    @DisplayName("예산이 없으면 금액은 계산하고 예산과 남는 예산은 null이다")
    void preview_withoutBudget_returnsNullBudget() {
        addItem(30_000, false);

        CombinationPreviewResponse response = preview(null, 1);

        assertThat(response.paymentAmount()).isEqualTo(30_000);
        assertThat(response.budget()).isNull();
        assertThat(response.remainingBudget()).isNull();
    }

    @Test
    @DisplayName("빈 목록이면 0원이고, 조건 없는 쿠폰이 있어도 쓰지 않는다")
    void preview_emptySelection_isZero() {
        addItem(30_000, true);
        addCoupon(null, null, 1_000);

        assertThat(preview(50_000))
                .isEqualTo(
                        new CombinationPreviewResponse(
                                NOW, 50_000, 0, 0, 50_000L, 0, 0, 0, true, null, List.of()));
    }

    @Test
    @DisplayName("같은 번호가 여러 번 오면 금액과 쿠폰의 개수 조건 모두 한 번으로 센다")
    void preview_duplicateIds_countOnce() {
        addItem(30_000, false);
        addCoupon(null, 2, 1_000);

        CombinationPreviewResponse response = preview(50_000, 1, 1, 1);

        assertThat(response.paymentAmount()).isEqualTo(30_000);
        assertThat(response.cartCoupon()).isNull();
        assertThat(idsOf(response)).containsExactly(1L);
    }

    @Test
    @DisplayName("상품은 보낸 순서가 아니라 위시리스트 순서로 준다")
    void preview_items_followWishlistOrder() {
        addItem(10_000, false);
        addItem(20_000, false);
        addItem(30_000, false);

        assertThat(idsOf(preview(null, 3, 1, 2))).containsExactly(1L, 2L, 3L);
    }

    @Test
    @DisplayName("위시리스트에 없는 번호가 하나라도 있으면 빼고 계산하지 않고 W001이다")
    void preview_unknownId_isNotFound() {
        addItem(10_000, false);

        assertThatThrownBy(() -> preview(50_000, 1, 2))
                .isInstanceOfSatisfying(
                        BusinessException.class,
                        e ->
                                assertThat(e.getErrorCode())
                                        .isEqualTo(ErrorCode.WISHLIST_ITEM_NOT_FOUND));
    }

    @Test
    @DisplayName("500개가 모두 1억 원이어도 금액이 넘치지 않는다")
    void preview_hugeSelection_doesNotOverflow() {
        for (int i = 0; i < 500; i++) {
            addItem(100_000_000, false);
        }

        CombinationPreviewResponse response = preview(1, LongStream.rangeClosed(1, 500).toArray());

        assertThat(response.paymentAmount()).isEqualTo(50_000_000_000L);
        assertThat(response.remainingBudget()).isEqualTo(-49_999_999_999L);
    }

    private CombinationPreviewResponse preview(Integer budget, long... itemIds) {
        clock.set(NOW);
        given(inputReader.read(USER_ID, NOW))
                .willReturn(
                        new CombinationInput(budget, unitPricing, items, coupons, ownedCoupons));
        return service.preview(USER_ID, LongStream.of(itemIds).boxed().toList());
    }

    private static List<Long> idsOf(CombinationPreviewResponse response) {
        return response.items().stream().map(CombinationItemResponse::wishlistItemId).toList();
    }

    private WishlistItemResponse addItem(int salePrice, boolean isMustBuy) {
        return addItem(salePrice, null, isMustBuy);
    }

    private WishlistItemResponse addItem(int salePrice, Integer couponPrice, boolean isMustBuy) {
        long id = items.size() + 1L;
        WishlistItemResponse item =
                new WishlistItemResponse(
                        id,
                        "브랜드",
                        "상품 " + id,
                        ProductCategory.TOP,
                        null,
                        salePrice,
                        couponPrice,
                        unitPricing.gradeDiscountAmount(salePrice, couponPrice),
                        unitPricing.unitPrice(salePrice, couponPrice),
                        null,
                        isMustBuy,
                        NOW,
                        new PriceComparisonResponse(
                                PriceReliability.INSUFFICIENT, null, null, null),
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

    private void addOwnedCoupon(
            String name, Integer minAmount, int discountAmount, LocalDate validUntil) {
        ownedCoupons.add(
                new OwnedCoupon(
                        USER_ID, name, discountAmount, null, minAmount, null, null, validUntil));
    }
}
