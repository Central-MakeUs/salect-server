package com.salect.combination.domain;

import com.salect.wishlist.domain.ProductCategory;
import java.util.Comparator;

/**
 * 조합에 담을 상품. priceBeforeGradeDiscount는 상품 쿠폰까지만 적용한 금액이고, unitPrice는 거기서 등급 할인을 뺀 단가다.
 * discountRate는 가격 기록과 비교한 실제 할인율이고, 기록이 부족하면 0이다.
 */
public record CombinationItem(
        Long wishlistItemId,
        ProductCategory category,
        int salePrice,
        int priceBeforeGradeDiscount,
        int unitPrice,
        int discountRate,
        boolean isMustBuy) {

    /** 단가가 싼 순, 같으면 많이 아낀 순. */
    static final Comparator<CombinationItem> CHEAPEST_FIRST =
            Comparator.comparingInt(CombinationItem::unitPrice)
                    .thenComparing(CombinationItem::savedAmount, Comparator.reverseOrder());

    /** 상품 쿠폰과 등급 할인으로 아낀 금액. */
    int savedAmount() {
        return salePrice - unitPrice;
    }
}
