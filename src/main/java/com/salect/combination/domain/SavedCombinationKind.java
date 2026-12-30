package com.salect.combination.domain;

/** 저장한 조합의 종류. 추천 조합의 목적({@link CombinationKind})에, 회원이 상품을 고른 CUSTOM을 더했다. */
public enum SavedCombinationKind {
    MAX_DISCOUNT,
    MAX_COUNT,
    VARIETY,
    MUST_BUY_ONLY,
    CUSTOM
}
