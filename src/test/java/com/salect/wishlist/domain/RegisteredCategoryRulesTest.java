package com.salect.wishlist.domain;

import static com.salect.wishlist.domain.ProductCategory.ACCESSORY;
import static com.salect.wishlist.domain.ProductCategory.BAG;
import static com.salect.wishlist.domain.ProductCategory.ETC;
import static com.salect.wishlist.domain.ProductCategory.OUTER;
import static com.salect.wishlist.domain.ProductCategory.SHOES;
import static com.salect.wishlist.domain.ProductCategory.TOP;
import static com.salect.wishlist.domain.RegisteredCategoryRule.ofBrand;
import static com.salect.wishlist.domain.RegisteredCategoryRule.ofModel;
import static com.salect.wishlist.domain.RegisteredCategoryRule.ofWord;
import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

import java.time.Duration;
import java.util.List;
import java.util.stream.IntStream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/** 운영진이 등록한 모델명·브랜드·묶음 규칙을 이름 속 단어와 함께 쓰는 순서를 확인한다. 브랜드와 모델명은 지어낸 값이다. */
class RegisteredCategoryRulesTest {

    private static final String BRAND = "구름상점";

    // ── 모델 ──

    @ParameterizedTest
    @CsvSource({
        "구름상점, 별빛 라인, SHOES",
        "구름상점, 노을 라인, ETC",
        "바람상점, 별빛 라인, ETC",
        "구름 상점, 별빛 라인, ETC",
        ", 별빛 라인, ETC"
    })
    @DisplayName("브랜드와 모델명이 모두 맞을 때만 모델의 분류를 쓰고, 브랜드를 모르면 쓰지 않는다")
    void find_model_needsBrand(String brand, String name, ProductCategory expected) {
        assertThat(find(brand, name, ofModel(BRAND, "별빛", SHOES, false))).isEqualTo(expected);
    }

    @Test
    @DisplayName("브랜드는 영문 대소문자를 무시하고 비교한다")
    void find_brandCase_isIgnored() {
        assertThat(find("CLOUD Shop", "별빛 라인", ofModel("Cloud SHOP", "별빛", SHOES, false)))
                .isEqualTo(SHOES);
        assertThat(find("CLOUD Shop", "새 라인", ofBrand("Cloud SHOP", BAG, false))).isEqualTo(BAG);
    }

    @ParameterizedTest
    @CsvSource({
        "별빛 산책, 구름 별빛산책 라인, SHOES",
        "별빛산책, 구름 별빛 산책 라인, SHOES",
        "별빛 산책 7, 별빛산책7, SHOES",
        "Star Walk, STARWALK 라인, SHOES",
        "StarWalk, starwalk 라인, SHOES",
        "별빛, 라인 (별빛), SHOES",
        "777, Cloud 777, SHOES",
        "777, Cloud 777GR, SHOES",
        "777, Cloud 7777, ETC",
        "777, Cloud U777, ETC",
        "777, 구름777, SHOES",
        "777, Cloud 7 77, ETC",
        "ZZ-7, Cloud ZZ-7, SHOES",
        "ZZ-7, Cloud ZZ-70, ETC",
        "ZZ-7, Cloud AZZ-7, ETC",
        "ZZ-7, Cloud 1ZZ-7, ETC",
        "777R, Cloud 777R2, SHOES",
        "777R, Cloud 777RS, ETC",
        "Walk, Cloud Walker, ETC",
        "Walk, Sky Walk, SHOES",
        "별빛, 새별빛에디션, SHOES"
    })
    @DisplayName("모델명은 대소문자와 띄어쓰기를 무시하고, 숫자나 영문이 이어지는 다른 모델명에서는 찾지 않는다")
    void find_modelBoundary_isChecked(String model, String name, ProductCategory expected) {
        assertThat(find(BRAND, name, ofModel(BRAND, model, SHOES, false))).isEqualTo(expected);
    }

    @ParameterizedTest
    @CsvSource({"별.빛, 별가빛 라인", "(별|달), 달 라인", "별+, 별별 라인", "\\E별.*, 별빛 라인", "[별], 별 라인"})
    @DisplayName("등록한 글자를 정규식으로 해석하지 않는다")
    void find_modelWithRegexCharacters_isLiteral(String model, String name) {
        RegisteredCategoryRule rule = ofModel(BRAND, model, SHOES, false);

        assertThat(find(BRAND, name, rule)).isEqualTo(ETC);
        assertThat(find(BRAND, "새 " + model + " 라인", rule)).isEqualTo(SHOES);
    }

    @Test
    @DisplayName("모델은 1순위 단어보다 뒤, 2순위 단어와 괄호 안 단어보다 먼저 본다")
    void find_model_isBetweenPrimaryAndSecondaryWords() {
        RegisteredCategoryRule rule = ofModel(BRAND, "별빛", SHOES, false);

        assertThat(find(BRAND, "별빛 양말", rule)).isEqualTo(ACCESSORY);
        assertThat(find(BRAND, "데님 별빛", rule)).isEqualTo(SHOES);
        assertThat(find(BRAND, "별빛 (후드)", rule)).isEqualTo(SHOES);
    }

    @Test
    @DisplayName("단어보다 먼저 보는 모델은 1순위 단어, 세트, 지우는 말이 있어도 쓴다")
    void find_modelBeforeWords_isFirst() {
        RegisteredCategoryRule rule = ofModel(BRAND, "니트릴", SHOES, true);

        assertThat(find(BRAND, "니트릴 양말", rule)).isEqualTo(SHOES);
        assertThat(find(BRAND, "니트릴 셔츠 바지 세트", rule)).isEqualTo(SHOES);
        assertThat(find("바람상점", "니트릴 양말", rule)).isEqualTo(ACCESSORY);
    }

    @Test
    @DisplayName("이름이 잘렸거나 셋업이어도 모델은 쓰지만, 세트의 단어들이 서로 다른 분류면 ETC다")
    void find_model_truncatedOrSet() {
        RegisteredCategoryRule rule = ofModel(BRAND, "별빛", SHOES, false);

        assertThat(find(BRAND, "별빛 라...", rule)).isEqualTo(SHOES);
        assertThat(find(BRAND, "별빛 셋업", rule)).isEqualTo(SHOES);
        assertThat(find(BRAND, "별빛 셔츠 바지 세트", rule)).isEqualTo(ETC);
    }

    @Test
    @DisplayName("모델이 여럿 맞으면 먼저 등록한 것을 쓴다")
    void find_severalModels_usesFirst() {
        assertThat(
                        find(
                                BRAND,
                                "별빛 노을",
                                ofModel(BRAND, "노을", BAG, false),
                                ofModel(BRAND, "별빛", SHOES, false)))
                .isEqualTo(BAG);
    }

    // ── 브랜드 ──

    @Test
    @DisplayName("브랜드 규칙은 1순위 단어와 모델보다 뒤, 2순위 단어와 괄호 안 단어보다 먼저 본다")
    void find_brand_isAfterModel() {
        RegisteredCategoryRule[] rules = {
            ofBrand(BRAND, BAG, false), ofModel(BRAND, "별빛", SHOES, false)
        };

        assertThat(find(BRAND, "새 라인", rules)).isEqualTo(BAG);
        assertThat(find(BRAND, "새 양말", rules)).isEqualTo(ACCESSORY);
        assertThat(find(BRAND, "새 별빛", rules)).isEqualTo(SHOES);
        assertThat(find(BRAND, "데님 라인 (후드)", rules)).isEqualTo(BAG);
        assertThat(find("바람상점", "새 라인", rules)).isEqualTo(ETC);
        assertThat(find(null, "새 라인", rules)).isEqualTo(ETC);
    }

    @ParameterizedTest
    @CsvSource({
        "새 라..., true, BAG",
        "새 라..., false, ETC",
        "새 라인 세트, true, ETC",
        "새 라인 셋업, true, ETC",
        "데님 라인 세트, true, PANTS"
    })
    @DisplayName("이름이 잘렸으면 잘려도 쓰는 브랜드만 쓰고, 세트나 셋업이면 브랜드 규칙을 건너뛴다")
    void find_brand_truncatedOrSet(
            String name, boolean isUsableWhenTruncated, ProductCategory expected) {
        assertThat(find(BRAND, name, ofBrand(BRAND, BAG, isUsableWhenTruncated)))
                .isEqualTo(expected);
    }

    // ── 묶음 규칙 ──

    @ParameterizedTest
    @CsvSource({
        "구름상점, 별털 후디, OUTER",
        "구름상점, 새 후디 (별털), OUTER",
        "구름상점, 별털 하프 집업, TOP",
        "구름상점, 별털 라인, ETC",
        "구름상점, 새 후디, TOP",
        "바람상점, 별털 후디, TOP",
        ", 별털 후디, TOP"
    })
    @DisplayName("브랜드가 맞고 이름에 정한 말이 있으면 마지막 단어의 분류를 바꾼다")
    void find_word_changesCategory(String brand, String name, ProductCategory expected) {
        assertThat(find(brand, name, ofWord(BRAND, "별털", "후디", OUTER))).isEqualTo(expected);
    }

    @ParameterizedTest
    @CsvSource({"구름상점", "바람상점", "''"})
    @DisplayName("브랜드 없이 등록한 묶음 규칙은 모든 브랜드에 쓴다")
    void find_wordWithoutBrand_appliesToAll(String brand) {
        String brandOrNull = brand.isEmpty() ? null : brand;

        assertThat(find(brandOrNull, "StarFur Half Zip", ofWord(null, "STARFUR", "HalfZip", OUTER)))
                .isEqualTo(OUTER);
        assertThat(find(brandOrNull, "별털 하프집업", ofWord(null, "별털", "하프 집업", OUTER)))
                .isEqualTo(OUTER);
    }

    @Test
    @DisplayName("묶음 규칙의 글자도 정규식으로 해석하지 않는다")
    void find_wordWithRegexCharacters_isLiteral() {
        assertThat(find(BRAND, "별털 후디", ofWord(null, ".*", "후디", OUTER))).isEqualTo(TOP);
    }

    @Test
    @DisplayName("등록한 묶음 규칙은 정해 둔 묶음 규칙보다 먼저 쓴다")
    void find_word_isBeforeBuiltIn() {
        assertThat(find(BRAND, "플리스 풀오버", ofWord(BRAND, "플리스", "풀오버", TOP))).isEqualTo(TOP);
    }

    @ParameterizedTest
    @ValueSource(strings = {"별 ", "별", "1", " "})
    @DisplayName("한 브랜드의 모델 1,000개로 긴 이름 200개를 찾아도 느려지지 않는다")
    void find_manyRules_isFast(String repeated) {
        String name = ("가" + repeated.repeat(200)).substring(0, 200);
        RegisteredCategoryRules rules =
                new RegisteredCategoryRules(
                        IntStream.range(0, 1_000)
                                .mapToObj(i -> ofModel(BRAND, "별별 " + i, SHOES, false))
                                .toList());

        assertTimeoutPreemptively(
                Duration.ofSeconds(5),
                () -> IntStream.range(0, 200).forEach(i -> CategoryRule.find(BRAND, name, rules)));
    }

    private static ProductCategory find(
            String brand, String name, RegisteredCategoryRule... rules) {
        return CategoryRule.find(brand, name, new RegisteredCategoryRules(List.of(rules)));
    }
}
