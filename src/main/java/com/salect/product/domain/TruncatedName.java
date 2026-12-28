package com.salect.product.domain;

/**
 * 화면이 좁아 끝이 "..."으로 잘린 상품명을 알아보고 표기를 맞춘다.
 *
 * <p>끝이 점 두 개 이상이거나 말줄임표(…, ⋯)이고 그 앞에 글자나 숫자가 있으면 잘린 이름이다. 데이터베이스에서 잘린 이름을 빼는 조회({@code
 * ProductRepository.findMatches})도 같은 규칙을 쓴다.
 */
public final class TruncatedName {

    private static final String ELLIPSIS = "...";
    private static final String ELLIPSIS_CHARACTERS = "…⋯";
    private static final int MAX_LENGTH = 200;

    private TruncatedName() {}

    /** 잘린 이름의 끝을 "..."으로 통일한다. 잘리지 않은 이름과 null, 저장할 수 있는 길이를 넘는 이름은 그대로 돌려준다. */
    public static String normalize(String name) {
        if (!isTruncated(name) || name.length() > MAX_LENGTH) {
            return name;
        }
        String prefix = prefixOf(name);
        int maxPrefixLength = MAX_LENGTH - ELLIPSIS.length();
        if (prefix.length() > maxPrefixLength) {
            boolean isInsideCharacter =
                    Character.isHighSurrogate(prefix.charAt(maxPrefixLength - 1));
            prefix =
                    prefix.substring(0, isInsideCharacter ? maxPrefixLength - 1 : maxPrefixLength)
                            .stripTrailing();
        }
        return prefix + ELLIPSIS;
    }

    public static boolean isTruncated(String name) {
        if (name == null) {
            return false;
        }
        int end = ellipsisStart(name);
        String ellipsis = name.substring(end);
        boolean isEllipsis =
                ellipsis.length() > 1
                        || (ellipsis.length() == 1 && ELLIPSIS_CHARACTERS.contains(ellipsis));
        return isEllipsis
                && name.substring(0, end).codePoints().anyMatch(Character::isLetterOrDigit);
    }

    /** 잘린 이름에서 끝의 "..."을 뺀 앞부분. */
    public static String prefixOf(String name) {
        return name.substring(0, ellipsisStart(name)).stripTrailing();
    }

    private static int ellipsisStart(String name) {
        int start = name.length();
        while (start > 0 && isEllipsisCharacter(name.charAt(start - 1))) {
            start--;
        }
        return start;
    }

    private static boolean isEllipsisCharacter(char character) {
        return character == '.' || ELLIPSIS_CHARACTERS.indexOf(character) >= 0;
    }
}
