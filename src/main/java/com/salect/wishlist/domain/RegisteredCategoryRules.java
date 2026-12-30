package com.salect.wishlist.domain;

import java.util.List;
import java.util.Optional;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/** 운영진이 등록한 분류 규칙들. 여러 규칙에 맞으면 먼저 등록한 것을 쓴다. text는 {@link CategoryText#normalize}로 맞춘 상품명이다. */
public final class RegisteredCategoryRules {

    private static final Pattern HANGUL = Pattern.compile("[가-힣]");
    private static final Pattern STARTS_WITH_ALPHANUMERIC = Pattern.compile("^[a-z0-9]");
    private static final Pattern ENDS_WITH_DIGIT = Pattern.compile("[0-9]$");
    private static final Pattern ENDS_WITH_LETTER = Pattern.compile("[a-z]$");

    private final List<ModelRule> models;
    private final List<BrandRule> brands;
    private final List<WordRule> words;

    public RegisteredCategoryRules(List<RegisteredCategoryRule> rules) {
        this.models = ofType(rules, CategoryRuleType.MODEL).map(ModelRule::from).toList();
        this.brands = ofType(rules, CategoryRuleType.BRAND).map(BrandRule::from).toList();
        this.words = ofType(rules, CategoryRuleType.WORD).map(WordRule::from).toList();
    }

    Optional<ProductCategory> findModelBeforeWords(String brand, String text) {
        return findModel(brand, text, true);
    }

    Optional<ProductCategory> findModel(String brand, String text) {
        return findModel(brand, text, false);
    }

    Optional<ProductCategory> findBrand(String brand, boolean isTruncated) {
        String brandKey = CategoryText.brandKey(brand);
        return brands.stream()
                .filter(rule -> rule.brandKey().equals(brandKey))
                .filter(rule -> rule.isUsableWhenTruncated() || !isTruncated)
                .findFirst()
                .map(BrandRule::category);
    }

    /** 이름의 마지막 단어가 lastWord일 때 바꿀 분류. */
    Optional<ProductCategory> findWord(String brand, String text, String lastWord) {
        String brandKey = CategoryText.brandKey(brand);
        String lastWordKey = CategoryText.withoutSpaces(lastWord);
        return words.stream()
                .filter(rule -> rule.brandKey() == null || rule.brandKey().equals(brandKey))
                .filter(rule -> rule.lastWordKey().equals(lastWordKey))
                .filter(rule -> text.contains(rule.namePart()))
                .findFirst()
                .map(WordRule::category);
    }

    private Optional<ProductCategory> findModel(String brand, String text, boolean isBeforeWords) {
        String brandKey = CategoryText.brandKey(brand);
        return models.stream()
                .filter(rule -> rule.isBeforeWords() == isBeforeWords)
                .filter(rule -> rule.brandKey().equals(brandKey))
                .filter(rule -> rule.pattern().matcher(text).find())
                .findFirst()
                .map(ModelRule::category);
    }

    private static Stream<RegisteredCategoryRule> ofType(
            List<RegisteredCategoryRule> rules, CategoryRuleType type) {
        return rules.stream().filter(rule -> rule.getType() == type);
    }

    private record ModelRule(
            String brandKey, Pattern pattern, ProductCategory category, boolean isBeforeWords) {

        static ModelRule from(RegisteredCategoryRule rule) {
            return new ModelRule(
                    CategoryText.brandKey(rule.getBrand()),
                    patternOf(CategoryText.normalize(rule.getNamePart())),
                    rule.getCategory(),
                    rule.isBeforeWords());
        }

        // "777"을 "7777"이나 "U777"에서 찾지 않는다. "777GR"처럼 숫자 뒤에 붙는 영문은 같은 모델의 세부 이름이라 찾는다
        private static Pattern patternOf(String model) {
            String before =
                    STARTS_WITH_ALPHANUMERIC.matcher(model).find()
                            ? CategoryRule.NOT_AFTER_ALPHANUMERIC
                            : "";
            String after = "";
            if (ENDS_WITH_DIGIT.matcher(model).find()) {
                after = "(?![0-9])";
            } else if (ENDS_WITH_LETTER.matcher(model).find()) {
                after = "(?![a-z])";
            }
            return Pattern.compile(before + spacedPattern(model) + after);
        }

        // 한글 앞뒤와 등록할 때 띄어 적은 자리의 띄어쓰기를 무시한다. "7 77"은 "777"이 아니다
        private static String spacedPattern(String model) {
            StringBuilder pattern = new StringBuilder();
            String previous = null;
            boolean isSpaced = false;
            for (int codePoint : model.codePoints().toArray()) {
                if (Character.isWhitespace(codePoint)) {
                    isSpaced = true;
                    continue;
                }
                String character = Character.toString(codePoint);
                if (previous != null && (isSpaced || isHangul(previous) || isHangul(character))) {
                    pattern.append(CategoryRule.SPACES);
                }
                pattern.append(Pattern.quote(character));
                previous = character;
                isSpaced = false;
            }
            return pattern.toString();
        }

        private static boolean isHangul(String character) {
            return HANGUL.matcher(character).matches();
        }
    }

    private record BrandRule(
            String brandKey, ProductCategory category, boolean isUsableWhenTruncated) {

        static BrandRule from(RegisteredCategoryRule rule) {
            return new BrandRule(
                    CategoryText.brandKey(rule.getBrand()),
                    rule.getCategory(),
                    rule.isUsableWhenTruncated());
        }
    }

    private record WordRule(
            String brandKey, String namePart, String lastWordKey, ProductCategory category) {

        static WordRule from(RegisteredCategoryRule rule) {
            return new WordRule(
                    CategoryText.brandKey(rule.getBrand()),
                    CategoryText.normalize(rule.getNamePart()),
                    CategoryText.withoutSpaces(rule.getLastWord()),
                    rule.getCategory());
        }
    }
}
