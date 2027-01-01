package com.salect.wishlist.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.salect.combination.dto.SampleCombinationItemRequest;
import com.salect.product.dto.AdminPriceRecordItemRequest;
import com.salect.support.MutableClock;
import com.salect.support.ServiceDbTest;
import com.salect.wishlist.dto.WishlistAddItemRequest;
import com.salect.wishlist.dto.WishlistAddRequest;
import com.salect.wishlist.dto.WishlistAddResult;
import com.salect.wishlist.dto.WishlistAddStatus;
import com.salect.wishlist.dto.WishlistUpdateRequest;
import jakarta.persistence.EntityManagerFactory;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.function.IntFunction;
import java.util.stream.IntStream;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;

/** 줄이 바뀐 자리와 띄어쓰기가 다른 캡처를 같은 상품으로 담는 규칙을 실제 PostgreSQL에서 확인한다. */
@ServiceDbTest
@Import(WishlistServiceTest.Services.class)
class WishlistNameSpacingTest {

    private static final Instant NOW = Instant.parse("2026-12-23T03:00:00Z");
    private static final Instant T1 = Instant.parse("2026-12-20T05:00:00Z");
    private static final Instant T2 = T1.plus(1, ChronoUnit.DAYS);

    @Autowired private WishlistService wishlistService;
    @Autowired private MutableClock clock;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private EntityManagerFactory entityManagerFactory;

    private Long userId;

    @BeforeEach
    void setUp() {
        clock.set(NOW);
        userId = createUser();
    }

    @ParameterizedTest
    @CsvSource({
        "울 니트 차/콜, 울 니트/차콜, 울 니트 차콜",
        "오버핏 울/피코트 블랙, 오버핏/울 피코트/블랙, 오버핏 울피코트 블랙",
        "울 니트/챠골, 울니트_챠/콜, 울 니트 챠콜",
        "맨투맨 울/차골, 맨투맨/울 차콜, 맨투맨 울 차콜"
    })
    @DisplayName("줄이 다르게 바뀐 두 캡처는 같은 상품이고, 먼저 담은 표기를 쓴다")
    void add_linesBreakDifferently_isSameItem(String first, String second, String name) {
        assertThat(add(first.replace('/', '\n'), T1).status()).isEqualTo(WishlistAddStatus.ADDED);

        WishlistAddResult again = add(second.replace('/', '\n'), T2);

        assertThat(again.status()).isEqualTo(WishlistAddStatus.ALREADY_IN);
        assertThat(again.item().name()).isEqualTo(name);
        assertThat(productNames()).containsExactly(name);
    }

    @Test
    @DisplayName("고치기 전 이름은 줄바꿈을 이은 뒤의 이름이다")
    void add_misreadNameWithBreak_keepsJoinedName() {
        add("울 니트\r\n롱슬리브 차\r\n골", T1);

        assertThat(productNames()).containsExactly("울 니트 롱슬리브 차콜");
        assertThat(jdbc.queryForList("select misread_name from wishlist_items", String.class))
                .containsExactly("울 니트 롱슬리브 차골");
    }

    @Test
    @DisplayName("한 요청에 띄어쓰기만 다른 이름이 함께 와도 하나로 담고 가격도 한 상품에 남긴다")
    void add_spacingDiffersInOneRequest_isOneItem() {
        assertThat(addAll(item("울 니트_블랙", T1), item("울니트 블랙", T2)))
                .extracting(WishlistAddResult::status)
                .containsExactly(WishlistAddStatus.ADDED, WishlistAddStatus.ALREADY_IN);

        assertThat(productNames()).containsExactly("울 니트_블랙");
        assertThat(count("price_records")).isEqualTo(2);
        assertThat(count("product_prices")).isEqualTo(1);
    }

    @Test
    @DisplayName("띄어쓰기가 다르게 잘린 이름도 같은 상품이고, 어느 쪽이든 전체 이름과 이어진다")
    void add_truncatedSpacingDiffers_isLinkedToSameFullName() {
        add("울 니트 - 챠...", T1);

        assertThat(add("울 니트 -챠...", T2).status()).isEqualTo(WishlistAddStatus.ALREADY_IN);
        WishlistAddResult full = add("울 니트 -챠콜", T2.plus(1, ChronoUnit.DAYS));
        assertThat(full.status()).isEqualTo(WishlistAddStatus.ALREADY_IN);
        assertThat(full.item().name()).isEqualTo("울 니트 -챠콜");

        for (String truncated : List.of("울 니트 - 챠...", "울 니트 -챠...")) {
            WishlistAddResult matched =
                    wishlistService
                            .add(createUser(), new WishlistAddRequest(List.of(item(truncated, T1))))
                            .results()
                            .getFirst();
            assertThat(matched.item().name()).isEqualTo("울 니트 -챠콜");
            assertThat(add(truncated, NOW).status()).isEqualTo(WishlistAddStatus.ALREADY_IN);
        }
        assertThat(count("wishlist_items where user_id = " + userId)).isEqualTo(1);
    }

    @Test
    @DisplayName("한 화면에 띄어쓰기만 다르게 잘린 이름이 둘이면 서로 다른 상품이라 둘 다 담는다")
    void add_truncatedSpacingDiffersOnOneScreen_addsBoth() {
        WishlistAddItemRequest[] screen = {item("울 니트 - 챠...", T1), item("울 니트 -챠...", T1)};

        assertThat(addAll(screen))
                .extracting(WishlistAddResult::status)
                .containsOnly(WishlistAddStatus.ADDED);
        assertThat(addAll(screen))
                .extracting(WishlistAddResult::status)
                .containsOnly(WishlistAddStatus.ALREADY_IN);
        assertThat(productNames()).containsExactly("울 니트 - 챠...");
    }

    @Test
    @DisplayName("띄어쓰기가 다르게 잘린 이름을 이어서 찍은 화면에서 가격이 다르면 다른 상품으로 담는다")
    void add_truncatedSpacingDiffersOnScrolledScreens_addsBoth() {
        insertProduct("울 니트 - 챠콜");

        assertThat(
                        addAll(
                                item("울 니트 - 챠...", 50_000, T1),
                                item("울 니트 -챠...", 60_000, T1.plusSeconds(60))))
                .extracting(WishlistAddResult::status)
                .containsOnly(WishlistAddStatus.ADDED);
    }

    @Test
    @DisplayName("띄어쓰기만 다른 전체 이름 둘은 잘린 이름을 담을 때 상품 하나로 센다")
    void add_fullNamesDifferInSpacing_countAsOneForTruncated() {
        List<WishlistAddResult> results =
                addAll(
                        item("울 니트 블랙", 50_000, T1),
                        item("울니트 블랙", 50_000, T1),
                        item("울 니트...", 50_000, T1),
                        item("울 니트...", 60_000, T1));

        assertThat(results)
                .extracting(result -> result.status() + " " + result.item().name())
                .containsExactly(
                        "ADDED 울 니트 블랙",
                        "ALREADY_IN 울 니트 블랙",
                        "ALREADY_IN 울 니트 블랙",
                        "ADDED 울 니트...");
    }

    @Test
    @DisplayName("이미 있는 상품 200개를 다른 띄어쓰기로 담아도 SQL 수는 개수에 따라 늘지 않는다")
    void add_200OtherSpacings_hasConstantStatements() {
        for (String ending : List.of("", "...")) {
            addAll(items(200, n -> "상품 " + n + "번" + ending));
            WishlistAddItemRequest[] one = items(1, n -> "상품_" + n + "번" + ending);
            WishlistAddItemRequest[] all = items(200, n -> "상품_" + n + "번" + ending);

            long oneCount = countStatements(createUser(), one) - 1;
            assertThat(countStatements(createUser(), all) - 200).isEqualTo(oneCount);
        }
        assertThat(count("products")).isEqualTo(400);
    }

    @Test
    @DisplayName("색이 잡히는 표기로 다시 담으면 ALREADY_IN이고, 색 이름과 가격 비교도 바뀐 이름을 따른다")
    void add_onlyNewSpellingHasColor_renamesProduct() {
        addAll(item("팬츠 네이비", 40_000, T1));
        WishlistAddResult first = add("팬츠블랙", T1);
        assertThat(first.item().colorName()).isNull();
        assertThat(first.item().priceComparison().lowestPrice()).isNull();

        WishlistAddResult again = add("팬츠_블랙", T2);

        assertThat(again.status()).isEqualTo(WishlistAddStatus.ALREADY_IN);
        assertThat(again.item().name()).isEqualTo("팬츠_블랙");
        assertThat(again.item().colorName()).isEqualTo("블랙");
        assertThat(again.item().priceComparison().lowestPrice()).isEqualTo(40_000);
        assertThat(productNames()).containsExactly("팬츠 네이비", "팬츠_블랙");
        assertThat(wishlistService.getItems(userId).items())
                .filteredOn(item -> item.id().equals(again.item().id()))
                .containsExactly(again.item());
    }

    @ParameterizedTest
    @CsvSource({
        "블루종 자켓, 블루/종 자켓",
        "그린란드 자켓, 그린/란드 자켓",
        "팬츠블랙, 팬츠/블랙",
    })
    @DisplayName("줄바꿈만 보고 색으로 짐작해 띄운 이름으로는 상품의 이름과 묶음 키를 바꾸지 않는다")
    void add_colorIsGuessedFromBreak_keepsName(String stored, String lines) {
        add(stored, T1);
        String key = jdbc.queryForObject("select price_group_key from products", String.class);

        WishlistAddResult again = add(lines.replace('/', '\n'), T2);

        assertThat(again.status()).isEqualTo(WishlistAddStatus.ALREADY_IN);
        assertThat(again.item().name()).isEqualTo(stored);
        assertThat(again.item().colorName()).isNull();
        assertThat(productNames()).containsExactly(stored);
        assertThat(jdbc.queryForObject("select price_group_key from products", String.class))
                .isEqualTo(key);
    }

    @Test
    @DisplayName("원문의 기호로 색이 갈린 이름이면 다른 자리에 줄바꿈이 있어도 바꾼다")
    void add_breakIsElsewhere_renamesProduct() {
        add("와이드 팬츠블랙", T1);

        assertThat(add("와이드\n팬츠_블랙", T2).item().colorName()).isEqualTo("블랙");
        assertThat(productNames()).containsExactly("와이드 팬츠_블랙");
    }

    @ParameterizedTest
    @CsvSource({"팬츠/블랙, 팬츠 블랙", "팬츠 블랙, 팬츠/블랙", "팬츠/블랙, 팬츠_블랙"})
    @DisplayName("짐작해 띄운 이름과 원문에서 갈린 이름이 함께 오면 원문에서 갈린 이름으로 바꾼다")
    void add_guessedAndWrittenColor_renamesByWritten(String first, String second) {
        add("팬츠블랙", T1);

        addAll(item(first.replace('/', '\n'), T2), item(second.replace('/', '\n'), T2));

        assertThat(productNames()).containsExactly(second.contains("/") ? first : second);
    }

    @Test
    @DisplayName("이름을 바꿀 상품이 200개여도 SQL은 세 번만 늘고, 다 바꾼 뒤에는 늘지 않는다")
    void add_200Renames_hasConstantStatements() {
        addAll(items(200, n -> "상품 " + n + "번블랙"));
        WishlistAddItemRequest[] same = items(200, n -> "상품 " + n + "번블랙");
        WishlistAddItemRequest[] colored = items(200, n -> "상품 " + n + "번_블랙");

        long unchanged = countStatements(createUser(), same);

        // 묶음 키를 바꾸고, 커밋 직전에 이름의 잠금을 얻어 바꾼다
        assertThat(countStatements(createUser(), colored)).isEqualTo(unchanged + 3);
        assertThat(count("products where name like '%번\\_블랙'")).isEqualTo(200);
        assertThat(countStatements(createUser(), colored)).isEqualTo(unchanged);
    }

    @Test
    @DisplayName("예시 조합의 상품명도 줄바꿈을 잇고 색 단어를 고친다")
    void sampleItem_nameWithBreak_isJoined() {
        assertThat(new SampleCombinationItemRequest("브랜드", "울 니트 챠\n골", null, 50_000, null).name())
                .isEqualTo("울 니트 챠콜");
    }

    @Test
    @DisplayName("브랜드와 회원이 고친 이름, 운영진이 등록한 이름의 줄바꿈은 공백이다")
    void otherTexts_breakIsSpace() {
        assertThat(item("니트", T1).brand()).isEqualTo("브랜드");
        assertThat(
                        new WishlistAddItemRequest(
                                        "브\n랜드", "니\n트", null, null, 1, null, T1, null, null)
                                .brand())
                .isEqualTo("브 랜드");
        assertThat(new WishlistUpdateRequest("니\n트", null, null, null, null).name())
                .isEqualTo("니 트");
        assertThat(
                        new AdminPriceRecordItemRequest(
                                        "브랜드", "니\n트", 50_000, null, LocalDate.of(2026, 12, 20))
                                .name())
                .isEqualTo("니 트");
    }

    private WishlistAddResult add(String name, Instant capturedAt) {
        return addAll(item(name, capturedAt)).getFirst();
    }

    private List<WishlistAddResult> addAll(WishlistAddItemRequest... items) {
        return wishlistService.add(userId, new WishlistAddRequest(List.of(items))).results();
    }

    private static WishlistAddItemRequest[] items(int count, IntFunction<String> name) {
        return IntStream.range(0, count)
                .mapToObj(n -> item(name.apply(n), T1))
                .toArray(WishlistAddItemRequest[]::new);
    }

    private static WishlistAddItemRequest item(String name, Instant capturedAt) {
        return item(name, 50_000, capturedAt);
    }

    private static WishlistAddItemRequest item(String name, int salePrice, Instant capturedAt) {
        return new WishlistAddItemRequest(
                "브랜드", name, null, null, salePrice, null, capturedAt, null, null);
    }

    private long countStatements(Long owner, WishlistAddItemRequest[] items) {
        Statistics statistics = entityManagerFactory.unwrap(SessionFactory.class).getStatistics();
        statistics.setStatisticsEnabled(true);
        statistics.clear();
        try {
            wishlistService.add(owner, new WishlistAddRequest(List.of(items)));
            return statistics.getPrepareStatementCount();
        } finally {
            statistics.setStatisticsEnabled(false);
        }
    }

    private Long createUser() {
        return jdbc.queryForObject(
                "insert into users (created_at, updated_at) values (now(), now()) returning id",
                Long.class);
    }

    private void insertProduct(String name) {
        jdbc.update(
                "insert into products (brand, name, created_at, updated_at)"
                        + " values ('브랜드', ?, now(), now())",
                name);
    }

    private List<String> productNames() {
        return jdbc.queryForList("select name from products order by id", String.class);
    }

    private Integer count(String table) {
        return jdbc.queryForObject("select count(*) from " + table, Integer.class);
    }
}
