package com.salect.wishlist.domain;

import java.text.Normalizer;
import java.util.Locale;
import java.util.regex.Pattern;

/** 분류를 찾을 때 상품명·브랜드와 규칙의 글자를 같은 표기로 맞춘다. */
public final class CategoryText {

    private static final Pattern SPACES = Pattern.compile("\\s+");

    private CategoryText() {}

    /** 전각과 대문자를 반각과 소문자로 바꾼다. */
    public static String normalize(String text) {
        return Normalizer.normalize(text, Normalizer.Form.NFKC).toLowerCase(Locale.ROOT);
    }

    /** 모델명과 분류 단어처럼 띄어쓰기를 무시하고 비교할 값. */
    public static String withoutSpaces(String text) {
        return SPACES.matcher(normalize(text)).replaceAll("");
    }

    /** 브랜드는 영문 대소문자만 무시한다. 모르는 브랜드는 null이다. */
    public static String brandKey(String brand) {
        return brand == null ? null : brand.toLowerCase(Locale.ROOT);
    }
}
