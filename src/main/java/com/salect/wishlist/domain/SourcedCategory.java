package com.salect.wishlist.domain;

/** 분류와 그 분류가 어디서 왔는지. */
public record SourcedCategory(ProductCategory category, CategorySource source) {}
