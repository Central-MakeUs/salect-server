package com.salect.product.domain;

import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/** 캡처에서 여러 줄로 읽힌 상품명을 한 줄로 이으면서, 줄이 바뀐 자리를 붙일지 띄울지 정한다. */
public final class LineBreaks {

    // 꾸밈말 둘까지 붙은 가장 긴 색은 영문 24글자, 한글 13글자이고 반각 한글이면 세 배가 된다. 이보다 긴 낱말은 색과 견주지 않는다
    private static final int MAX_COLOR_LENGTH = 50;

    // 낱자마다 줄이 바뀐 한글도 정리하면 세 글자가 하나로 줄 뿐이라, 이보다 길면 상품명 200자를 반드시 넘는다
    private static final int MAX_DECIDED_LENGTH = 600;

    // 이름 어디에 있어도 색인 낱말
    private static final Pattern COLOR = Pattern.compile(ColorRule.COLOR);
    // "크림"처럼 자리에 따라 색으로 보는 말까지 넣은 것
    private static final Pattern COLOR_OR_POSITIONAL =
            Pattern.compile(ColorRule.COLOR + "|" + ColorRule.POSITIONAL);

    private static final Set<String> LISTED_COLORS =
            Stream.of(
                            ColorWords.KOREAN,
                            ColorWords.ENGLISH,
                            ColorWords.POSITIONAL_KOREAN,
                            ColorWords.POSITIONAL_ENGLISH)
                    .flatMap(List::stream)
                    .collect(Collectors.toUnmodifiableSet());

    // 색 단어로 시작하지만 색이 아닌 옷 이름. 조각만 보면 색이라 띄우게 된다
    private static final Set<String> GARMENTS = Set.of("블루종");

    private LineBreaks() {}

    /**
     * 한 줄로 이은 상품명. isColorGuessed는 조각이 색이라고 짐작해 띄운 자리가 있는지다. "그린/란드"처럼 색이 아닌 말이 갈렸을 수 있어, 이런 이름으로는
     * 상품의 이름을 바꾸지 않는다.
     */
    public record JoinedName(String name, boolean isColorGuessed) {}

    /** 정리하기 전의 상품명을 받는다. 정리하면 줄바꿈이 공백이 되어 알아볼 수 없다. 줄바꿈이 없거나 원문이 지나치게 길면 그대로 돌려준다. */
    public static JoinedName join(String name) {
        if (name == null || name.length() > ProductText.MAX_RAW_LENGTH || name.indexOf('\n') < 0) {
            return new JoinedName(name, false);
        }
        StringBuilder joined = new StringBuilder();
        boolean isColorGuessed = false;
        for (String rawLine : name.split("\n")) {
            String line = ProductText.normalize(rawLine);
            if (line.isEmpty()) {
                continue;
            }
            if (!joined.isEmpty()) {
                Joint joint =
                        joined.length() > MAX_DECIDED_LENGTH
                                ? Joint.SPACED
                                : Joint.of(lastPiece(joined), firstPiece(line));
                if (joint != Joint.ATTACHED) {
                    joined.append(' ');
                }
                isColorGuessed |= joint == Joint.SPACED_BY_COLOR;
            }
            joined.append(line);
        }
        return new JoinedName(joined.toString(), isColorGuessed);
    }

    /** 줄이 바뀐 자리를 잇는 방법. */
    private enum Joint {
        ATTACHED,
        SPACED,
        SPACED_BY_COLOR;

        static Joint of(String before, String after) {
            if (before.isEmpty() || after.isEmpty()) {
                return SPACED;
            }
            String word = before + after;
            // "보라/색", "블루/종"처럼 조각만으로도 색인 말이 있어, 이은 낱말부터 본다
            if (isListedColor(word)
                    || MisreadWords.isMisread(word)
                    || isCut(GARMENTS.stream(), word, after)) {
                return ATTACHED;
            }
            if (isColorPiece(COLOR, before) || isColorPiece(COLOR_OR_POSITIONAL, after)) {
                return SPACED_BY_COLOR;
            }
            // 색인 조각은 위에서 걸렀으므로, 여기서 이은 낱말이 색이면 색의 가운데에서 줄이 바뀐 것이다
            boolean isOneWord =
                    isSingleCharacter(before)
                            || isSingleCharacter(after)
                            || matches(COLOR_OR_POSITIONAL, word)
                            || isCut(attachableColors(), word, after);
            return isOneWord ? ATTACHED : SPACED;
        }
    }

    private static boolean isListedColor(String word) {
        return word.length() <= MAX_COLOR_LENGTH && LISTED_COLORS.contains(ColorRule.fold(word));
    }

    private static boolean isColorPiece(Pattern color, String piece) {
        // "틸"과 "탄"은 "스틸", "방탄"처럼 잘린 낱말의 끝일 때가 많다
        return (!isSingleCharacter(piece) && matches(color, piece))
                || MisreadWords.isMisread(piece);
    }

    /** 이은 낱말이 words의 단어로 끝나고, 그 단어가 뒤 조각보다 길어 줄바꿈에서 잘렸는지. */
    private static boolean isCut(Stream<String> words, String joined, String after) {
        String folded = ColorRule.fold(joined);
        int afterLength = ColorRule.fold(after).length();
        return words.anyMatch(word -> word.length() > afterLength && folded.endsWith(word));
    }

    /** 앞말에 붙어도 색인 단어. */
    private static Stream<String> attachableColors() {
        return Stream.concat(
                ColorWords.ATTACHABLE.stream(), MisreadWords.ANSWERS.keySet().stream());
    }

    private static boolean matches(Pattern color, String word) {
        return word.length() <= MAX_COLOR_LENGTH && color.matcher(ColorRule.fold(word)).matches();
    }

    private static boolean isSingleCharacter(String piece) {
        return piece.codePointCount(0, piece.length()) == 1;
    }

    /** 줄 끝의 조각. 기호에 닿아 없으면 빈 문자열이다. 길면 색과 견줄 수 없는 길이까지만 뒤에서 잘라 준다. */
    private static String lastPiece(CharSequence line) {
        int start = line.length();
        while (start > 0 && line.length() - start <= MAX_COLOR_LENGTH) {
            int character = Character.codePointBefore(line, start);
            if (!isWordCharacter(character)) {
                break;
            }
            start -= Character.charCount(character);
        }
        return line.subSequence(start, line.length()).toString();
    }

    /** 줄 처음의 조각. lastPiece와 같은 규칙으로 앞에서 자른다. 결합 문자로 시작하면 조각으로 보지 않는다. 앞 줄의 글자와 합쳐지면 안 된다. */
    private static String firstPiece(String line) {
        if (isMark(line.codePointAt(0))) {
            return "";
        }
        int end = 0;
        while (end < line.length() && end <= MAX_COLOR_LENGTH) {
            int character = line.codePointAt(end);
            if (!isWordCharacter(character)) {
                break;
            }
            end += Character.charCount(character);
        }
        return line.substring(0, end);
    }

    private static boolean isWordCharacter(int character) {
        return Character.isLetter(character) || isNumber(character) || isMark(character);
    }

    private static boolean isNumber(int character) {
        return switch (Character.getType(character)) {
            case Character.DECIMAL_DIGIT_NUMBER, Character.LETTER_NUMBER, Character.OTHER_NUMBER ->
                    true;
            default -> false;
        };
    }

    private static boolean isMark(int character) {
        return switch (Character.getType(character)) {
            case Character.NON_SPACING_MARK,
                    Character.COMBINING_SPACING_MARK,
                    Character.ENCLOSING_MARK ->
                    true;
            default -> false;
        };
    }
}
