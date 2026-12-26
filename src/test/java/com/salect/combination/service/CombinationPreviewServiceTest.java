package com.salect.combination.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.BDDMockito.given;

import com.salect.combination.dto.AppliedCartCouponResponse;
import com.salect.combination.dto.CombinationItemResponse;
import com.salect.combination.dto.CombinationPreviewResponse;
import com.salect.event.domain.CartCoupon;
import com.salect.global.error.BusinessException;
import com.salect.global.error.ErrorCode;
import com.salect.product.domain.PriceReliability;
import com.salect.support.MutableClock;
import com.salect.wishlist.domain.ProductCategory;
import com.salect.wishlist.dto.PriceComparisonResponse;
import com.salect.wishlist.dto.WishlistItemResponse;
import java.time.Instant;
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

    private final CombinationInputReader inputReader = Mockito.mock(CombinationInputReader.class);
    private final MutableClock clock = new MutableClock();
    private final CombinationPreviewService service =
            new CombinationPreviewService(inputReader, clock);
    private final List<WishlistItemResponse> items = new ArrayList<>();
    private final List<CartCoupon> coupons = new ArrayList<>();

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
                                true,
                                new AppliedCartCouponResponse(
                                        50_000, 2, 4_000, null, null, VALID_UNTIL, COLLECTED_AT),
                                List.of(
                                        CombinationItemResponse.from(first),
                                        CombinationItemResponse.from(third))));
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
                                NOW, 50_000, 0, 0, 50_000L, true, null, List.of()));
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
                .willReturn(new CombinationInput(budget, items, coupons));
        return service.preview(USER_ID, LongStream.of(itemIds).boxed().toList());
    }

    private static List<Long> idsOf(CombinationPreviewResponse response) {
        return response.items().stream().map(CombinationItemResponse::wishlistItemId).toList();
    }

    private WishlistItemResponse addItem(int salePrice, boolean isMustBuy) {
        long id = items.size() + 1L;
        WishlistItemResponse item =
                new WishlistItemResponse(
                        id,
                        "브랜드",
                        "상품 " + id,
                        ProductCategory.TOP,
                        null,
                        salePrice,
                        1,
                        null,
                        isMustBuy,
                        NOW,
                        new PriceComparisonResponse(
                                PriceReliability.INSUFFICIENT, null, null, null));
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
