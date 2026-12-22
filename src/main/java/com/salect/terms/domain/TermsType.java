package com.salect.terms.domain;

/** 약관 종류. 앱과의 계약이므로 배포된 값은 바꾸지 않는다. */
public enum TermsType {
    /** 이용약관 */
    SERVICE,
    /** 개인정보 */
    PRIVACY,
    /** 가격 익명 활용 */
    PRICE_DATA
}
