package com.salect.wishlist.domain;

import com.salect.product.domain.TruncatedName;
import java.text.Normalizer;
import java.util.Arrays;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.function.Function;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * 상품명 속 단어로 1단계 분류를 찾는다. 잘못 고르는 것보다 회원이 바꾸는 편이 나으므로, 확실하지 않으면 ETC다.
 *
 * <p>상품의 종류는 보통 이름 끝에 적으므로 가장 뒤의 단어를 쓴다.
 */
public final class CategoryRule {

    private static final Pattern HANGUL = Pattern.compile("[가-힣]");
    private static final String NOT_AFTER_HANGUL = "(?<![가-힣])";
    private static final String NOT_BEFORE_HANGUL = "(?![가-힣])";
    private static final String NOT_AFTER_ALPHANUMERIC = "(?<![a-z0-9])";
    private static final String NOT_BEFORE_ALPHANUMERIC = "(?![a-z0-9])";
    private static final String SPACES = "\\s*+";

    // 잘린 이름은 괄호가 닫히지 않을 수 있다
    private static final Pattern BRACKETS = Pattern.compile("\\[([^\\]]*+)\\]?+|\\(([^)]*+)\\)?+");
    private static final String BRACKET_SEPARATOR = "/";

    private static final String SET = "세트";
    private static final String SETUP = "셋업";

    // "코트 니트"에서 "코트니"를 지우지 않도록, 띄어쓰기는 목록에 띄어 적은 자리에서만 무시한다
    private static final Pattern IGNORED =
            Pattern.compile(
                    CategoryWords.IGNORED.stream()
                            .sorted(Comparator.comparing(String::length).reversed())
                            .map(CategoryRule::spacedPattern)
                            .collect(Collectors.joining("|")));

    private static final List<Word> PRIMARY =
            Stream.of(
                            wordsOf(CategoryWords.PRIMARY, CategoryRule::wordPattern),
                            wordsOf(
                                    CategoryWords.STANDALONE,
                                    word -> NOT_AFTER_HANGUL + wordPattern(word)),
                            Stream.of(bagSuffix()))
                    .flatMap(Function.identity())
                    .toList();
    private static final List<Word> SECONDARY =
            wordsOf(CategoryWords.SECONDARY, CategoryRule::wordPattern).toList();

    private CategoryRule() {}

    /** 이름이 "..."으로 잘렸으면 뒤에 다른 단어가 이어질 수 있어 확실한 단어로만 찾는다. */
    public static ProductCategory find(String name) {
        String text = Normalizer.normalize(name, Normalizer.Form.NFKC).toLowerCase(Locale.ROOT);
        String outside = removeIgnored(BRACKETS.matcher(text).replaceAll(" "));
        TreeMap<Integer, FoundWord> primary = findAll(PRIMARY, outside);
        if (isMixedSet(text, primary.values())) {
            return ProductCategory.ETC;
        }
        if (!primary.isEmpty()) {
            return overriddenCategory(primary.lastEntry().getValue().word(), text);
        }
        if (TruncatedName.isTruncated(name) || text.contains(SETUP)) {
            return ProductCategory.ETC;
        }
        String inside = removeIgnored(insideBrackets(text));
        return findLast(SECONDARY, outside)
                .or(() -> findLast(PRIMARY, inside))
                .or(() -> findLast(SECONDARY, inside))
                .map(Word::category)
                .orElse(ProductCategory.ETC);
    }

    private static String removeIgnored(String text) {
        return IGNORED.matcher(text).replaceAll(" ");
    }

    // 서로 다른 괄호의 글자가 이어져 한 단어가 되지 않게 나눈다
    private static String insideBrackets(String text) {
        return BRACKETS.matcher(text)
                .results()
                .map(match -> match.group(1) != null ? match.group(1) : match.group(2))
                .collect(Collectors.joining(BRACKET_SEPARATOR));
    }

    // "후드 집업"의 "후드"처럼 더 긴 단어의 일부인 단어는 다른 상품이 아니므로 세지 않는다
    private static boolean isMixedSet(String text, Collection<FoundWord> found) {
        return (text.contains(SET) || text.contains(SETUP))
                && found.stream()
                                .filter(word -> found.stream().noneMatch(word::isPartOf))
                                .map(word -> word.word().category())
                                .distinct()
                                .count()
                        > 1;
    }

    private static ProductCategory overriddenCategory(Word word, String text) {
        return CategoryWords.OVERRIDES.stream()
                .filter(override -> override.words().contains(word.text()))
                .filter(override -> override.nameParts().stream().anyMatch(text::contains))
                .findFirst()
                .map(CategoryWords.WordOverride::category)
                .orElse(word.category());
    }

    private static Optional<Word> findLast(List<Word> words, String text) {
        return Optional.ofNullable(findAll(words, text).lastEntry())
                .map(entry -> entry.getValue().word());
    }

    /** 단어가 끝나는 자리마다 그 단어. 같은 자리에서 끝나면 먼저 시작하는, 곧 더 긴 단어다. */
    private static TreeMap<Integer, FoundWord> findAll(List<Word> words, String text) {
        TreeMap<Integer, FoundWord> foundByEnd = new TreeMap<>();
        for (Word word : words) {
            word.pattern()
                    .matcher(text)
                    .results()
                    .map(match -> new FoundWord(word, match.start(), match.end()))
                    .forEach(
                            found ->
                                    foundByEnd.merge(
                                            found.end(),
                                            found,
                                            (before, after) ->
                                                    after.start() < before.start()
                                                            ? after
                                                            : before));
        }
        return foundByEnd;
    }

    private static Stream<Word> wordsOf(
            Map<ProductCategory, List<String>> words, Function<String, String> toPattern) {
        return words.entrySet().stream()
                .flatMap(
                        entry ->
                                entry.getValue().stream()
                                        .map(
                                                word ->
                                                        new Word(
                                                                word,
                                                                entry.getKey(),
                                                                Pattern.compile(
                                                                        toPattern.apply(word)))));
    }

    private static Word bagSuffix() {
        String notAfterOtherMeaning =
                CategoryWords.NOT_BAG_PREFIXES.stream()
                        .collect(Collectors.joining("|", "(?<!", ")"));
        return new Word(
                CategoryWords.BAG_SUFFIX,
                ProductCategory.BAG,
                Pattern.compile(notAfterOtherMeaning + wordPattern(CategoryWords.BAG_SUFFIX)));
    }

    /** 한글은 띄어쓰기를 모두 무시하고, 영문은 목록에 띄어 적은 자리의 띄어쓰기만 무시한다. */
    private static String wordPattern(String word) {
        if (HANGUL.matcher(word).find()) {
            return String.join(SPACES, word.split("")) + NOT_BEFORE_HANGUL;
        }
        return NOT_AFTER_ALPHANUMERIC + spacedPattern(word) + NOT_BEFORE_ALPHANUMERIC;
    }

    private static String spacedPattern(String word) {
        return Arrays.stream(word.split(" "))
                .map(Pattern::quote)
                .collect(Collectors.joining(SPACES));
    }

    private record Word(String text, ProductCategory category, Pattern pattern) {}

    /** 이름의 start부터 end 앞까지에서 찾은 단어. */
    private record FoundWord(Word word, int start, int end) {

        boolean isPartOf(FoundWord other) {
            return other.start <= start
                    && end <= other.end
                    && other.end - other.start > end - start;
        }
    }
}
