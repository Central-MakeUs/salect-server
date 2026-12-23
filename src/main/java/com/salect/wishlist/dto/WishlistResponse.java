package com.salect.wishlist.dto;

import java.util.List;

/** 위시리스트 전체. */
public record WishlistResponse(List<WishlistItemResponse> items) {}
