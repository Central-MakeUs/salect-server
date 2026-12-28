package com.salect.product.domain;

/** 지금 판매가가 보통 가격에 견줘 어느 편인지. */
public enum PriceLevel {
    /** 최저가보다 싸거나 보통 가격의 90% 이하다. */
    CHEAP,
    AVERAGE,
    /** 보통 가격의 110% 이상이다. */
    EXPENSIVE;

    /** 기록이 충분할(SUFFICIENT) 때만 부른다. 보통 가격이 없고 최저가보다 싸지도 않으면 판단할 수 없어 null이다. */
    public static PriceLevel of(int salePrice, int lowestPrice, Integer usualPrice) {
        if (salePrice < lowestPrice) {
            return CHEAP;
        }
        if (usualPrice == null) {
            return null;
        }
        if (salePrice * 10L <= usualPrice * 9L) {
            return CHEAP;
        }
        return salePrice * 10L >= usualPrice * 11L ? EXPENSIVE : AVERAGE;
    }
}
