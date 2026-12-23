package com.salect.product.domain;

import java.text.Normalizer;
import java.util.regex.Pattern;

/** 브랜드와 상품명의 공백과 유니코드 표현을 맞춘다. 같은 상품인지는 정리한 값으로 비교한다. */
public final class ProductText {

    // 캡처에서 읽은 글자에는 전각 공백이나 줄바꿈 없는 공백도 섞인다
    private static final Pattern WHITESPACES =
            Pattern.compile("\\s+", Pattern.UNICODE_CHARACTER_CLASS);

    private ProductText() {}

    /** 앞뒤 공백을 떼고 이어진 공백을 하나로 줄이고 NFC로 맞춘다. null은 그대로 돌려준다. */
    public static String normalize(String text) {
        if (text == null) {
            return null;
        }
        // 한글은 기기에 따라 자모가 풀린 채(NFD) 올 수 있다
        String composed = Normalizer.normalize(text, Normalizer.Form.NFC);
        return WHITESPACES.matcher(composed).replaceAll(" ").strip();
    }

    /** 정리한 브랜드. 남는 글자가 없으면 브랜드를 모르는 것(null)으로 본다. */
    public static String normalizeBrand(String brand) {
        String normalized = normalize(brand);
        return normalized == null || normalized.isEmpty() ? null : normalized;
    }
}
