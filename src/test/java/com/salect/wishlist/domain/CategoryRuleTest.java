package com.salect.wishlist.domain;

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

/** 등록한 규칙이 없을 때, 상품명 속 단어로 분류를 찾는 규칙을 확인한다. */
class CategoryRuleTest {

    @ParameterizedTest
    @CsvSource({
        "구름 니트, TOP",
        "구름 코트, OUTER",
        "구름 슬랙스, PANTS",
        "구름 스커트, DRESS_SKIRT",
        "구름 스니커즈, SHOES",
        "구름 백팩, BAG",
        "구름 양말, ACCESSORY",
        "구름 우산, ETC",
        "Cloud KNIT, TOP",
        "Cloud Jacket, OUTER",
        "Ｃｌｏｕｄ Ｋｎｉｔ, TOP",
        "구름 라인, ETC"
    })
    @DisplayName("분류마다 그 분류의 단어로 찾고, 아는 단어가 없으면 ETC다")
    void find_oneWord_isItsCategory(String name, ProductCategory category) {
        assertThat(find(name)).isEqualTo(category);
    }

    @ParameterizedTest
    @CsvSource({
        "니트 머플러, ACCESSORY",
        "머플러 니트, TOP",
        "후드 집업, OUTER",
        "후드집업, OUTER",
        "구름 후드, TOP",
        "셔츠 자켓, TOP",
        "Hoodie Zip Up, OUTER"
    })
    @DisplayName("단어가 여러 개면 가장 뒤의 단어를, 같은 자리에서 끝나면 긴 단어를 쓴다")
    void find_severalWords_usesLastAndLongest(String name, ProductCategory category) {
        assertThat(find(name)).isEqualTo(category);
    }

    @ParameterizedTest
    @CsvSource({
        "스웨트팬츠, PANTS",
        "코트화, SHOES",
        "벨티드 라인, ETC",
        "니트웨어 라인, ETC",
        "구름 링, ACCESSORY",
        "스프링 라인, ETC",
        "구름 스프링, ETC"
    })
    @DisplayName("한글 단어는 뒤에 한글이 붙으면 찾지 않고, 따로 쓴 말만 찾는 단어는 앞에 붙어도 찾지 않는다")
    void find_koreanBoundary_isChecked(String name, ProductCategory category) {
        assertThat(find(name)).isEqualTo(category);
    }

    @ParameterizedTest
    @CsvSource({
        "Tote Bag, BAG",
        "Cloud Totebag, BAG",
        "Cloud T-Shirt, TOP",
        "Laptop Stand, ETC",
        "Cloud TOP2, ETC",
        "2TOP Cloud, ETC",
        "Cloud To P, ETC",
        "Cloud SK, DRESS_SKIRT",
        "SK1234 라인, ETC",
        "니트top, TOP"
    })
    @DisplayName("영문 단어는 안의 띄어쓰기가 없어도 되고, 앞뒤에 영문이나 숫자가 붙으면 찾지 않는다")
    void find_englishBoundary_isChecked(String name, ProductCategory category) {
        assertThat(find(name)).isEqualTo(category);
    }

    @ParameterizedTest
    @CsvSource({
        "구름백, BAG",
        "구름 백, BAG",
        "슬링 백, BAG",
        "슬링백, ETC",
        "흑백 라인, ETC",
        "구름 플래시백, ETC",
        "백색 라인, ETC"
    })
    @DisplayName("백은 앞에 한글이 붙어도 가방이지만, 다른 뜻의 말에 붙여 쓴 백은 아니다")
    void find_bagSuffix_excludesOtherMeanings(String name, ProductCategory category) {
        assertThat(find(name)).isEqualTo(category);
    }

    @ParameterizedTest
    @CsvSource({
        "구름 팬츠 벨트 포함, PANTS",
        "구름 팬츠 벨트포함, PANTS",
        "구름 팬츠 벨트 증정품, PANTS",
        "구름 셔츠 (파우치 증정), TOP",
        "구름 라인 (파우치 증정), ETC",
        "베스트셀러 라인, ETC",
        "베스트 셀러 라인, ETC",
        "롱 코트 니트 카라, TOP"
    })
    @DisplayName("분류로 읽지 않는 말은 지우되, 띄어 쓴 다른 단어에 걸쳐 지우지 않는다")
    void find_ignoredWords_areRemoved(String name, ProductCategory category) {
        assertThat(find(name)).isEqualTo(category);
    }

    @ParameterizedTest
    @CsvSource({
        "플리스 하프 집업 풀오버, OUTER",
        "코튼 하프 집업 풀오버, TOP",
        "Fleece Pullover, OUTER",
        "폴라 후디드 풀오버, OUTER",
        "플리스 티셔츠, TOP",
        "구름 타이즈, ACCESSORY",
        "발열 타이즈, ETC",
        "구름 타이즈 (발열), ETC",
        "발열 양말, ACCESSORY"
    })
    @DisplayName("이름에 함께 있는 말에 따라 마지막 단어의 분류를 바꾼다")
    void find_wordsTogether_changeCategory(String name, ProductCategory category) {
        assertThat(find(name)).isEqualTo(category);
    }

    @ParameterizedTest
    @CsvSource({
        "니트 가디건 + 스커트 세트, ETC",
        "구름 셋업 자켓 팬츠, ETC",
        "셔츠 블라우스 세트, TOP",
        "셔츠자켓 세트, TOP",
        "후드집업 세트, OUTER",
        "후드 집업 세트, OUTER",
        "후드 집업 셋업, OUTER",
        "Fleece Half Zip Up 세트, OUTER",
        "니트 가디건 세트, ETC",
        "후드 집업 + 후드 세트, ETC",
        "니트 가디건 + 스커트, DRESS_SKIRT"
    })
    @DisplayName("세트나 셋업인데 단어의 분류가 서로 다르면 ETC고, 더 긴 단어 안에 든 단어는 세지 않는다")
    void find_set_withDifferentCategories_isEtc(String name, ProductCategory category) {
        assertThat(find(name)).isEqualTo(category);
    }

    @ParameterizedTest
    @CsvSource({
        "데님 셔츠, TOP",
        "데님 라인, PANTS",
        "구름 라인 (후드), TOP",
        "구름 라인 [데님], PANTS",
        "데님 라인 (후드), PANTS",
        "구름 셔츠 (모자 포함), TOP",
        "구름 셔츠 (모자 포..., TOP",
        "구름 라인 [니] 트 [트], ETC"
    })
    @DisplayName("1순위 단어가 없을 때만 2순위 단어, 괄호 안 단어 순서로 찾는다")
    void find_withoutPrimaryWord_usesSecondaryThenBrackets(String name, ProductCategory category) {
        assertThat(find(name)).isEqualTo(category);
    }

    @ParameterizedTest
    @ValueSource(strings = {"데님 라인...", "데님 라인…", "(후드) 라인...", "데님 셋업", "(후드) 셋업"})
    @DisplayName("이름이 잘렸거나 셋업이면 2순위 단어와 괄호 안 단어를 쓰지 않는다")
    void find_truncatedOrSetup_skipsWeakWords(String name) {
        assertThat(find(name)).isEqualTo(ProductCategory.ETC);
    }

    @Test
    @DisplayName("잘린 이름도 1순위 단어는 쓴다")
    void find_truncatedWithPrimaryWord_isItsCategory() {
        assertThat(find("구름 니트 라...")).isEqualTo(ProductCategory.TOP);
    }

    @ParameterizedTest
    @ValueSource(strings = {"후 드 ", "(", "[(", "후드 ", "to te ", "벨트 ", "                    ", "가"})
    @DisplayName("200자 이름 200개를 담아도 느려지지 않는다")
    void find_longNames_isFast(String repeated) {
        String name = repeated.repeat(200).substring(0, 200);

        assertTimeoutPreemptively(
                Duration.ofSeconds(2), () -> IntStream.range(0, 200).forEach(i -> find(name)));
    }

    private static ProductCategory find(String name) {
        return CategoryRule.find("브랜드", name, new RegisteredCategoryRules(List.of()));
    }
}
