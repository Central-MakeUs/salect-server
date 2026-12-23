package com.salect.product.dto;

/** 판매가와 쿠폰가를 함께 받는 요청. 보내지 않은 값은 null이다. */
public interface PricedItem {

    Integer salePrice();

    Integer couponPrice();
}
