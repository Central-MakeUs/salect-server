package com.salect.product.domain;

/** 가격 기록의 출처. */
public enum PriceSource {
    /** 회원이 담은 캡처. */
    USER_CAPTURE,
    /** 운영진이 등록한 관측. 상품·날짜마다 하나다. */
    ADMIN
}
