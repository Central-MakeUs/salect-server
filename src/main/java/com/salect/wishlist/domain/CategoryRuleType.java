package com.salect.wishlist.domain;

/** 운영진이 등록하는 분류 규칙의 종류. */
public enum CategoryRuleType {
    /** 브랜드와 모델명이 맞으면 쓴다. */
    MODEL,
    /** 브랜드가 맞으면 쓴다. */
    BRAND,
    /** 이름에 어떤 말이 함께 있으면 마지막 단어의 분류를 바꾼다. */
    WORD
}
