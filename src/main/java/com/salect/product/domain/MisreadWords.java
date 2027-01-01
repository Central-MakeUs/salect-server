package com.salect.product.domain;

import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * 캡처에서 잘못 읽힌 색 단어를 정답 단어로 고친다. 앞말에 붙어 단어 끝에 있어도 고친다.
 *
 * <p>실제로 쓰는 단어를 오답으로 넣으면 맞게 읽은 이름까지 바뀌므로 넣지 않는다.
 */
public final class MisreadWords {

    /** 잘못 읽힌 단어와 정답 단어. 영문 오답은 소문자로 적는다. */
    static final Map<String, String> ANSWERS =
            Map.ofEntries(Map.entry("차골", "차콜"), Map.entry("챠골", "챠콜"));

    private static final Pattern MISREAD_AT_WORD_END =
            Pattern.compile(
                    "(?:" + String.join("|", ANSWERS.keySet()) + ")(?![\\p{L}\\p{N}\\p{M}])",
                    Pattern.CASE_INSENSITIVE);

    private MisreadWords() {}

    static boolean isMisread(String word) {
        return ANSWERS.containsKey(word.toLowerCase(Locale.ROOT));
    }

    /** 정리한 상품명을 받는다. 잘린 이름의 마지막 단어도 고쳐야 전체 이름으로 다시 캡처했을 때 같은 상품으로 잇는다. */
    public static String correct(String name) {
        if (name == null) {
            return null;
        }
        return MISREAD_AT_WORD_END
                .matcher(name)
                .replaceAll(misread -> ANSWERS.get(misread.group().toLowerCase(Locale.ROOT)));
    }
}
