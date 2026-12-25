package com.salect.combination.domain;

/** 목적별로 고른 조합. 서로 같은 조합일 수 있다. */
public record RecommendedCombinations(
        Combination maxDiscount, Combination maxCount, Combination variety) {

    public boolean isAllSame() {
        return maxDiscount.equals(maxCount) && maxCount.equals(variety);
    }
}
