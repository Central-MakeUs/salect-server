package com.salect.wishlist.dto;

import java.util.List;

/** 담기 결과. 요청한 상품 순서와 같다. */
public record WishlistAddResponse(List<WishlistAddResult> results) {}
