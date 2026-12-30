package com.salect.wishlist.service;

import com.salect.pricing.domain.UnitPricing;
import com.salect.product.service.CurrentPrice;
import com.salect.product.service.PriceComparison;
import com.salect.wishlist.domain.WishlistItem;
import com.salect.wishlist.dto.PriceCheckResponse;
import com.salect.wishlist.dto.WishlistAddResult;
import com.salect.wishlist.dto.WishlistAddStatus;
import com.salect.wishlist.dto.WishlistItemResponse;

/**
 * 담은 직후의 상품. 같은 상품이 한 요청에 또 있으면 값이 다시 바뀌므로 그때의 값을 따로 남긴다. usualPrice는 캡처한 가격을 견준 보통 가격이고, 견줄 기록이
 * 없으면 null이다.
 */
record AddedItem(
        WishlistAddStatus status,
        Integer previousSalePrice,
        CurrentPrice currentPrice,
        WishlistItemResponse item,
        WishlistItem savedItem,
        Capture capture,
        Integer usualPrice) {

    static AddedItem of(
            WishlistAddStatus status,
            Integer previousSalePrice,
            WishlistItem item,
            Capture capture,
            Integer usualPrice,
            UnitPricing unitPricing) {
        WishlistItemResponse response = WishlistItemResponse.from(item, unitPricing);
        return new AddedItem(
                status,
                previousSalePrice,
                WaitingPriceChecks.currentPriceOf(item, response),
                response,
                item,
                capture,
                usualPrice);
    }

    /** savedPriceCheck는 요청을 모두 반영한 뒤의 상품이 확인을 기다리면 그 보통 가격, 아니면 null이다. */
    WishlistAddResult toResult(PriceComparison comparison, PriceCheckResponse savedPriceCheck) {
        return new WishlistAddResult(
                status,
                previousSalePrice,
                item.withPriceRecords(comparison, isPriceKept() ? savedPriceCheck : null),
                priceCheck());
    }

    /** 이 결과의 가격이 같은 요청의 뒤 상품으로 바뀌지 않았는지. */
    private boolean isPriceKept() {
        return savedItem.isPricedBy(item.salePrice(), item.couponPrice(), currentPrice.pricedAt());
    }

    // 같은 상품이 뒤에 또 있어 가격이 바뀌었으면, 이 결과의 가격은 확인해도 기록되지 않으므로 묻지 않는다
    private PriceCheckResponse priceCheck() {
        boolean isWaiting = savedItem.isPriceCheckNeeded() && capture.isPriceOf(savedItem);
        return isWaiting && !capture.isManualInput() && usualPrice != null
                ? new PriceCheckResponse(usualPrice)
                : null;
    }
}
