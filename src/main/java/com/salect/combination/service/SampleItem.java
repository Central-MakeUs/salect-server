package com.salect.combination.service;

import com.salect.combination.dto.SampleCombinationItemRequest;
import com.salect.product.domain.TruncatedName;
import com.salect.product.service.ProductCandidate;
import com.salect.wishlist.domain.ProductCategory;

/**
 * 예시 조합을 계산할 상품 하나. 예시 상품이면 requestIndex가 null이다. newName은 앞에 보낸 같은 상품의 이름이 담을 때 상품의 새 이름이 될 수 있으면
 * 그 이름이고, 없으면 null이다.
 */
record SampleItem(
        Integer requestIndex, SampleCombinationItemRequest product, ProductCandidate newName) {

    SampleItem(Integer requestIndex, SampleCombinationItemRequest product) {
        this(requestIndex, product, null);
    }

    /** 공용 상품을 찾을 이름. */
    ProductCandidate candidate() {
        return newName != null
                ? newName
                : new ProductCandidate(product.brand(), TruncatedName.normalize(product.name()));
    }

    /** candidate로 상품의 이름을 바꿔도 되는지. */
    boolean canRename() {
        return newName != null || !product.isColorGuessed();
    }

    boolean isSample() {
        return requestIndex == null;
    }

    /** 뒤에 또 보낸 같은 상품의 값을 쓴다. 위시리스트에 다시 담을 때처럼, 분류를 읽지 못했으면(ETC) 앞의 분류를 남긴다. */
    SampleItem replacedBy(SampleItem later) {
        ProductCategory category =
                later.product.category() != ProductCategory.ETC
                        ? later.product.category()
                        : product.category();
        return new SampleItem(
                later.requestIndex,
                later.product.withCategory(category),
                canRename() && candidate().hasColor() ? candidate() : null);
    }

    SampleItem withCategory(ProductCategory category) {
        return new SampleItem(requestIndex, product.withCategory(category), newName);
    }
}
