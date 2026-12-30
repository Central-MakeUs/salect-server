package com.salect.combination.service;

import com.salect.combination.dto.SampleCombinationItemRequest;
import com.salect.product.domain.TruncatedName;
import com.salect.product.service.ProductCandidate;
import com.salect.wishlist.domain.ProductCategory;

/** 예시 조합을 계산할 상품 하나. 예시 상품이면 requestIndex가 null이다. */
record SampleItem(Integer requestIndex, SampleCombinationItemRequest product) {

    /** 값이 같으면 같은 상품이다. */
    ProductCandidate candidate() {
        return new ProductCandidate(product.brand(), TruncatedName.normalize(product.name()));
    }

    boolean isSample() {
        return requestIndex == null;
    }

    /** 뒤에 또 보낸 같은 상품의 값을 쓴다. 위시리스트에 다시 담을 때처럼, 분류를 읽지 못했으면(ETC) 앞의 분류를 남긴다. */
    SampleItem replacedBy(SampleItem later) {
        if (later.product.category() != ProductCategory.ETC) {
            return later;
        }
        return later.withCategory(product.category());
    }

    SampleItem withCategory(ProductCategory category) {
        return new SampleItem(
                requestIndex,
                new SampleCombinationItemRequest(
                        product.brand(),
                        product.name(),
                        category,
                        product.salePrice(),
                        product.couponPrice()));
    }
}
