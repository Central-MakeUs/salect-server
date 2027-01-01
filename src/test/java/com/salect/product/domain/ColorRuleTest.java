package com.salect.product.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

import java.time.Duration;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/** 상품명에서 색을 빼는 규칙과, 뺀 색을 적힌 그대로 돌려주는지 확인한다. */
class ColorRuleTest {

    @ParameterizedTest
    @CsvSource({
        "니트 크림 화이트, 니트 블랙, true",
        "니트 로즈 핑크, 니트 블랙, true",
        "크림 화이트 니트, 블랙 니트, true",
        "니트 네이비 블루, 니트 블랙, true",
        "골드 버튼 자켓, 버튼 자켓, false",
        "블랙 골드 버튼 자켓, 화이트 골드 버튼 자켓, true",
        "블랙 골드 버튼 자켓, 블랙 버튼 자켓, false",
        "Black Label Hoodie, Hoodie, false",
        "데일리 니트 빨강, 데일리 니트 - 5 COLOR, true",
        "후디 라이트 그레이, 후디 (크림), true",
        "라이트 다운 재킷, 다운 재킷, false",
        "티셔츠 - 골드 로저: 원피스, 티셔츠 - 실버 서퍼: 마블, false",
        "티셔츠 - 블랙 팬서: 마블, 티셔츠 - 레드 스컬: 마블, false",
        "에어 - 블랙:팬텀, 에어 - 블랙:서밋 화이트, true",
        "에어 - 팬텀:네이비 블루, 에어 - 블랙/화이트:팬텀, true",
        "에어 1.5, 에어 15, false",
        "에어 1.5 블랙, 에어 １．５ 화이트, true",
        "에어 No.5, 에어 No 5, true",
        "에어 1.5 COLOR, 에어 1.6 COLOR, false",
        "팬츠 DC1234 컬러, 팬츠 DC5678 컬러, false",
        "니트 5 COLOR, 니트 (3컬러), true",
        "니트 5 COLOR, 니트 12 COLORS, true"
    })
    @DisplayName("색만 다른 이름은 비교용 이름이 같고, 색이 아닌 말이 다르면 다르다")
    void split_twoNames_haveSameKeyOnlyWhenColorDiffers(String a, String b, boolean isSame) {
        assertThat(key(a).equals(key(b))).as(key(a) + " / " + key(b)).isEqualTo(isSame);
    }

    @ParameterizedTest
    @CsvSource(
            nullValues = "null",
            value = {
                // 색이 없는 이름
                "Zip-Up Hoodie, zipuphoodie, null",
                "블랙핑크 티셔츠, 블랙핑크티셔츠, null",
                "Blackout Tee, blackouttee, null",
                "홀스레더블랙, 홀스레더블랙, null",
                // 적힌 표기 그대로의 색
                "니트 크림 화이트, 니트, 크림 화이트",
                "Wool Knit Dark GREY, woolknit, Dark GREY",
                "블랙 니트, 니트, 블랙",
                "니트 off-white, 니트, off-white",
                "Hoodie Sky Blue, hoodie, Sky Blue",
                "Hoodie ＢＬＡＣＫ, hoodie, ＢＬＡＣＫ",
                "니트 블랙/화이트, 니트, 블랙/화이트",
                "블랙 니트 (화이트), 니트, 블랙 화이트",
                "블랙 니트 블랙, 니트, 블랙",
                // 품번
                "에어 블랙 / KE3526, 에어, 블랙",
                "에어 블랙 / FV8911-010, 에어, 블랙",
                "에어 블랙 / 1174470-CHE, 에어, 블랙",
                "니트 / 울 혼방, 니트울혼방, null",
                // 묶음 표기
                "니트 5 COLOR, 니트, 5 COLOR",
                "니트 3컬러, 니트, 3컬러",
                "니트 2 COLORS, 니트, 2 COLORS",
                "니트 (3컬러), 니트, 3컬러",
                "니트 12 COLORS, 니트, 12 COLORS",
                "에어 1.5 COLOR, 에어1.5color, null",
                "팬츠 DC1234 컬러, 팬츠dc1234컬러, null",
                "니트 100 COLORS, 니트100colors, null",
                "니트 컬러 추가, 니트, null",
                "니트 2PACK, 니트2pack, null",
                // 쌍점으로 이은 색
                "에어 - 블랙:서밋 화이트, 에어, 블랙:서밋 화이트",
                "에어 - 블랙:팬텀, 에어, 블랙",
                "티셔츠 - 시즌2:토끼, 티셔츠시즌2토끼, null",
                "티셔츠 - 골드 로저: 원피스, 티셔츠골드로저원피스, null",
                "티셔츠 - 블랙 라벨: 원피스, 티셔츠블랙라벨원피스, null",
                // 숫자 사이의 점
                "에어 1.5 블랙, 에어1.5, 블랙",
                "에어 v.2.0., 에어v2.0, null",
                // 숫자에 붙은 영문 색
                "팬츠 DCWPT017BLACK, 팬츠dcwpt017, BLACK",
                // 자리에 따라 색인 말
                "니트 크림, 니트, 크림",
                "니트 (크림) 기모, 니트기모, 크림",
                "니트 (크림/네이비) 기모, 니트기모, 크림/네이비",
                "니트 (골드 버튼), 니트골드버튼, null",
                "골드 버튼 자켓, 골드버튼자켓, null",
                "크림 니트, 크림니트, null",
                // 라벨
                "블랙 라벨 후디, 블랙라벨후디, null",
                "화이트 블랙라벨 후디, 블랙라벨후디, 화이트",
                "화이트 블랙 라벨 후디, 블랙라벨후디, 화이트",
                "[기모추가] 니트 블랙, 기모추가니트, 블랙",
                // 차콜의 다른 표기
                "니트 챠콜, 니트, 챠콜",
                "니트 다크 챠콜, 니트, 다크 챠콜",
                // 에디션
                "블랙 에디션 후디, 블랙에디션후디, null",
                "후디 블랙에디션, 후디블랙에디션, null",
                "Hoodie Black Edition, hoodieblackedition, null",
                "블랙 에디션 후디 화이트, 블랙에디션후디, 화이트",
                "티셔츠 - 블랙 에디션: 원피스, 티셔츠블랙에디션원피스, null",
                // 잘린 이름의 마지막 낱말은 색인지 알 수 없다
                "레더 블루..., 레더블루, null",
                "레더 블루…, 레더블루, null",
                "레더 스카이 블루..., 레더스카이블루, null",
                "레더 (블루..., 레더블루, null",
                "레더 블랙/블루..., 레더블루, 블랙",
                "블랙 레더 자..., 레더자, 블랙",
                "블랙 레더 크림..., 레더크림, 블랙",
                "레더 크림 버..., 레더크림버, null",
                "니트 5 COLOR..., 니트5color, null",
                "팬츠 A017BLACK..., 팬츠a017black, null",
                "에어 - 블랙:화..., 에어화, 블랙"
            })
    @DisplayName("비교용 이름과 색 이름을 나눈다")
    void split_name_returnsKeyAndColorName(String name, String key, String colorName) {
        assertThat(ColorRule.split(name)).isEqualTo(new ColorlessName(key, colorName));
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "검은색",
                "하얀색",
                "흑색",
                "백색",
                "먹색",
                "쥐색",
                "그레이지",
                "곤색",
                "소라색",
                "코발트",
                "터콰이즈",
                "청록",
                "청록색",
                "연두",
                "연두색",
                "자주색",
                "살구색",
                "마젠타",
                "마룬",
                "테라코타",
                "노랑색",
                "빨강색",
                "파랑색",
                "베이지색",
                "카키색",
                "Teal",
                "Turquoise",
                "Cobalt",
                "Maroon",
                "코발트 블루",
                "다크 청록색",
                "틸",
                "Magenta",
                "Terracotta",
                "Greige",
                "오프화이트",
                "라이트그레이",
                "다크그레이",
                "다크네이비",
                "라이트블루",
                "다크블루",
                "다크브라운",
                "라이트베이지",
                "라이트핑크",
                "다크그린",
                "네이비블루",
                "인디핑크",
                "더스티핑크",
                "차콜그레이",
                "챠콜그레이",
                "아이스블루",
                "로얄블루",
                "로열블루",
                "베이비핑크",
                "베이비블루",
                "에끄루",
                "은색",
                "금색",
                "크림색",
                "상아색",
                "Offwhite"
            })
    @DisplayName("덜 쓰이는 색 이름과 \"색\"을 붙인 표기도 이름 어디에 있든 색으로 본다")
    void split_otherColorWords_areColors(String color) {
        assertThat(ColorRule.split("니트 " + color)).isEqualTo(new ColorlessName("니트", color));
        assertThat(ColorRule.split(color + " 니트")).isEqualTo(new ColorlessName("니트", color));
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "버터",
                "바닐라",
                "모스",
                "스카이",
                "하늘",
                "소라",
                "세이지",
                "살구",
                "카라멜",
                "캐멀",
                "캐멜",
                "브론즈",
                "브릭",
                "아쿠아",
                "그라파이트",
                "건메탈",
                "오트",
                "멀티",
                "Butter",
                "Vanilla",
                "Moss",
                "Sky",
                "Sage",
                "Caramel",
                "Bronze",
                "Brick",
                "Aqua",
                "Graphite",
                "Gunmetal",
                "Multi"
            })
    @DisplayName("색이 아닌 뜻으로도 쓰는 말은 괄호 안, 이름 끝, 다른 색 바로 앞에서만 색으로 본다")
    void split_positionalWords_areColorsOnlyInPlace(String word) {
        assertThat(ColorRule.split("니트 " + word)).isEqualTo(new ColorlessName("니트", word));
        assertThat(ColorRule.split("니트 (" + word + ") 기모"))
                .isEqualTo(new ColorlessName("니트기모", word));
        assertThat(ColorRule.split(word + " 그린 니트"))
                .isEqualTo(new ColorlessName("니트", word + " 그린"));
        assertThat(ColorRule.split(word + " 니트"))
                .isEqualTo(new ColorlessName(ColorRule.fold(word) + "니트", null));
        assertThat(ColorRule.split("니트 " + word + "..."))
                .isEqualTo(new ColorlessName("니트" + ColorRule.fold(word), null));
    }

    @ParameterizedTest
    @CsvSource(
            nullValues = "null",
            value = {
                "후디 x 오프화이트, 후디x오프화이트, null",
                "후디 X 오프화이트, 후디x오프화이트, null",
                "후디 × 오프화이트, 후디오프화이트, null",
                "후디 ×오프화이트, 후디오프화이트, null",
                "후디 x 오프 화이트, 후디x오프화이트, null",
                "Hoodie x Off-White, hoodiexoffwhite, null",
                "Hoodie X OFF WHITE, hoodiexoffwhite, null",
                "Hoodie x Offwhite, hoodiexoffwhite, null",
                "후디 x (오프화이트), 후디x오프화이트, null",
                "브랜드 x [오프화이트] 후디, 브랜드x오프화이트후디, null",
                "브랜드×오프화이트 후디, 브랜드오프화이트후디, null",
                // 협업 표기가 아닌 색은 그대로 뺀다
                "브랜드 x 오프화이트 후디 블랙, 브랜드x오프화이트후디, 블랙",
                "블랙 후디 x 오프화이트, 후디x오프화이트, 블랙",
                "브랜드 x 오프화이트 후디 오프화이트, 브랜드x오프화이트후디, 오프화이트",
                "후디 오프화이트, 후디, 오프화이트",
                "후디 오프 화이트, 후디, 오프 화이트",
                "후디 max 오프화이트, 후디max, 오프화이트",
                "후디 x 화이트, 후디x, 화이트",
                // x 앞도 색이면 색 조합이다
                "후디 블랙 x 오프화이트, 후디x, 블랙 오프화이트",
                "후디 (블랙) x 오프화이트, 후디x, 블랙 오프화이트",
                "후디 딥블루 x 오프화이트, 후디x, 딥블루 오프화이트",
                "후디 블랙×오프화이트, 후디, 블랙×오프화이트",
                "후디 [블랙] x 오프화이트, 후디x, 블랙 오프화이트",
                "후디 크림 × 오프화이트, 후디, 크림 × 오프화이트",
                "니트 (크림) x 오프화이트, 니트x, 크림 오프화이트",
                // 쌍점으로 이은 색의 꼬리는 통째로 뺀다
                "후디 - 브랜드 x 오프화이트:블랙, 후디, 블랙",
                // 잘린 이름
                "후디 x 오프화이트..., 후디x오프화이트, null",
                "후디 x 오프 화이트..., 후디x오프화이트, null",
                "후디 x 오프화이트 자..., 후디x오프화이트자, null"
            })
    @DisplayName("협업 표기 x 뒤의 오프화이트는 브랜드 이름이라 색으로 보지 않는다")
    void split_offWhiteAfterCollaboration_isNotColor(String name, String key, String colorName) {
        assertThat(ColorRule.split(name)).isEqualTo(new ColorlessName(key, colorName));
    }

    @ParameterizedTest
    @CsvSource(
            nullValues = "null",
            value = {
                "니트 딥블루, 니트, 딥블루",
                "딥블루 니트, 니트, 딥블루",
                "니트 페일핑크, 니트, 페일핑크",
                "니트 웜그레이, 니트, 웜그레이",
                "Knit Darkblue, knit, Darkblue",
                "니트 라이트 딥블루, 니트, 라이트 딥블루",
                // 꾸밈말을 두 개까지 붙여 쓴다
                "니트 다크애쉬그레이, 니트, 다크애쉬그레이",
                "니트 라이트웜그레이, 니트, 라이트웜그레이",
                "딥다크레드 니트, 니트, 딥다크레드",
                "니트 (딥그린/블랙) 기모, 니트기모, 딥그린/블랙",
                "에어 - 딥블루:팬텀, 에어, 딥블루",
                // 자리에 따라 색인 말
                "니트 다크크림, 니트, 다크크림",
                "니트 (다크크림) 기모, 니트기모, 다크크림",
                "다크크림 니트, 다크크림니트, null",
                "다크크림 화이트 니트, 니트, 다크크림 화이트",
                "니트 (다크크림/골드) 기모, 니트기모, 다크크림/골드",
                // 색이 아닌 말
                "딥블루종, 딥블루종, null",
                "헤비딥블루 니트, 헤비딥블루니트, null",
                "딥블루 라벨 니트, 딥블루라벨니트, null",
                "라이트다운 재킷, 라이트다운재킷, null",
                "니트 딥블루..., 니트딥블루, null"
            })
    @DisplayName("꾸밈말을 색에 붙여 써도 띄어 쓴 것과 똑같이 함께 뺀다")
    void split_modifierAttachedToColor_isRemovedTogether(
            String name, String key, String colorName) {
        assertThat(ColorRule.split(name)).isEqualTo(new ColorlessName(key, colorName));
    }

    @ParameterizedTest
    @CsvSource(
            nullValues = "null",
            value = {
                "니트 팬츠[차콜], 니트팬츠, 차콜",
                "니트 팬츠_차콜, 니트팬츠, 차콜",
                "니트 팬츠차콜, 니트팬츠, 차콜",
                "니트 팬츠챠콜, 니트팬츠, 챠콜",
                "니트 팬츠차콜그레이, 니트팬츠, 차콜그레이",
                "니트 팬츠챠콜그레이, 니트팬츠, 챠콜그레이",
                "니트 팬츠Charcoal, 니트팬츠, Charcoal",
                "니트 팬츠CHACOAL, 니트팬츠, CHACOAL",
                "NIT PANTS (chacoal), nitpants, chacoal",
                "니트 팬츠차콜 기모, 니트팬츠기모, 차콜",
                "니트 팬츠Charcoal Gray, 니트팬츠, Charcoal Gray",
                "니트 팬츠_Charcoal Gray, 니트팬츠, Charcoal Gray",
                "니트 팬츠차콜/블랙, 니트팬츠, 차콜/블랙",
                // 앞의 "다크"는 함께 색이다
                "파자마 세트다크 차콜, 파자마세트, 다크 차콜",
                "파자마 세트_다크 차콜, 파자마세트, 다크 차콜",
                "파자마 세트다크차콜, 파자마세트, 다크차콜",
                "파자마 세트Dark Charcoal, 파자마세트, Dark Charcoal",
                "파자마 세트다크-차콜 기모, 파자마세트기모, 다크-차콜",
                // 다른 꾸밈말은 띄어 쓴 때만 색이다
                "니트 라이트 차콜, 니트, 라이트 차콜",
                "스포트라이트차콜 니트, 스포트라이트니트, 차콜",
                "스포트라이트 차콜 니트, 스포트라이트니트, 차콜",
                // 쌍점으로 이은 색과 협업 표기
                "에어 - 솔리드차콜:블랙, 에어, 차콜:블랙",
                "후디차콜 x 오프화이트, 후디x, 차콜 오프화이트",
                // 색이 아닌 말
                "니트 팬츠차콜 라벨, 니트팬츠차콜라벨, null",
                "세트다크 차콜 에디션, 세트다크차콜에디션, null",
                "니트 팬츠차콜릿, 니트팬츠차콜릿, null",
                "니트 팬츠차콜2, 니트팬츠차콜2, null",
                "니트 팬츠차콜..., 니트팬츠차콜, null",
                "세트다크 차콜..., 세트다크차콜, null",
                "니트 팬츠차콜 자..., 니트팬츠자, 차콜",
                // 다른 색은 앞말에 붙으면 색이 아니다
                "니트 올블랙, 니트올블랙, null",
                "니트 팬츠그레이, 니트팬츠그레이, null",
                "니트 팬츠Navy, 니트팬츠navy, null"
            })
    @DisplayName("차콜 계열은 앞말에 붙어 단어 끝에 있어도 색으로 본다")
    void split_charcoalAttachedToPreviousWord_isColor(String name, String key, String colorName) {
        assertThat(ColorRule.split(name)).isEqualTo(new ColorlessName(key, colorName));
    }

    @ParameterizedTest
    @ValueSource(strings = {"데님", "체리", "루비", "아이스"})
    @DisplayName("소재나 무늬로도 쓰는 말은 색으로 보지 않는다")
    void split_ambiguousWords_areNotColors(String word) {
        assertThat(ColorRule.split("니트 " + word)).isEqualTo(new ColorlessName("니트" + word, null));
    }

    @ParameterizedTest
    @CsvSource({
        "블랙, 화이트",
        "A 블랙, A 화이트",
        "A 블랙, B 블랙",
        "백 블랙, 백 화이트",
        "★ 블랙, ♥ 블랙",
        "★, ♥",
        "크림, 골드",
        "5 COLOR, 3 COLOR"
    })
    @DisplayName("색을 빼고 남는 이름이 없거나 한 글자면 서로 다른 상품을 합치지 않는다")
    void split_tooShortRemainder_keepsNamesApart(String a, String b) {
        assertThat(key(a)).isNotBlank().isNotEqualTo(key(b));
    }

    @Test
    @DisplayName("한 글자만 남아 이름을 그대로 쓸 때도 색 이름은 알려 준다")
    void split_tooShortRemainder_stillReturnsColorName() {
        assertThat(ColorRule.split("백 Black")).isEqualTo(new ColorlessName("백 black", "Black"));
    }

    static Stream<String> hostileNames() {
        return Stream.of(
                        "다크 ",
                        "dark ",
                        "멜란지 ",
                        "멜란지-",
                        "애쉬 ",
                        "스톤 - ",
                        "크림,",
                        "크림/",
                        "블랙 ",
                        "스카이 ",
                        "스카이          ",
                        "(",
                        "(크림",
                        "(크림 ",
                        "(크림)",
                        ")",
                        " ",
                        "- ",
                        " - ",
                        " - 블랙:",
                        "블랙:",
                        "1.",
                        "1",
                        "1 ",
                        "1black",
                        " / 1",
                        " /",
                        "컬러 ",
                        "블랙 라벨 ",
                        "딥",
                        "딥블루 ",
                        "딥크림 ",
                        "다크크림 ",
                        "(다크크림/",
                        "다크애쉬 ",
                        "x ",
                        "x 오프화이트 ",
                        "블랙 x ",
                        "블랙 x 오프 ",
                        "×오프화이트",
                        "크림 × ",
                        "차콜",
                        "차콜 ",
                        "팬츠차콜 ",
                        "세트다크 차콜 ",
                        "세트다크",
                        "세트다크 ",
                        "다크-",
                        "charcoal",
                        "dark charcoal ",
                        "다크 차콜 라벨 ",
                        "팬츠차콜 x 오프 ",
                        "ﷺ",
                        "⑴")
                .flatMap(
                        part ->
                                Stream.of("", "니", "블랙", "크림", "차콜", "라벨", "...", "블랙...")
                                        .map(tail -> fill(part, 200 - tail.length()) + tail));
    }

    private static String fill(String part, int length) {
        return part.repeat(length / part.length() + 1).substring(0, length);
    }

    @Test
    @DisplayName("같은 말을 200자까지 반복한 이름도 금방 끝난다")
    void split_hostileNames_finishQuickly() {
        hostileNames()
                .forEach(
                        name ->
                                assertTimeoutPreemptively(
                                        Duration.ofMillis(500), () -> ColorRule.split(name), name));
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "다크 ", "애쉬 ", "스톤 ", "다크애쉬 ", "다크크림 ", "크림,", "(크림 ", "1 ", "세트다크 ", "팬츠차콜 "
            })
    @DisplayName("반복한 이름 200개를 한 번에 담아도 2초 안에 끝난다")
    void split_200HostileNames_finishQuickly(String part) {
        String name = fill(part, 199) + "니";
        assertTimeoutPreemptively(
                Duration.ofSeconds(2),
                () -> {
                    for (int i = 0; i < 200; i++) {
                        ColorRule.split(name);
                    }
                });
    }

    private static String key(String name) {
        return ColorRule.split(name).key();
    }
}
