package com.salect.wishlist.repository;

import com.salect.wishlist.domain.ProductCategory;

/** 앱이 한 상품을 어떤 분류로 읽은 횟수. */
public record CapturedCategoryCount(Long productId, ProductCategory category, long count) {}
