package com.salect.wishlist.service;

import com.salect.product.domain.Product;
import com.salect.product.service.ProductCandidate;
import com.salect.wishlist.domain.CategoryRule;
import com.salect.wishlist.domain.ProductCategory;
import com.salect.wishlist.domain.RegisteredCategoryRules;
import java.util.Map;

/** 앱이 읽지 못한 분류를 채운다. 같은 상품에서 앱이 가장 많이 읽은 분류를 먼저 쓰고, 없으면 상품명의 단어와 운영진이 등록한 규칙으로 찾는다. */
record CategoryGuesses(Map<Long, ProductCategory> mostCaptured, RegisteredCategoryRules rules) {

    // 잘린 이름만 같은 상품은 서로 다른 상품일 수 있어 남이 읽은 분류를 쓰지 않는다
    ProductCategory guess(Product product) {
        return guess(product.getId(), ProductCandidate.of(product));
    }

    /** 아직 없는 상품이면 productId가 null이다. */
    ProductCategory guess(Long productId, ProductCandidate product) {
        ProductCategory captured = product.isTruncated() ? null : mostCaptured.get(productId);
        return captured != null
                ? captured
                : CategoryRule.find(product.brand(), product.name(), rules);
    }
}
