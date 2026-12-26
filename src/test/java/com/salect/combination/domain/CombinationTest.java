package com.salect.combination.domain;

import static com.salect.combination.domain.Coupons.amountCoupon;
import static org.assertj.core.api.Assertions.assertThat;

import com.salect.wishlist.domain.ProductCategory;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class CombinationTest {

    @Test
    @DisplayName("아낀 금액은 판매가 합계에서 결제 금액을 뺀 값이고, 쿠폰 조건은 등급 할인 전 합계로 본다")
    void of_countsAllDiscounts() {
        CartCouponOffer coupon = amountCoupon(90_000, null, 5_000);
        List<CombinationItem> items = List.of(item(1, 100_000, 90_000, 88_200));

        assertThat(Combination.of(items, new CartDiscount(List.of(coupon))).price())
                .isEqualTo(new CartPrice(83_200, 16_800, coupon));
        assertThat(
                        Combination.of(
                                        items,
                                        new CartDiscount(
                                                List.of(amountCoupon(90_001, null, 5_000))))
                                .price())
                .isEqualTo(new CartPrice(88_200, 11_800, null));
    }

    @Test
    @DisplayName("상품별 추가 할인 예상가는 단가에서 쿠폰 할인의 몫을 뺀 값이고 상품과 순서가 같다")
    void expectedPrices_splitCouponDiscount() {
        Combination combination =
                Combination.of(
                        List.of(item(1, 90_000, 80_000, 80_000), item(2, 20_000, 20_000, 20_000)),
                        new CartDiscount(List.of(amountCoupon(null, null, 5_000))));

        assertThat(combination.expectedPrices()).containsExactly(76_000, 19_000);
    }

    @Test
    @DisplayName("쿠폰을 쓰지 않으면 추가 할인 예상가는 단가다")
    void expectedPrices_withoutCoupon_areUnitPrices() {
        Combination combination =
                Combination.of(
                        List.of(item(1, 90_000, 80_000, 80_000)), new CartDiscount(List.of()));

        assertThat(combination.expectedPrices()).containsExactly(80_000);
    }

    private static CombinationItem item(
            long id, int salePrice, int priceBeforeGradeDiscount, int unitPrice) {
        return new CombinationItem(
                id, ProductCategory.TOP, salePrice, priceBeforeGradeDiscount, unitPrice, 0, false);
    }
}
