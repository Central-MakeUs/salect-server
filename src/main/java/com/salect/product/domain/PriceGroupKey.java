package com.salect.product.domain;

/**
 * 색만 다른 상품끼리 같아지는 값. 값이 같은 상품은 가격 기록을 함께 쓴다.
 *
 * <p>같은 상품의 키가 달라지게 규칙을 바꾸면, 다음 번호의 마이그레이션을 추가해 이미 있는 상품도 다시 계산한다.
 */
public final class PriceGroupKey {

    private static final int MAX_LENGTH = 500;

    private PriceGroupKey() {}

    /** 브랜드와 상품명은 정리한 값이다. 브랜드를 모르거나 이름이 잘렸거나 키가 너무 길면 null이고, 그 상품은 자기 기록만 쓴다. */
    public static String of(String brand, String name) {
        if (brand == null || TruncatedName.isTruncated(name)) {
            return null;
        }
        // 정리한 값에는 줄바꿈이 없어 브랜드와 이름의 경계가 섞이지 않는다
        String key = ColorRule.fold(brand) + "\n" + ColorRule.split(name).key();
        return key.codePointCount(0, key.length()) > MAX_LENGTH ? null : key;
    }
}
