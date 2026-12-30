package com.salect.wishlist.domain;

/** 위시리스트 상품의 지금 가격이 어디서 왔는지. */
public enum WishlistPriceSource {
    /** 회원의 캡처. */
    CAPTURED,
    /** 회원이 직접 입력하거나 고쳤다. 다른 회원이나 운영진의 가격으로 바꾸지 않는다. */
    EDITED,
    /** 다른 회원의 캡처나 운영진 등록을 따라갔다. */
    FOLLOWED
}
