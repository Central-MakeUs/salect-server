package com.salect.wishlist.service;

import com.salect.product.service.CurrentPrice;
import com.salect.product.service.PriceCheck;
import com.salect.product.service.PriceCheckService;
import com.salect.product.service.ProductPrice;
import com.salect.wishlist.domain.WishlistItem;
import com.salect.wishlist.dto.PriceCheckResponse;
import com.salect.wishlist.dto.WishlistItemResponse;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** 위시리스트 상품의 지금 가격이 확인을 기다리면 견줄 보통 가격을 찾는다. */
@Component
@RequiredArgsConstructor
class WaitingPriceChecks {

    private final PriceCheckService priceCheckService;

    /** 확인을 기다리고 견줄 기록이 있는 상품의 보통 가격만 담는다. 몇 개든 조회는 한 번이고, 기다리는 상품이 없으면 조회하지 않는다. */
    Map<WishlistItem, PriceCheckResponse> find(List<WishlistItem> items) {
        List<WishlistItem> waiting =
                items.stream().filter(WishlistItem::isPriceCheckNeeded).toList();
        if (waiting.isEmpty()) {
            return Map.of();
        }
        List<PriceCheck> checks =
                priceCheckService.checkAll(
                        waiting.stream()
                                .map(
                                        item ->
                                                new ProductPrice(
                                                        item.getProduct().getId(),
                                                        item.getSalePrice()))
                                .toList());
        Map<WishlistItem, PriceCheckResponse> priceChecks = new HashMap<>();
        for (int i = 0; i < waiting.size(); i++) {
            Integer usualPrice = checks.get(i).usualPrice();
            if (usualPrice != null) {
                priceChecks.put(waiting.get(i), new PriceCheckResponse(usualPrice));
            }
        }
        return priceChecks;
    }

    /** response는 item으로 만든 응답이다. */
    static CurrentPrice currentPriceOf(WishlistItem item, WishlistItemResponse response) {
        return new CurrentPrice(
                item.getProduct().getId(), response.comparedPrice(), item.getPricedAt());
    }
}
