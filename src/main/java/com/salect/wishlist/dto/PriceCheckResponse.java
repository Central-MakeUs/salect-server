package com.salect.wishlist.dto;

/** 캡처한 가격이 맞는지 회원에게 물어볼 때 보여 줄 값. usualPrice는 최근 180일 가격 기록의 중간값이다. [맞아요]로 한 번만 들어온 가격은 뺀다. */
public record PriceCheckResponse(int usualPrice) {}
