package com.salect.wishlist.dto;

import com.salect.wishlist.domain.WishlistItem;
import java.time.Instant;

/** 담았을 때와 달라진 가격. changeAmount는 지금 판매가에서 담았을 때 가격을 뺀 값이라 내렸으면 음수다. */
public record PriceChangeResponse(int addedPrice, int changeAmount, Instant changedAt) {

    /** 보여 줄 변화가 없으면 null이다. */
    static PriceChangeResponse from(WishlistItem item, Instant now) {
        return item.isPriceChangeShown(now)
                ? new PriceChangeResponse(
                        item.getAddedPrice(),
                        item.getSalePrice() - item.getAddedPrice(),
                        item.getPriceChangedAt())
                : null;
    }
}
