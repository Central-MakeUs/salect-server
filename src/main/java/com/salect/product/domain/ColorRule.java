package com.salect.product.domain;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.regex.MatchResult;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * 상품명을 색을 뺀 비교용 이름과 색 이름으로 나눈다.
 *
 * <p>잘린 이름의 마지막 낱말은 뒤가 잘린 다른 말일 수 있어("블루..."는 "블루종") 색으로 보지 않는다.
 *
 * <p>정규식은 되돌아가며 다시 맞춰 보는 양이 이름 길이에 따라 폭주하지 않도록, 반복은 되도록 소유형(++, *+)으로 쓴다.
 */
public final class ColorRule {

    private static final int MIN_KEY_LENGTH = 2;

    private static final String WORD_START = "(?<![\\p{L}\\p{N}\\p{M}])";
    private static final String WORD_END = "(?![\\p{L}\\p{N}\\p{M}])";
    private static final String NOT_PROPER_NAME = "(?!\\s*+(?:라벨|label|에디션|edition))";
    private static final String SYMBOLS = "[^\\p{L}\\p{N}]*+";
    private static final String SYMBOLS_IN_BRACKETS = "[^\\p{L}\\p{N}()]";

    // "딥블루", "다크애쉬그레이"처럼 색에 붙여 쓴 꾸밈말. 두 개까지 받는다
    private static final String ATTACHED_MODIFIER =
            anyOf(ColorWords.MODIFIER_KOREAN, ColorWords.MODIFIER_ENGLISH) + "{0,2}";
    private static final String COLOR =
            ATTACHED_MODIFIER + anyOf(ColorWords.KOREAN, ColorWords.ENGLISH);
    private static final String POSITIONAL =
            ATTACHED_MODIFIER + anyOf(ColorWords.POSITIONAL_KOREAN, ColorWords.POSITIONAL_ENGLISH);
    private static final String MODIFIER =
            "(?:"
                    + POSITIONAL
                    + "|"
                    + anyOf(ColorWords.MODIFIER_KOREAN, ColorWords.MODIFIER_ENGLISH)
                    + ")";
    // (?>)로 묶지 않는다. 자바는 (?:)의 반복에서만 이미 실패한 자리를 기억해 건너뛰므로, 묶으면 "다크 다크 ..."가 느려진다
    private static final String MODIFIERS =
            "(?:" + WORD_START + MODIFIER + "[\\s-]++)*" + WORD_START;

    // "팬츠차콜", "세트다크 차콜"처럼 띄어쓰기나 기호가 빠져 앞말에 붙은 색. "라이트" 같은 다른 꾸밈말은 앞말의 끝일 수 있어 보지 않는다
    private static final String ATTACHED_COLOR =
            "(?:(?:다크|dark)[\\s-]*+)?" + anyOf(ColorWords.ATTACHABLE);

    private static final Pattern PRODUCT_CODE =
            Pattern.compile("\\s/\\s*+(?=[a-z-]*+\\d)[a-z0-9-]++\\s*+$");
    // "1.5 COLOR", "DC1234 컬러"의 숫자는 색의 개수가 아니라 상품을 가리는 이름이다
    private static final Pattern COLOR_COUNT =
            Pattern.compile(WORD_START + "(?<!\\.)(\\d{1,2}\\s*+(?:colors?|컬러))" + WORD_END);
    private static final Pattern COLOR_ADDED = Pattern.compile("컬러\\s*+추가");

    // 색 이름은 항상 1번 그룹이다. 묶음 표기(COLOR_COUNT)도 적힌 그대로 색 이름으로 쓴다
    private static final Pattern COLOR_ANYWHERE =
            Pattern.compile(
                    "("
                            + MODIFIERS
                            + COLOR
                            + "|"
                            + ATTACHED_COLOR
                            + ")"
                            + WORD_END
                            + NOT_PROPER_NAME);
    private static final Pattern COLOR_AFTER_DIGIT =
            Pattern.compile(
                    "(?<=\\d)(" + anyOf(ColorWords.ENGLISH) + ")" + WORD_END + NOT_PROPER_NAME);
    private static final Pattern POSITIONAL_IN_BRACKETS =
            Pattern.compile(
                    "\\(%1$s*+((?>%2$s%3$s%1$s++)*%2$s%4$s)%1$s*+\\)"
                            .formatted(SYMBOLS_IN_BRACKETS, WORD_START, MODIFIER, POSITIONAL));
    private static final Pattern POSITIONAL_AT_END =
            Pattern.compile("(" + MODIFIERS + POSITIONAL + ")" + SYMBOLS + "$");
    private static final Pattern COLOR_IN_LIST =
            Pattern.compile(
                    "("
                            + MODIFIERS
                            + "(?:"
                            + COLOR
                            + "|"
                            + POSITIONAL
                            + ")|"
                            + ATTACHED_COLOR
                            + ")"
                            + WORD_END
                            + NOT_PROPER_NAME);

    // "브랜드 x 오프화이트"의 오프화이트는 협업한 브랜드 이름이다. x 앞이 색이면(1번 그룹) 색을 나열한 것이다.
    // 글자 x와 달리 기호 ×는 앞말에 붙여 써도 협업 표기다
    private static final Pattern OFF_WHITE_AFTER_X =
            Pattern.compile(
                    "(?:("
                            + WORD_START
                            + "(?:"
                            + COLOR
                            + "|"
                            + POSITIONAL
                            + ")|"
                            + ATTACHED_COLOR
                            + ")[\\s)\\]]*+)?(?:"
                            + WORD_START
                            + "x|×)[\\s(\\[]*+(오프[\\s-]*+화이트|off[\\s-]*+white)"
                            + WORD_END);

    // 색으로 보지 않을 낱말을 가려 둘 글자. 색 목록의 어느 말과도 맞지 않는 글자여야 한다
    private static final char HIDDEN = 'x';

    private static final Pattern WORD_CHARACTER = Pattern.compile("[\\p{L}\\p{N}\\p{M}]");
    private static final Pattern LETTER_OR_NUMBER = Pattern.compile("[\\p{L}\\p{N}]");
    // 숫자 사이의 점은 남긴다. "1.5"와 "15"는 다른 상품이다
    private static final Pattern NOT_KEY_CHARACTERS =
            Pattern.compile("(?:(?!(?<=\\d)\\.\\d)[^\\p{L}\\p{N}])++");
    private static final Pattern COLOR_SEPARATOR =
            Pattern.compile("[^\\p{L}\\p{N}\\p{Ps}\\p{Pe}]*+");

    private final String name;
    private final StringBuilder text = new StringBuilder();
    // text의 각 글자가 name의 몇 번째 글자에서 왔는지. 합쳐진 글자를 풀면 자리가 달라진다
    private final List<Integer> sources = new ArrayList<>();
    private final BitSet colorCharacters = new BitSet();

    private ColorRule(String name) {
        this.name = name;
        int source = 0;
        while (source < name.length()) {
            int character = name.codePointAt(source);
            String folded = fold(Character.toString(character));
            text.append(folded);
            sources.addAll(Collections.nCopies(folded.length(), source));
            source += Character.charCount(character);
        }
    }

    /** 상품명은 정리한 값이다. */
    public static ColorlessName split(String name) {
        ColorRule rule = new ColorRule(name);
        if (TruncatedName.isTruncated(name)) {
            rule.removeColorsExceptLastWord();
        } else {
            rule.removeColors();
        }
        return new ColorlessName(rule.key(), rule.colorName());
    }

    /** 영문 대소문자와 전각·반각을 구분하지 않는 표기로 바꾼다. */
    static String fold(String text) {
        return Normalizer.normalize(text, Normalizer.Form.NFKC).toLowerCase(Locale.ROOT);
    }

    // 마지막 낱말을 잘라 내면 그 앞의 말이 이름 끝이 되어 색으로 잡힌다. 자리를 남긴 채 가렸다가 되돌린다
    private void removeColorsExceptLastWord() {
        int nameEnd = TruncatedName.prefixOf(name).length();
        while (!isWordCharacter(name.codePointBefore(nameEnd))) {
            nameEnd -= Character.charCount(name.codePointBefore(nameEnd));
        }
        int nameStart = nameEnd;
        while (nameStart > 0 && isWordCharacter(name.codePointBefore(nameStart))) {
            nameStart -= Character.charCount(name.codePointBefore(nameStart));
        }
        int start = textIndexOf(nameStart);
        int end = textIndexOf(nameEnd);
        String lastWord = text.substring(start, end);
        hide(start, end);
        removeColors();
        text.replace(start, end, lastWord);
    }

    private static boolean isWordCharacter(int character) {
        return WORD_CHARACTER.matcher(Character.toString(character)).matches();
    }

    private int textIndexOf(int nameIndex) {
        int index = 0;
        while (index < sources.size() && sources.get(index) < nameIndex) {
            index++;
        }
        return index;
    }

    private void removeColors() {
        List<MatchResult> brands =
                OFF_WHITE_AFTER_X
                        .matcher(text.toString())
                        .results()
                        .filter(match -> match.group(1) == null)
                        .toList();
        brands.forEach(brand -> hide(brand.start(2), brand.end(2)));
        removeVisibleColors();
        // 색 목록의 꼬리로 이미 지운 자리는 되돌리지 않는다
        brands.stream()
                .filter(brand -> text.charAt(brand.start(2)) == HIDDEN)
                .forEach(brand -> text.replace(brand.start(2), brand.end(2), brand.group(2)));
    }

    private void removeVisibleColors() {
        blankAll(PRODUCT_CODE);
        removeAll(COLOR_COUNT);
        blankAll(COLOR_ADDED);
        removeColorList();
        removeAll(COLOR_AFTER_DIGIT);
        removeAll(COLOR_ANYWHERE);
        // 끝의 색을 빼면 그 앞의 말이 새로 끝이 된다
        boolean isRemoved = true;
        while (isRemoved) {
            isRemoved = removeAll(POSITIONAL_IN_BRACKETS) | removeAll(POSITIONAL_AT_END);
        }
    }

    // "이름 - 블랙:팬텀". 한 조각이 통째로 색이면 목록에 없는 색이 섞여 있어도 꼬리를 모두 뺀다.
    // "이름 - 골드 로저: 원피스"처럼 색이 조각의 일부뿐이면 색이 아닌 이름으로 본다
    private void removeColorList() {
        int start = text.lastIndexOf(" - ");
        if (start < 0 || text.indexOf(":", start) < 0) {
            return;
        }
        Matcher matcher = COLOR_IN_LIST.matcher(text.toString()).region(start, text.length());
        matcher.useTransparentBounds(true);
        List<MatchResult> colors = matcher.results().toList();
        if (hasColorOnlyPart(start, colors)) {
            colors.forEach(color -> markColor(color.start(1), color.end(1)));
            blank(start, text.length());
        }
    }

    // 색을 지운 자리에 글자가 남지 않은 조각을 찾는다
    private boolean hasColorOnlyPart(int start, List<MatchResult> colors) {
        StringBuilder rest = new StringBuilder(text);
        colors.forEach(
                color ->
                        rest.replace(
                                color.start(1),
                                color.end(1),
                                " ".repeat(color.end(1) - color.start(1))));
        int partStart = start;
        while (partStart < text.length()) {
            int colon = text.indexOf(":", partStart);
            int partEnd = colon < 0 ? text.length() : colon;
            boolean hadLetter = hasLetterOrNumber(text.substring(partStart, partEnd));
            if (hadLetter && !hasLetterOrNumber(rest.substring(partStart, partEnd))) {
                return true;
            }
            partStart = partEnd + 1;
        }
        return false;
    }

    private static boolean hasLetterOrNumber(String part) {
        return LETTER_OR_NUMBER.matcher(part).find();
    }

    private void blankAll(Pattern pattern) {
        Matcher matcher = pattern.matcher(text.toString());
        while (matcher.find()) {
            blank(matcher.start(), matcher.end());
        }
    }

    private boolean removeAll(Pattern pattern) {
        Matcher matcher = pattern.matcher(text.toString());
        boolean isFound = false;
        while (matcher.find()) {
            markColor(matcher.start(1), matcher.end(1));
            blank(matcher.start(1), matcher.end(1));
            isFound = true;
        }
        return isFound;
    }

    private void hide(int start, int end) {
        text.replace(start, end, Character.toString(HIDDEN).repeat(end - start));
    }

    // 지운 자리를 공백으로 남겨 앞뒤 말이 붙지 않고 sources의 자리도 그대로 맞게 한다
    private void blank(int start, int end) {
        text.replace(start, end, " ".repeat(end - start));
    }

    private void markColor(int start, int end) {
        int last = sources.get(end - 1);
        colorCharacters.set(sources.get(start), last + Character.charCount(name.codePointAt(last)));
    }

    private String key() {
        String key = fold(NOT_KEY_CHARACTERS.matcher(text).replaceAll(""));
        // 남은 이름이 너무 짧으면 서로 다른 상품이 합쳐지므로 기호까지 그대로 둔 이름을 쓴다
        return key.codePointCount(0, key.length()) < MIN_KEY_LENGTH ? fold(name) : key;
    }

    private String colorName() {
        List<String> colors = new ArrayList<>();
        int start = colorCharacters.nextSetBit(0);
        while (start >= 0) {
            int end = colorCharacters.nextClearBit(start);
            int next = colorCharacters.nextSetBit(end);
            // "블랙/화이트"처럼 기호로만 이어진 색은 적힌 그대로 한 덩어리로 둔다
            while (next >= 0 && COLOR_SEPARATOR.matcher(name.substring(end, next)).matches()) {
                end = colorCharacters.nextClearBit(next);
                next = colorCharacters.nextSetBit(end);
            }
            colors.add(name.substring(start, end));
            start = next;
        }
        return colors.isEmpty()
                ? null
                : colors.stream().distinct().collect(Collectors.joining(" "));
    }

    // 긴 말부터 맞춰 "멜란지 그레이"가 "멜란지"로 잘리지 않게 한다
    @SafeVarargs
    private static String anyOf(List<String>... words) {
        return Stream.of(words)
                .flatMap(List::stream)
                .distinct()
                .sorted(Comparator.comparing(String::length).reversed())
                .map(word -> word.replace(" ", "\\s++"))
                .collect(Collectors.joining("|", "(?:", ")"));
    }
}
