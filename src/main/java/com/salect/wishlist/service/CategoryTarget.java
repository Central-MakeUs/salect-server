package com.salect.wishlist.service;

import com.salect.product.service.ProductCandidate;
import com.salect.wishlist.domain.ProductCategory;

/**
 * 담지 않고 분류만 채울 상품 하나.
 *
 * @param canRename candidate로 상품의 이름을 바꿔도 되는지.
 * @param productId 지금 담으면 이어질 공용 상품. 아직 없거나 잘린 이름에 맞는 상품이 하나가 아니면 null이다.
 * @param category 앱이 읽은 분류. 읽지 못했으면 ETC다.
 */
public record CategoryTarget(
        ProductCandidate candidate, boolean canRename, Long productId, ProductCategory category) {

    boolean isCategoryMissing() {
        return category == ProductCategory.ETC;
    }
}
