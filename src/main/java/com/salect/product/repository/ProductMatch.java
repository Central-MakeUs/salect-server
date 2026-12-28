package com.salect.product.repository;

/** 잘린 이름에 맞는 상품을 찾은 결과. 맞는 상품이 하나면 productId만, 여럿이고 모두 색만 다르면 priceGroupKey만 있다. 없는 값은 null이다. */
public interface ProductMatch {

    Long getProductId();

    String getPriceGroupKey();
}
