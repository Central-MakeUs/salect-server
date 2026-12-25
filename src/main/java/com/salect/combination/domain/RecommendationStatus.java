package com.salect.combination.domain;

/** 추천 결과의 상태. 여러 개에 해당하면 먼저 적힌 것이다. */
public enum RecommendationStatus {
    BUDGET_REQUIRED,
    EMPTY_WISHLIST,
    MUST_BUY_OVER_BUDGET,
    NO_AFFORDABLE_COMBINATION,
    RECOMMENDED
}
