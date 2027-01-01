package com.salect.product.domain;

import java.util.List;
import java.util.stream.Stream;

/** 상품명에서 색으로 보는 말의 목록. 영문은 소문자로 적는다. */
final class ColorWords {

    /** 이름 어디에 있어도 색인 말. */
    static final List<String> KOREAN =
            words(
                    """
                    블랙, 검정, 검정색, 화이트, 흰색, 하양, 그레이, 회색, 차콜, 챠콜, 네이비, 남색, 블루, 파랑, 파란색, 스카이블루,
                    스카이 블루, 하늘색, 인디고, 레드, 빨강, 빨간색, 버건디, 와인, 핑크, 분홍, 분홍색, 오렌지, 주황, 주황색, 옐로우,
                    옐로, 노랑, 노란색, 그린, 초록, 초록색, 카키, 올리브, 민트, 퍼플, 보라, 보라색, 라벤더, 라일락, 브라운, 갈색,
                    베이지, 아이보리, 에크루, 오트밀, 멜란지, 멜란지그레이, 멜란지 그레이, 체스넛, 플럼, 누아르, 생지,
                    검은색, 하얀색, 흑색, 백색, 먹색, 쥐색, 그레이지, 곤색, 소라색, 파랑색, 코발트, 터콰이즈, 청록, 청록색,
                    연두, 연두색, 카키색, 빨강색, 자주색, 마젠타, 마룬, 테라코타, 살구색, 노랑색, 베이지색, 틸,
                    오프화이트, 라이트그레이, 다크그레이, 다크네이비, 라이트블루, 다크블루, 다크브라운, 라이트베이지,
                    라이트핑크, 다크그린, 네이비블루, 인디핑크, 더스티핑크, 차콜그레이, 챠콜그레이, 아이스블루, 로얄블루,
                    로열블루, 베이비핑크, 베이비블루, 에끄루, 은색, 금색, 크림색, 상아색""");

    static final List<String> ENGLISH =
            words(
                    """
                    black, white, grey, gray, charcoal, navy, blue, skyblue, sky blue, indigo,
                    red, burgundy, wine, pink, orange, yellow, green, khaki, olive, mint,
                    purple, lavender, lilac, brown, beige, ivory, ecru, oatmeal, oat meal,
                    melange, chestnut, plum, teal, turquoise, cobalt, maroon,
                    magenta, terracotta, greige, offwhite, chacoal""");

    /** 앞말에 붙어 단어 끝에 있어도 색인 말. 다른 말의 끝과 헷갈리지 않는 색만 넣고, 위의 목록에도 넣는다. */
    static final List<String> ATTACHABLE = words("차콜, 챠콜, charcoal, chacoal, 차콜그레이, 챠콜그레이");

    /** 색이 아닌 뜻으로도 쓰여, 괄호 안이나 이름 끝 또는 다른 색 바로 앞에서만 색으로 보는 말. */
    static final List<String> POSITIONAL_KOREAN =
            words(
                    """
                    크림, 카멜, 코코아, 초코, 모카, 커피, 샌드, 스톤, 실버, 골드, 카본, 신더, 머스타드, 코랄, 피치, 로즈, 레몬,
                    라임, 애쉬, 토프, 탄, 위트, 플랙스, 데님블루, 중청, 진청, 연청, 흑청,
                    버터, 바닐라, 모스, 스카이, 하늘, 소라, 세이지, 살구, 카라멜, 캐멀, 캐멜, 브론즈, 브릭, 아쿠아,
                    그라파이트, 건메탈, 오트, 멀티""");

    static final List<String> POSITIONAL_ENGLISH =
            words(
                    """
                    cream, camel, cocoa, choco, mocha, coffee, sand, stone, silver, gold,
                    carbon, cinder, mustard, coral, peach, rose, lemon, lime, ash, taupe, tan,
                    wheat, butter, vanilla, moss, sky, sage, caramel, bronze, brick, aqua,
                    graphite, gunmetal, multi""");

    /** 바로 뒤에 색이 올 때만 색의 일부로 보는 말. */
    static final List<String> MODIFIER_KOREAN =
            words(
                    """
                    다크, 딥, 라이트, 페일, 페이드, 피그먼트, 더스티, 더스티드, 스톤, 오프, 서밋, 헤더, 워시드, 빈티지, 미드, 스피드,
                    스타우트, 나이트, 웜, 쿨, 애쉬, 멜란지""");

    static final List<String> MODIFIER_ENGLISH =
            words(
                    """
                    dark, deep, light, pale, faded, pigment, dusty, dusted, stone, off, summit,
                    heather, washed, vintage, mid, night, warm, cool, ash, melange, oat""");

    private ColorWords() {}

    private static List<String> words(String commaSeparated) {
        return Stream.of(commaSeparated.split(",")).map(String::strip).toList();
    }
}
