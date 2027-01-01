package com.salect.product.domain;

import java.text.Normalizer;
import java.util.regex.Pattern;

/** 브랜드와 상품명의 공백과 유니코드 표현을 맞춘다. 같은 상품인지는 정리한 값에서 상품명의 공백과 _를 빼고 비교한다. */
public final class ProductText {

    // 캡처에서 읽은 글자에는 전각 공백이나 줄바꿈 없는 공백도 섞인다
    private static final Pattern WHITESPACES =
            Pattern.compile("\\s+", Pattern.UNICODE_CHARACTER_CLASS);

    // NFC로 바꾸는 시간은 결합 문자가 이어지면 길이의 제곱으로 늘어난다. 상품명 200자는 자모가 풀려도 600자라, 공백이 많이 섞여도 넉넉한 값이다
    static final int MAX_RAW_LENGTH = 2_000;

    private ProductText() {}

    /**
     * 앞뒤 공백을 떼고 이어진 공백을 하나로 줄이고 NFC로 맞춘다. null은 그대로 돌려준다. 원문이 지나치게 길면 정리하지 않으므로 길이 검사(@Size)와 함께
     * 쓴다.
     */
    public static String normalize(String text) {
        if (text == null || text.length() > MAX_RAW_LENGTH) {
            return text;
        }
        // 한글은 기기에 따라 자모가 풀린 채(NFD) 올 수 있다
        String composed = Normalizer.normalize(text, Normalizer.Form.NFC);
        return WHITESPACES.matcher(composed).replaceAll(" ").strip();
    }

    /** 정리한 상품명에서 공백과 _를 뺀다. {@code ProductRepository}의 쿼리도 같은 규칙을 쓴다. */
    public static String removeSpacing(String name) {
        return name.replace(" ", "").replace("_", "");
    }

    /** {@link #removeSpacing}한 값끼리의 startsWith와 같다. 담기 한 번에 이름을 수십만 번 견줄 수 있어 문자열을 새로 만들지 않는다. */
    public static boolean startsWithIgnoringSpacing(String name, String prefix) {
        int i = 0;
        for (int j = 0; j < prefix.length(); j++) {
            if (isSpacing(prefix.charAt(j))) {
                continue;
            }
            while (i < name.length() && isSpacing(name.charAt(i))) {
                i++;
            }
            if (i == name.length() || name.charAt(i) != prefix.charAt(j)) {
                return false;
            }
            i++;
        }
        return true;
    }

    private static boolean isSpacing(char character) {
        return character == ' ' || character == '_';
    }

    /** 정리한 브랜드. 남는 글자가 없으면 브랜드를 모르는 것(null)으로 본다. */
    public static String normalizeBrand(String brand) {
        String normalized = normalize(brand);
        return normalized == null || normalized.isEmpty() ? null : normalized;
    }
}
