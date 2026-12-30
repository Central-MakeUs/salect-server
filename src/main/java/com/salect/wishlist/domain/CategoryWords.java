package com.salect.wishlist.domain;

import java.util.Arrays;
import java.util.List;
import java.util.Map;

/** 상품명에서 1단계 분류로 보는 단어의 목록. 영문은 소문자로 적는다. */
final class CategoryWords {

    /** 가장 먼저 찾는 단어. */
    static final Map<ProductCategory, List<String>> PRIMARY =
            Map.of(
                    ProductCategory.TOP,
                    words(
                            """
                            셔츠자켓, 셔츠재킷, 티셔츠, 반팔티, 긴팔티, 반소매티, 긴소매티, 후드티, 맨투맨티, 나시티, 롱슬리브, 셔츠, 남방,
                            블라우스, 니트, 스웨터, 맨투맨, 스웨트셔츠, 스웻셔츠, 후드, 후디, 후드티셔츠, 폴로셔츠, 카라티, 피케티, 피케셔츠,
                            럭비셔츠, 탱크탑, 크롭탑, 튜브탑, 민소매, 나시, 슬리브리스, 반집업, 하프집업, 쿼터집업, 니트집업, 풀오버,
                            top, t-shirt, tshirt, tee, shirt, blouse, knit, sweater, sweatshirt,
                            hoodie, hoody, longsleeve, long sleeve, half sleeve, sleeveless,
                            tank top, crop top, polo shirt, half zip, half zip up, quarter zip,
                            pullover, knit zip up"""),
                    ProductCategory.OUTER,
                    words(
                            """
                            자켓, 재킷, 코트, 패딩, 점퍼, 잠바, 파카, 무스탕, 무톤, 가디건, 카디건, 블루종, 바람막이, 윈드브레이커, 아노락,
                            야상, 블레이저, 후드집업, 후디집업, 후디드집업, 플리스집업, 트레이닝집업, 플리스하프집업, 트랙탑, 트랙자켓, 트랙재킷,
                            항공점퍼, 패딩조끼, 경량패딩, 조끼, 베스트, 니트베스트, 니트조끼, 패딩베스트, 구스다운, 덕다운, 트렌치, 떡볶이코트,
                            fur, jacket, coat, padding, jumper, parka, cardigan, blouson,
                            windbreaker, anorak, blazer, hood zip up, hoodie zip up,
                            hooded zip up, fleece zip up, fleece half zip up, fleece half zip,
                            track top, vest, bomber, trench, puffer"""),
                    ProductCategory.PANTS,
                    words(
                            """
                            팬츠, 바지, 스커트팬츠, 치마바지, 슬랙스, 청바지, 반바지, 쇼츠, 숏츠, 쇼트팬츠, 레깅스, 조거, 조거팬츠, 카고팬츠,
                            트레이닝팬츠, 치노, 점프수트, 점프슈트, 오버올, 멜빵바지, 부츠컷, 부츠컷데님, 스웨트쇼츠, 버뮤다, 와이드진, 데님진,
                            블랙진,
                            pants, pant, trousers, slacks, jeans, jean, shorts, leggings,
                            sweatpants, jogger, chino, chinos, overall, overalls, jumpsuit,
                            bootcut"""),
                    ProductCategory.DRESS_SKIRT,
                    words(
                            """
                            원피스, 드레스, 스커트, 치마, 미니스커트, 롱스커트, 미디스커트, 뷔스티에원피스, 셔츠원피스, 니트원피스, 점퍼스커트,
                            큐롯, 스코츠, 스커트쇼츠,
                            one-piece, onepiece, dress, skirt, skirt shorts, skort"""),
                    ProductCategory.SHOES,
                    words(
                            """
                            스니커즈, 운동화, 러닝화, 등산화, 트레킹화, 축구화, 풋살화, 농구화, 테니스화, 코트화, 안전화, 단화, 구두, 로퍼,
                            더비, 더비슈즈, 옥스포드슈즈, 슈즈, 신발, 부츠, 첼시부츠, 레인부츠, 앵클부츠, 부티, 부띠, 워커, 샌들, 슬리퍼,
                            슬라이드, 쪼리, 플립플랍, 클로그, 슬립온, 모카신, 모카슈즈, 하이힐, 펌프스, 플랫슈즈, 메리제인, 메리제인슈즈,
                            방한화, 털신, 실내화, 신발끈, 운동화끈, 깔창, 인솔,
                            sneakers, sneaker, shoes, shoe, boots, boot, booties, bootie, loafer,
                            loafers, derby, sandal, sandals, slipper, slippers, mule, mules, clog,
                            clogs, slip-on, heel, heels, pumps, mary jane, moccasin, moc,
                            slingback"""),
                    ProductCategory.BAG,
                    words(
                            """
                            가방, 백팩, 배낭, 책가방, 숄더백, 크로스백, 메신저백, 토트백, 에코백, 호보백, 버킷백, 미니백, 보스턴백, 더플백,
                            웨이스트백, 힙색, 클러치, 파우치, 파우치백, 브리프케이스, 서류가방, 캐리어, 지갑, 반지갑, 장지갑, 카드지갑,
                            카드홀더, 카드케이스, 머니클립, 볼링백, 짐색, 보부상백, 쇼퍼백, 호보, 슬링백팩, 스트링백, 노트북파우치, 힙쌕백,
                            레더백, 데이팩, 월렛, 쇼핑백,
                            bag, backpack, back pack, rucksack, tote, tote bag, shoulder bag,
                            cross bag, crossbody, messenger bag, duffle, duffle bag, eco bag,
                            pouch, clutch, wallet, card holder, card case, carrier, hobo,
                            sling bag, briefcase"""),
                    ProductCategory.ACCESSORY,
                    words(
                            """
                            모자, 볼캡, 야구모자, 캠프캡, 비니, 버킷햇, 벙거지, 베레모, 군밤모자, 트루퍼햇, 바라클라바, 머플러, 목도리,
                            스카프, 넥워머, 장갑, 양말, 삭스, 스타킹, 타이즈, 레그워머, 벨트, 넥타이, 목걸이, 네크리스, 팔찌, 브레이슬릿,
                            반지, 귀걸이, 이어링, 피어싱, 발찌, 시계, 손목시계, 선글라스, 안경, 안경테, 헤어핀, 헤어밴드, 머리끈, 스크런치,
                            키링, 키체인, 안경케이스, 브로치, 귀마개, 이어머프, 손수건, 글러브, 글로브, 워치, 고글, 피티드캡, 사우나햇,
                            cap, ball cap, beanie, hat, bucket hat, beret, balaclava, muffler,
                            scarf, gloves, glove, socks, sock, stockings, belt, necktie, necklace,
                            bracelet, ring, earring, earrings, watch, sunglasses, glasses,
                            keyring, key ring, keychain, trucker hat, leg warmer, photocard holder"""),
                    ProductCategory.ETC,
                    words(
                            """
                            우산, 양산, 브라, 브라탑, 팬티, 드로즈, 속옷, 언더웨어, 파자마, 잠옷, 홈웨어, 수영복, 비키니, 래쉬가드,
                            언더셔츠, 보이쇼츠, 트렁크, 내의, 잠옷세트, 팬티세트, 이불, 담요,
                            bra, underwear, pajama, pajamas, bikini"""));

    /** 앞에 한글이 붙으면 다른 말이라, 따로 쓴 때만 찾는 단어. "링"은 "이어링"에서 찾지 않는다. */
    static final Map<ProductCategory, List<String>> STANDALONE =
            Map.of(
                    ProductCategory.TOP,
                    List.of("티", "탑", "터틀", "폴라티"),
                    ProductCategory.OUTER,
                    List.of("퍼"),
                    ProductCategory.SHOES,
                    List.of("힐", "뮬", "어글리슈즈"),
                    ProductCategory.BAG,
                    List.of("토트", "힙쌕"),
                    ProductCategory.ACCESSORY,
                    List.of("캡", "햇", "타이", "링", "숄", "워머"),
                    ProductCategory.ETC,
                    List.of("로브"));

    /** 소재나 모양이라 다른 단어를 꾸밀 때가 많아, 다른 단어가 없을 때만 찾는 단어. */
    static final Map<ProductCategory, List<String>> SECONDARY =
            Map.of(
                    ProductCategory.TOP,
                    words(
                            """
                            크루넥, 브이넥, 라운드넥, 헨리넥, 모크넥, 터틀넥, 목폴라, 하프넥, 스퀘어넥, 골지, 럭비, 반팔, 숏슬리브,
                            crew neck, crewneck, v-neck, turtleneck, henley, squareneck,
                            short sleeve"""),
                    ProductCategory.OUTER,
                    words(
                            """
                            다운, 플리스, 뽀글이, 푸퍼, 시어링, 트러커, 바시티, down, fleece, shearling"""),
                    ProductCategory.PANTS,
                    List.of("데님", "코듀로이", "트레이닝", "카고", "denim", "cargo"),
                    ProductCategory.DRESS_SKIRT,
                    List.of("sk"),
                    ProductCategory.SHOES,
                    List.of("목토"));

    /** 앞에 한글이 붙어도 가방으로 보는 말. */
    static final String BAG_SUFFIX = "백";

    /** 바로 뒤에 "백"을 붙여 쓰면 가방이 아니거나 가방인지 알 수 없는 말. */
    static final List<String> NOT_BAG_PREFIXES = List.of("슬링", "단", "흑", "컴", "페이", "캐시", "플래시");

    /** 단어를 찾기 전에 지우는 말. 분류 단어가 들어 있지만 상품의 종류가 아니다. */
    static final List<String> IGNORED =
            words(
                    """
                    맥스코트, 코트니, 블랙진주, 베스트셀러, 베스트 셀러, 니트릴, 벨트 포함, 벨트 증정, 벨트 증정품,
                    양말 증정, 가방 증정, 파우치 증정, 쇼핑백 증정, 트레일블레이저""");

    static final List<WordOverride> OVERRIDES =
            List.of(
                    new WordOverride(
                            List.of("플리스", "폴라", "fleece"),
                            words(
                                    """
                                    풀오버, 하프집업, 반집업, 쿼터집업, 니트집업, 후디드풀오버,
                                    pullover, half zip, half zip up, quarter zip"""),
                            ProductCategory.OUTER),
                    new WordOverride(List.of("발열", "내의"), List.of("타이즈"), ProductCategory.ETC));

    private CategoryWords() {}

    private static List<String> words(String text) {
        return Arrays.stream(text.split(",")).map(String::strip).toList();
    }

    /** 이름 어디든 nameParts 중 하나가 있고 고른 단어가 words에 있으면 category로 바꾼다. */
    record WordOverride(List<String> nameParts, List<String> words, ProductCategory category) {}
}
