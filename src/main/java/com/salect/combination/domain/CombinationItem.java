package com.salect.combination.domain;

import com.salect.pricing.domain.UnitPricing;
import com.salect.wishlist.domain.ProductCategory;
import java.util.Comparator;

/**
 * 조합에 담을 상품. id는 한 번의 계산 안에서 상품을 구분하는 번호다. priceBeforeGradeDiscount는 상품 쿠폰까지만 적용한 금액이고, unitPrice는
 * 거기서 등급 할인을 뺀 단가다. discountRate는 가격 기록과 비교한 실제 할인율이고, 기록이 부족하면 0이다.
 */
public record CombinationItem(
        Long id,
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

    /** 쿠폰 적용가가 없으면 couponPrice가, 가격 기록이 부족하면 discountRate가 null이다. */
    public static CombinationItem of(
            Long id,
            ProductCategory category,
            int salePrice,
            Integer couponPrice,
            Integer discountRate,
            boolean isMustBuy,
            UnitPricing unitPricing) {
        return new CombinationItem(
                id,
                category,
                salePrice,
                unitPricing.priceBeforeGradeDiscount(salePrice, couponPrice),
                unitPricing.unitPrice(salePrice, couponPrice),
                discountRate == null ? 0 : discountRate,
                isMustBuy);
    }

    /** 상품 쿠폰과 등급 할인으로 아낀 금액. */
    int savedAmount() {
        return salePrice - unitPrice;
    }
}
