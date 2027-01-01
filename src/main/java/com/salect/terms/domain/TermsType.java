package com.salect.terms.domain;

/** 약관 종류. 앱과의 계약이므로 배포된 값은 바꾸지 않는다. */
public enum TermsType {
    /** 이용약관 */
    SERVICE,
    /** 개인정보 처리방침. 지금은 동의를 받지 않지만 예전에 받은 동의가 저장돼 있다 */
    PRIVACY,
    /** 만 14세 이상 확인 */
    AGE_OVER_14,
    /** 혜택 알림(광고) 수신 */
    BENEFIT_NOTIFICATION
}
