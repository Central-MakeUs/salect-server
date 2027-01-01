package com.salect.product.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

import java.text.Normalizer;
import java.time.Duration;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

/** 표의 "/"는 줄이 바뀐 자리다. */
class LineBreaksTest {

    @ParameterizedTest
    @CsvSource({
        "차/콜, 차콜",
        "아이/보리, 아이보리",
        "보라/색, 보라색",
        "하늘/색, 하늘색",
        "오트/밀, 오트밀",
        "차/골, 차골",
        "니트 Char/coal, 니트 Charcoal",
        "니트 다크그/레이, 니트 다크그레이",
        "니트 머스/타드, 니트 머스타드",
        "차콜/그레이, 차콜그레이",
        "다크/그레이, 다크그레이"
    })
    @DisplayName("이은 낱말이 색 목록에 그대로 있거나 잘못 읽힌 색 단어면, 조각이 색이어도 붙인다")
    void join_wholeWordIsColor_isAttached(String lines, String joined) {
        assertJoined(lines, joined);
    }

    @ParameterizedTest
    @CsvSource({
        "울/블랙, 울 블랙",
        "맨투맨/차콜, 맨투맨 차콜",
        "블랙/진, 블랙 진",
        "울/다크그레이, 울 다크그레이",
        "울/BLACK, 울 BLACK",
        "울/카멜, 울 카멜",
        "빈티지/블랙, 빈티지 블랙",
        "울/차골, 울 차골",
        "맨투맨/차골, 맨투맨 차골",
        "챠골/니트, 챠골 니트"
    })
    @DisplayName("한쪽 조각 전체가 색이나 잘못 읽힌 색 단어면 띄우고, 자리에 따라 색인 말도 뒤 조각이면 띄운다")
    void join_colorPiece_isSpaced(String lines, String joined) {
        assertJoined(lines, joined);
    }

    @ParameterizedTest
    @CsvSource({"스/틸, 스틸", "방/탄, 방탄", "카멜/울, 카멜울"})
    @DisplayName("한 글자 색과, 앞 조각인 자리에 따라 색인 말은 색으로 보지 않는다")
    void join_ambiguousColorPiece_isNotColor(String lines, String joined) {
        assertJoined(lines, joined);
    }

    @ParameterizedTest
    @CsvSource({
        "팬츠차/콜, 팬츠차콜",
        "팬츠Char/coal, 팬츠Charcoal",
        "롱슬리브차/골, 롱슬리브차골",
        "팬츠차콜그/레이, 팬츠차콜그레이",
        "딥그/린, 딥그린",
        "빈티지그/레이, 빈티지그레이"
    })
    @DisplayName("꾸밈말이나 앞말에 붙은 색 단어의 가운데에서 줄이 바뀌었으면 붙인다")
    void join_attachedColor_isAttached(String lines, String joined) {
        assertJoined(lines, joined);
    }

    @ParameterizedTest
    @CsvSource({"오버핏/니트차콜, 오버핏 니트차콜", "오버핏/니트차골, 오버핏 니트차골", "오버핏/팬츠Charcoal, 오버핏 팬츠Charcoal"})
    @DisplayName("앞말에 붙은 색 단어가 뒤 조각에 온전히 있으면 띄운다")
    void join_attachedColorNotCut_isSpaced(String lines, String joined) {
        assertJoined(lines, joined);
    }

    @ParameterizedTest
    @CsvSource({"니/트, 니트", "오버핏 니/트 팬츠, 오버핏 니트 팬츠", "맨투/맨, 맨투맨", "브이/넥 니트, 브이넥 니트"})
    @DisplayName("한쪽 조각이 한 글자면 붙인다")
    void join_singleCharacterPiece_isAttached(String lines, String joined) {
        assertJoined(lines, joined);
    }

    @ParameterizedTest
    @CsvSource({"와이드/밴딩, 와이드 밴딩", "와이드/밴딩 팬츠, 와이드 밴딩 팬츠"})
    @DisplayName("나머지는 띄운다")
    void join_otherPieces_isSpaced(String lines, String joined) {
        assertJoined(lines, joined);
    }

    @ParameterizedTest
    @CsvSource({
        "쇼퍼백_차/콜, 쇼퍼백_차콜",
        "팬츠[차/콜], 팬츠[차콜]",
        "니트 - 챠/콜..., 니트 - 챠콜...",
        "니트 -/콜, 니트 - 콜",
        "니트/[블랙], 니트 [블랙]"
    })
    @DisplayName("조각은 기호에서 끊기고, 기호에 닿은 줄바꿈은 띄운다")
    void join_symbols_splitPieces(String lines, String joined) {
        assertJoined(lines, joined);
    }

    @ParameterizedTest
    @CsvSource({"니/트/블랙, 니트 블랙", "카/디/건, 카디건", "와이드//밴딩, 와이드 밴딩", "/니트/, 니트"})
    @DisplayName("줄이 여러 번 바뀌면 앞에서부터 잇고, 빈 줄은 없는 것으로 본다")
    void join_severalBreaks_areJoinedInOrder(String lines, String joined) {
        assertJoined(lines, joined);
    }

    @ParameterizedTest
    @ValueSource(strings = {"니트 차\r\n콜", "니트 차 \n 콜", "니트 차\u3000\n\n콜"})
    @DisplayName("캐리지 리턴과 줄 끝의 공백은 줄바꿈의 일부다")
    void join_spacesAroundBreak_areIgnored(String lines) {
        assertThat(LineBreaks.join(lines).name()).isEqualTo("니트 차콜");
    }

    @Test
    @DisplayName("자모가 풀린 이름도 같은 규칙으로 잇는다")
    void join_decomposedName_isJoined() {
        assertThat(LineBreaks.join(Normalizer.normalize("니트 차\n콜", Normalizer.Form.NFD)).name())
                .isEqualTo("니트 차콜");
    }

    @ParameterizedTest
    @ValueSource(strings = {" 울  니트 ", "울\t니트", "울\r니트", ""})
    @DisplayName("줄바꿈이 없으면 그대로 돌려준다")
    void join_withoutBreak_isSame(String name) {
        assertThat(LineBreaks.join(name).name()).isSameAs(name);
    }

    @Test
    @DisplayName("null과 너무 긴 원문은 그대로 돌려준다")
    void join_nullOrTooLong_isSame() {
        String tooLong = "니\n트" + " ".repeat(1_998);

        assertThat(LineBreaks.join(null).name()).isNull();
        assertThat(LineBreaks.join(tooLong).name()).isSameAs(tooLong);
    }

    @ParameterizedTest
    @MethodSource("hugeNames")
    @DisplayName("결합 문자나 줄바꿈이 아주 많은 이름 500개도 금방 처리하고, 200자를 넘는 것은 그대로다")
    void join_hugeNames_isFast(String lines) {
        assertThat(lines).hasSizeBetween(1_900, ProductText.MAX_RAW_LENGTH);

        // 고치기 전에는 가장 빠른 모양도 이름 500개에 3초를 훌쩍 넘었다
        assertTimeoutPreemptively(
                Duration.ofSeconds(3),
                () -> {
                    for (int i = 0; i < 500; i++) {
                        assertThat(ProductText.normalize(LineBreaks.join(lines).name()))
                                .hasSizeGreaterThan(200);
                    }
                });
    }

    static Stream<String> hugeNames() {
        return Stream.of(
                "가" + "\u0301".repeat(666) + "\n\u0316".repeat(666),
                "차\n".repeat(999),
                "a\n".repeat(999),
                "ab\n".repeat(660),
                "팬츠차\n콜".repeat(390));
    }

    @Test
    @DisplayName("한 글자마다 줄이 바뀌고 자모까지 풀린 200자 이름도 모두 붙인다")
    void join_decomposedLongestName_isJoined() {
        String name = "각".repeat(200);
        String lines =
                Normalizer.normalize(name, Normalizer.Form.NFD)
                        .codePoints()
                        .mapToObj(Character::toString)
                        .collect(Collectors.joining("\n"));

        assertThat(ProductText.normalize(LineBreaks.join(lines).name())).isEqualTo(name);
    }

    @ParameterizedTest
    @CsvSource({
        "블루/종 자켓, 블루종 자켓",
        "오버핏 블루/종, 오버핏 블루종",
        "블/루종, 블루종",
        "오버핏블루/종 자켓, 오버핏블루종 자켓",
        "레더/블루종, 레더 블루종",
        "블루종/자켓, 블루종 자켓",
        "울 블루/니트, 울 블루 니트"
    })
    @DisplayName("색 단어로 시작하는 옷 이름의 가운데에서 줄이 바뀌었으면 붙인다")
    void join_garmentWordStartingWithColor_isAttached(String lines, String joined) {
        assertJoined(lines, joined);
    }

    @Test
    @DisplayName("아주 긴 낱말도 뒤에 잘린 색과 한 글자 조각을 알아본다")
    void join_longWord_isDecidedByItsEnd() {
        String longWord = "가나".repeat(40);

        assertJoined(longWord + "Char/coal", longWord + "Charcoal");
        assertJoined(longWord + "/다", longWord + "다");
        assertJoined(longWord + "/블랙", longWord + " 블랙");
        assertJoined("블랙/" + longWord, "블랙 " + longWord);
    }

    @Test
    @DisplayName("서로게이트 쌍은 한 글자로 보고 가운데에서 끊지 않는다")
    void join_surrogatePairs_areKept() {
        // 𠮷은 글자라 조각에 들고, 길이 제한에 걸리는 자리에도 놓인다
        for (int length = 1; length <= 60; length++) {
            String word = "𠮷".repeat(length);

            assertJoined("가" + word + "/다", "가" + word + "다");
        }
        assertJoined("니트/𠮷", "니트𠮷");
    }

    @Test
    @DisplayName("결합 문자로 시작하는 줄은 앞 글자와 합쳐지지 않게 띄운다")
    void join_lineStartsWithCombiningMark_isSpaced() {
        assertJoined("가/\u0301", "가 \u0301");
    }

    private static void assertJoined(String lines, String joined) {
        assertThat(LineBreaks.join(lines.replace('/', '\n')).name()).isEqualTo(joined);
    }
}
