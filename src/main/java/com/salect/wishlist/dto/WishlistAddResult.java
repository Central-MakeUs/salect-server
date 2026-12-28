package com.salect.wishlist.dto;

import io.swagger.v3.oas.annotations.media.Schema;

/** 상품 하나의 담기 결과. previousSalePrice는 이미 담긴 상품의 판매가가 바뀐 때만, priceCheck는 캡처한 가격을 회원에게 확인해야 할 때만 있다. */
public record WishlistAddResult(
        WishlistAddStatus status,
        @Schema(nullable = true) Integer previousSalePrice,
        WishlistItemResponse item,
        @Schema(
                        nullable = true,
                        description =
                                "이번에 보낸 캡처의 가격을 회원에게 물어봐야 할 때만 있다."
                                        + " 상품의 지금 가격이 확인을 기다리는지는 item.priceCheck로 본다.")
                PriceCheckResponse priceCheck) {}
