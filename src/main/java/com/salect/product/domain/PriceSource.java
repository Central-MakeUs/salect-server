package com.salect.product.domain;

/** 가격 기록의 출처. */
public enum PriceSource {
    /** 회원이 담은 캡처. */
    USER_CAPTURE,
    /** 보통 가격과 크게 달라, 회원이 맞다고 확인한 뒤에 넣은 캡처. 잘못 확인한 가격을 찾아 지울 수 있게 구분한다. */
    USER_CONFIRMED,
    /** 운영진이 등록한 관측. 상품·날짜마다 하나다. */
    ADMIN
}
