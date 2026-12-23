package com.salect.wishlist.dto;

/** 담기 결과. ALREADY_IN이면 새로 추가하지 않고, 지금 가격보다 나중 캡처일 때만 가격과 분류를 반영한 것이다. 분류가 ETC면 반영하지 않는다. */
public enum WishlistAddStatus {
    ADDED,
    ALREADY_IN
}
