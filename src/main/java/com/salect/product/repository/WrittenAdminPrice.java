package com.salect.product.repository;

import java.time.LocalDate;

/** 새로 넣었거나 값이 바뀐 운영진 가격. 새로 넣었으면 previousSalePrice가 null이고, 쿠폰가만 바뀌었으면 salePrice와 같다. */
public interface WrittenAdminPrice {

    Long getProductId();

    int getSalePrice();

    LocalDate getObservedOn();

    Integer getPreviousSalePrice();
}
