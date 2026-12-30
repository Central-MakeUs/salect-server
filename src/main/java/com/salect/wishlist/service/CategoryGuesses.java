package com.salect.wishlist.service;

import com.salect.product.domain.Product;
import com.salect.wishlist.domain.CategoryRule;
import com.salect.wishlist.domain.ProductCategory;
import java.util.Map;

/** 앱이 읽지 못한 분류를 채운다. 같은 상품에서 앱이 가장 많이 읽은 분류를 먼저 쓰고, 없으면 상품명의 단어로 찾는다. */
record CategoryGuesses(Map<Long, ProductCategory> mostCaptured) {

    // 잘린 이름만 같은 상품은 서로 다른 상품일 수 있어 남이 읽은 분류를 쓰지 않는다
    ProductCategory guess(Product product) {
        ProductCategory captured =
                product.isNameTruncated() ? null : mostCaptured.get(product.getId());
        return captured != null ? captured : CategoryRule.find(product.getName());
    }
}
