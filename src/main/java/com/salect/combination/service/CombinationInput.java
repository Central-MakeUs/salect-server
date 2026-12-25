package com.salect.combination.service;

import com.salect.event.domain.CartCoupon;
import com.salect.wishlist.dto.WishlistItemResponse;
import java.util.List;

/** 추천을 계산하는 데 필요한 값. 예산을 정하지 않았으면 budget은 null이다. */
record CombinationInput(
        Integer budget, List<WishlistItemResponse> items, List<CartCoupon> coupons) {}
