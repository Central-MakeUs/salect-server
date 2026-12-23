package com.salect.wishlist.dto;

/** 담기 결과. ALREADY_IN이면 새로 추가하지 않고 더 나중 캡처의 가격과 분류만 반영한 것이다. */
public enum WishlistAddStatus {
    ADDED,
    ALREADY_IN
}
