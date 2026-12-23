package com.salect.product.repository;

/** 운영진 가격을 새로 넣은 건수와 값을 바꾼 건수. 이미 같은 값이던 것은 어디에도 세지 않는다. */
public interface AdminPriceUpsertCount {

    int getAddedCount();

    int getReplacedCount();
}
