package com.salect.product.service;

import com.salect.product.domain.PriceOutlier;
import java.util.Map;

/** 한 번에 조회해 둔 상품들의 보통 가격. 최근 기록이 없는 상품의 보통 가격은 null이다. */
public record UsualPrices(Map<Long, Integer> usualPriceByProduct) {

    public PriceCheck check(Long productId, int salePrice) {
        Integer usualPrice = usualPriceByProduct.get(productId);
        boolean isOutlier = usualPrice != null && PriceOutlier.isOutlier(salePrice, usualPrice);
        return new PriceCheck(usualPrice, isOutlier);
    }
}
