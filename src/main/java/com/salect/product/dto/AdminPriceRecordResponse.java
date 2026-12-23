package com.salect.product.dto;

/** 등록 결과. itemCount는 새로 넣은 것, 값을 바꾼 것, 이미 같아서 그대로 둔 것의 합이다. */
public record AdminPriceRecordResponse(
        int itemCount,
        int createdProductCount,
        int addedCount,
        int replacedCount,
        int unchangedCount) {}
