package com.salect.product.domain;

/** 잘못 읽었을 만큼 보통 가격과 차이 나는 가격을 가리는 규칙. */
public final class PriceOutlier {

    private PriceOutlier() {}

    /** 보통 가격의 절반 이하이거나 2배 이상이면 true다. */
    public static boolean isOutlier(int salePrice, int usualPrice) {
        return salePrice * 2L <= usualPrice || salePrice >= usualPrice * 2L;
    }
}
