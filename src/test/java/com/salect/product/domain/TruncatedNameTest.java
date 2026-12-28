package com.salect.product.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

import java.time.Duration;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/** 잘린 상품명을 알아보고 끝 표기를 "..."으로 맞추는지 확인한다. */
class TruncatedNameTest {

    @ParameterizedTest
    @CsvSource({
        "레더 자켓.., 레더 자켓",
        "레더 자켓..., 레더 자켓",
        "레더 자켓......, 레더 자켓",
        "레더 자켓…, 레더 자켓",
        "레더 자켓⋯, 레더 자켓",
        "레더 자켓….⋯, 레더 자켓",
        "레더 자켓…., 레더 자켓",
        "레더 자켓 ..., 레더 자켓",
        "레더 자켓 (..., 레더 자켓 (",
        "에어 1.5..., 에어 1.5",
        "7..., 7"
    })
    @DisplayName("끝이 점 두 개 이상이거나 말줄임표면 잘린 이름이고, 끝을 점 세 개로 맞춘다")
    void normalize_truncated_endsWithThreeDots(String name, String prefix) {
        assertThat(TruncatedName.isTruncated(name)).isTrue();
        assertThat(TruncatedName.prefixOf(name)).isEqualTo(prefix);
        assertThat(TruncatedName.normalize(name)).isEqualTo(prefix + "...");
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "레더 자켓",
                "레더 자켓.",
                "레더...자켓",
                "레더… 자켓",
                "...",
                "…",
                "★ ...",
                "",
                "에어 v.2.0."
            })
    @DisplayName("끝이 잘리지 않았거나 앞에 글자나 숫자가 없으면 잘린 이름이 아니고 그대로 둔다")
    void normalize_notTruncated_isKept(String name) {
        assertThat(TruncatedName.isTruncated(name)).isFalse();
        assertThat(TruncatedName.normalize(name)).isEqualTo(name);
    }

    @Test
    @DisplayName("null은 잘린 이름이 아니고 그대로 돌려준다")
    void normalize_null_isKept() {
        assertThat(TruncatedName.isTruncated(null)).isFalse();
        assertThat(TruncatedName.normalize(null)).isNull();
    }

    @Test
    @DisplayName("말줄임표를 점 세 개로 바꿔 200자를 넘으면 앞부분을 줄여 200자에 맞춘다")
    void normalize_longerThanLimit_shortensPrefix() {
        assertThat(TruncatedName.normalize("가".repeat(199) + "…"))
                .isEqualTo("가".repeat(197) + "...");
        // 이모지는 두 자리라 가운데에서 자르면 저장할 수 없는 글자가 된다
        assertThat(TruncatedName.normalize("가".repeat(196) + "😀나…"))
                .isEqualTo("가".repeat(196) + "...");
    }

    @Test
    @DisplayName("원래 200자를 넘는 이름은 길이 검사에서 걸리도록 그대로 둔다")
    void normalize_tooLongFromStart_isKept() {
        String name = "가".repeat(200) + "...";

        assertThat(TruncatedName.normalize(name)).isEqualTo(name);
    }

    @ParameterizedTest
    @ValueSource(strings = {".", "…", ". ", "가.", "★."})
    @DisplayName("같은 말이 길게 이어진 이름도 금방 끝난다")
    void normalize_hostileName_finishesQuickly(String part) {
        String name = part.repeat(100_000);

        assertTimeoutPreemptively(
                Duration.ofMillis(500),
                () -> {
                    TruncatedName.isTruncated(name);
                    TruncatedName.normalize(name);
                });
    }
}
