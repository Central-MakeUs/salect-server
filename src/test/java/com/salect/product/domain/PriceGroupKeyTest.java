package com.salect.product.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 어떤 상품끼리 가격 기록을 함께 쓰는지 확인한다. */
class PriceGroupKeyTest {

    private static final String RULE_HASH =
            "6756aef05d9164f6325b1b71b2d4d60ab44f765bc8062871ab8cc11580188a8a";

    @Test
    @DisplayName("브랜드가 같고 색만 다르면 같다. 영문 대소문자와 전각·반각은 구분하지 않는다")
    void of_colorDiffers_isSame() {
        assertThat(PriceGroupKey.of("Brand", "Hoodie Navy"))
                .isEqualTo(PriceGroupKey.of("ＢＲＡＮＤ", "HOODIE 블랙"));
    }

    @Test
    @DisplayName("브랜드가 다르면 다르고, 브랜드와 이름의 경계가 달라도 다르다")
    void of_brandDiffers_isDifferent() {
        assertThat(PriceGroupKey.of("브랜드", "후드 블랙"))
                .isNotEqualTo(PriceGroupKey.of("다른 브랜드", "후드 블랙"));
        assertThat(PriceGroupKey.of("브랜드", "후드집업")).isNotEqualTo(PriceGroupKey.of("브랜드후드", "집업"));
    }

    @Test
    @DisplayName("차콜은 괄호 안에 있거나 앞말에 붙거나 잘못 읽혀도 같다")
    void of_charcoalSpellings_areSame() {
        assertThat(
                        Stream.of(
                                "니트 팬츠[차콜]",
                                "니트 팬츠_차콜",
                                "니트 팬츠차콜",
                                "니트 팬츠차골",
                                "니트 팬츠[차골]",
                                "니트 팬츠 챠골",
                                "니트 팬츠Charcoal",
                                "니트 팬츠 (chacoal)"))
                .allSatisfy(
                        name ->
                                assertThat(PriceGroupKey.of("브랜드", MisreadWords.correct(name)))
                                        .isEqualTo("브랜드\n니트팬츠"));
    }

    @Test
    @DisplayName("브랜드를 모르면 null이다")
    void of_withoutBrand_isNull() {
        assertThat(PriceGroupKey.of(null, "후드 블랙")).isNull();
    }

    @Test
    @DisplayName("잘린 이름은 어느 상품인지 몰라 null이다")
    void of_truncatedName_isNull() {
        assertThat(PriceGroupKey.of("브랜드", "후드 집...")).isNull();
        assertThat(PriceGroupKey.of("브랜드", "후드 집…")).isNull();
    }

    @Test
    @DisplayName("글자를 풀어 쓴 키가 500자를 넘으면 null이고, 가장 긴 보통 이름은 키가 있다")
    void of_tooLong_isNull() {
        // 한 글자가 18자로 풀린다
        assertThat(PriceGroupKey.of("브랜드", "ﷺ".repeat(200))).isNull();
        assertThat(PriceGroupKey.of("가".repeat(100), "나".repeat(200))).hasSizeLessThan(500);
    }

    @Test
    @DisplayName("키를 만드는 정규식, 단어 목록, 상수가 바뀌면 이미 있는 상품도 다시 계산해야 한다")
    void rule_changed_needsNewMigration() throws Exception {
        MessageDigest hash = MessageDigest.getInstance("SHA-256");
        // 새로 생긴 상수도 빠지지 않도록 클래스에 있는 상수를 모두 읽는다
        for (Class<?> rule :
                new Class<?>[] {
                    ColorRule.class, ColorWords.class, PriceGroupKey.class, TruncatedName.class
                }) {
            for (Field constant : constantsOf(rule)) {
                constant.setAccessible(true);
                hash.update(
                        (constant.getName() + "=" + describe(constant.get(null)) + "\n")
                                .getBytes(StandardCharsets.UTF_8));
            }
        }

        assertThat(HexFormat.of().formatHex(hash.digest()))
                .as("가격 묶음 키의 규칙이 바뀌었다. 다음 번호의 마이그레이션을 추가하고 고정값을 바꾸라")
                .isEqualTo(RULE_HASH);
    }

    // Pattern의 문자열에는 대소문자 무시 같은 옵션이 빠져 있다
    private static String describe(Object value) {
        return value instanceof Pattern pattern ? pattern + " " + pattern.flags() : "" + value;
    }

    private static Field[] constantsOf(Class<?> rule) {
        return Stream.of(rule.getDeclaredFields())
                .filter(field -> Modifier.isStatic(field.getModifiers()))
                .filter(field -> !field.isSynthetic())
                .sorted(Comparator.comparing(Field::getName))
                .toArray(Field[]::new);
    }
}
