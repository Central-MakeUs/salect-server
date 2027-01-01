package com.salect.product.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

import java.time.Duration;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class MisreadWordsTest {

    @ParameterizedTest
    @CsvSource({
        "울 니트 차골, 울 니트 차콜",
        "울 니트 챠골, 울 니트 챠콜",
        "챠골 니트, 챠콜 니트",
        "니트 (챠골/블랙) 기모, 니트 (챠콜/블랙) 기모",
        "니트_차골, 니트_차콜",
        "챠골 니트 차골, 챠콜 니트 차콜",
        "챠골 니트..., 챠콜 니트...",
        "니트 챠골..., 니트 챠콜..."
    })
    @DisplayName("오답노트에 있는 단어를 정답 단어로 고치고 나머지는 그대로 둔다")
    void correct_misreadWord_isReplaced(String name, String corrected) {
        assertThat(MisreadWords.correct(name)).isEqualTo(corrected);
    }

    @ParameterizedTest
    @CsvSource({
        "뉴챠골 니트, 뉴챠콜 니트",
        "롱슬리브차골, 롱슬리브차콜",
        "니트 팬츠[기모차골], 니트 팬츠[기모차콜]",
        "니트 2차골, 니트 2차콜",
        "롱슬리브차골..., 롱슬리브차콜..."
    })
    @DisplayName("오답이 앞말에 붙어 단어 끝에 있어도 고친다")
    void correct_misreadWordAttachedToPrevious_isReplaced(String name, String corrected) {
        assertThat(MisreadWords.correct(name)).isEqualTo(corrected);
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "울 니트 챠콜", "챠골드 니트", "차골드 니트", "롱슬리브차골드", "챠골2 니트", "차골차 니트", "니트 챠...", "니트", "..."
            })
    @DisplayName("오답 뒤에 글자나 숫자가 이어지면 고치지 않는다")
    void correct_otherWord_isKept(String name) {
        assertThat(MisreadWords.correct(name)).isEqualTo(name);
    }

    @Test
    @DisplayName("null은 그대로 돌려준다")
    void correct_null_isKept() {
        assertThat(MisreadWords.correct(null)).isNull();
    }

    @Test
    @DisplayName("오답은 이미 아는 색이 아닌 소문자 한 단어고, 정답은 오답보다 길지 않은 색이다")
    void answers_areValidPairs() {
        MisreadWords.ANSWERS.forEach(
                (misread, answer) -> {
                    assertThat(misread).matches("[\\p{L}\\p{N}]+").isEqualTo(misread.toLowerCase());
                    assertThat(ColorRule.split("니트 " + misread).colorName()).as(misread).isNull();
                    assertThat(ColorRule.split("니트 " + answer).colorName())
                            .as(answer)
                            .isEqualTo(answer);
                    // 200자인 이름이 고친 뒤 길이 검사에 걸리지 않게 한다
                    assertThat(answer).hasSizeLessThanOrEqualTo(misread.length());
                });
    }

    @ParameterizedTest
    @ValueSource(strings = {"챠", "챠골", "챠골 ", "차골", "니트차골 ", ".", " "})
    @DisplayName("같은 말이 길게 이어진 이름도 금방 끝난다")
    void correct_hostileName_finishesQuickly(String part) {
        String name = part.repeat(100_000);

        assertTimeoutPreemptively(Duration.ofMillis(500), () -> MisreadWords.correct(name));
    }
}
