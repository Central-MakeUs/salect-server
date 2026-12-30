package com.salect.wishlist.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import com.salect.product.dto.AdminPriceRecordItemRequest;
import com.salect.product.dto.AdminPriceRecordRequest;
import com.salect.product.service.AdminPriceRecordService;
import com.salect.support.MutableClock;
import com.salect.support.ServiceDbTest;
import com.salect.wishlist.domain.ProductCategory;
import com.salect.wishlist.dto.WishlistAddItemRequest;
import com.salect.wishlist.dto.WishlistAddRequest;
import com.salect.wishlist.dto.WishlistAddResult;
import com.salect.wishlist.dto.WishlistAddStatus;
import com.salect.wishlist.dto.WishlistItemResponse;
import com.salect.wishlist.dto.WishlistUpdateRequest;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;
import java.util.Random;
import java.util.stream.IntStream;
import org.assertj.core.groups.Tuple;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;

/** 다른 회원의 가격을 따라간 상품도 내가 본 가격으로 짝지어, 잘린 이름의 상품이 늘거나 빠지거나 덮이지 않는지 확인한다. */
@ServiceDbTest
@Import(WishlistServiceTest.Services.class)
class WishlistFollowedPairingTest {

    private static final String BLACK = "레더 자켓 블랙";
    private static final String NAVY = "레더 자켓 네이비";
    private static final String CUT = "레더 자...";
    private static final Instant NOW = Instant.parse("2026-12-23T03:00:00Z");
    private static final Instant FIVE_DAYS_AGO = NOW.minus(Duration.ofDays(5));

    @Autowired private WishlistService wishlistService;
    @Autowired private AdminPriceRecordService adminPriceRecordService;
    @Autowired private MutableClock clock;
    @Autowired private JdbcTemplate jdbc;

    private Long userId;
    private Long otherUserId;

    @BeforeEach
    void setUp() {
        clock.set(NOW);
        userId = createUser();
        otherUserId = createUser();
    }

    @Test
    @DisplayName("담은 상품이 다른 회원의 가격을 따라갔어도, 이어서 찍은 다른 가격의 상품이 덮지 않는다")
    void add_otherItemAfterFollowing_isNotOverwritten() {
        add(otherUserId, item(BLACK, 100_000, FIVE_DAYS_AGO));
        add(createUser(), item(BLACK, 90_000, ago(580)));
        add(userId, item(CUT, 100_000, ago(600)));

        WishlistAddResult second = add(userId, item(CUT, 50_000, ago(540))).getFirst();

        assertThat(second.status()).isEqualTo(WishlistAddStatus.ADDED);
        assertThat(myItems()).containsExactlyInAnyOrder(tuple(BLACK, 90_000), tuple(CUT, 50_000));
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    @DisplayName("다른 회원이 나중에 캡처했거나 운영진이 오늘 등록했어도, 이어서 찍은 다른 상품을 빠뜨리지 않는다")
    void add_otherItemBeforeFollowedTime_isAdded(boolean isAdmin) {
        add(otherUserId, item(BLACK, 100_000, FIVE_DAYS_AGO));
        add(userId, item(CUT, 100_000, ago(600)));
        if (isAdmin) {
            register(90_000);
        } else {
            add(createUser(), item(BLACK, 90_000, ago(60)));
        }

        WishlistAddResult second = add(userId, item(CUT, 50_000, ago(540))).getFirst();

        assertThat(second.status()).isEqualTo(WishlistAddStatus.ADDED);
        assertThat(myItems()).containsExactlyInAnyOrder(tuple(BLACK, 90_000), tuple(CUT, 50_000));
    }

    @Test
    @DisplayName("한 상품이 옆 상품과 같은 가격을 따라간 뒤에 같은 화면을 다시 보내도 상품이 늘지 않는다")
    void add_sameScreenAfterFollowing_addsNothing() {
        add(userId, item(BLACK, 159_000, ago(660)), item(NAVY, 139_000, ago(660)));
        WishlistAddItemRequest[] screen = {
            item(CUT, 159_000, ago(600)), item(CUT, 139_000, ago(600))
        };
        add(userId, screen);
        add(otherUserId, item(BLACK, 139_000, ago(60)));

        List<WishlistAddResult> again = add(userId, screen);

        assertThat(again)
                .extracting(WishlistAddResult::status)
                .containsOnly(WishlistAddStatus.ALREADY_IN);
        assertThat(again).extracting(result -> result.item().name()).containsExactly(BLACK, NAVY);
        assertThat(myItems())
                .containsExactlyInAnyOrder(tuple(BLACK, 139_000), tuple(NAVY, 139_000));
    }

    // 둘째 화면은 540초 전에 찍는다
    @ParameterizedTest
    @ValueSource(ints = {570, 60})
    @DisplayName("따라간 뒤에 이어서 찍은 화면을 보내면, 내가 본 가격의 상품은 이미 담긴 것이고 나머지는 새로 담는다")
    void add_nextScreenAfterFollowing_addsOnlyNewItem(int followedSecondsAgo) {
        add(otherUserId, item(BLACK, 159_000, FIVE_DAYS_AGO));
        add(userId, item(CUT, 159_000, ago(600)));
        add(otherUserId, item(BLACK, 139_000, ago(followedSecondsAgo)));

        List<WishlistAddResult> results =
                add(userId, item(CUT, 159_000, ago(540)), item(CUT, 120_000, ago(540)));

        assertThat(results)
                .extracting(WishlistAddResult::status, result -> result.item().name())
                .containsExactly(
                        tuple(WishlistAddStatus.ALREADY_IN, BLACK),
                        tuple(WishlistAddStatus.ADDED, CUT));
        assertThat(myItems()).hasSize(2).contains(tuple(CUT, 120_000));
    }

    @ParameterizedTest
    @ValueSource(ints = {570, 60})
    @DisplayName("따라간 뒤에 이어서 찍은 화면에 다른 상품만 있어도 새로 담는다")
    void add_onlyNewItemAfterFollowing_isAdded(int followedSecondsAgo) {
        add(otherUserId, item(BLACK, 159_000, FIVE_DAYS_AGO));
        add(userId, item(CUT, 159_000, ago(600)));
        add(otherUserId, item(BLACK, 139_000, ago(followedSecondsAgo)));

        WishlistAddResult result = add(userId, item(CUT, 120_000, ago(540))).getFirst();

        assertThat(result.status()).isEqualTo(WishlistAddStatus.ADDED);
        assertThat(myItems()).containsExactlyInAnyOrder(tuple(BLACK, 139_000), tuple(CUT, 120_000));
    }

    @Test
    @DisplayName("따라간 가격이 보이는 화면을 나중에 찍으면, 그 가격의 상품은 이미 담긴 것이고 새 상품만 담는다")
    void add_screenShowingFollowedPrice_addsOnlyNewItem() {
        add(otherUserId, item(BLACK, 159_000, FIVE_DAYS_AGO));
        add(userId, item(CUT, 159_000, ago(600)));
        add(otherUserId, item(BLACK, 139_000, ago(300)));

        List<WishlistAddResult> results =
                add(userId, item(CUT, 120_000, ago(60)), item(CUT, 139_000, ago(60)));

        assertThat(results)
                .extracting(WishlistAddResult::status, result -> result.item().name())
                .containsExactly(
                        tuple(WishlistAddStatus.ADDED, CUT),
                        tuple(WishlistAddStatus.ALREADY_IN, BLACK));
        assertThat(myItems()).containsExactlyInAnyOrder(tuple(BLACK, 139_000), tuple(CUT, 120_000));
    }

    @Test
    @DisplayName("이어서 찍은 화면에 내가 본 가격과 따라간 가격이 함께 있으면, 내가 본 가격의 상품이 이미 담긴 것이다")
    void add_nextScreenWithOwnAndFollowedPrice_prefersOwnPrice() {
        add(otherUserId, item(BLACK, 159_000, FIVE_DAYS_AGO));
        add(userId, item(CUT, 159_000, ago(600)));
        add(otherUserId, item(BLACK, 139_000, ago(570)));

        List<WishlistAddResult> results =
                add(userId, item(CUT, 139_000, ago(540)), item(CUT, 159_000, ago(540)));

        assertThat(results)
                .extracting(WishlistAddResult::status, result -> result.item().name())
                .containsExactly(
                        tuple(WishlistAddStatus.ADDED, CUT),
                        tuple(WishlistAddStatus.ALREADY_IN, BLACK));
    }

    @Test
    @DisplayName("확인을 기다리던 캡처를 따라간 뒤에 다시 보내면, 보통 가격이 바뀌었어도 확인 없이 기록하지 않는다")
    void add_waitingCaptureAgainAfterFollowing_isNotRecorded() {
        add(otherUserId, item(BLACK, 100_000, FIVE_DAYS_AGO));
        add(userId, item(BLACK, 40_000, ago(600)));
        add(otherUserId, item(BLACK, 70_000, ago(500)));
        add(createUser(), item(BLACK, 60_000, ago(400)));

        add(userId, item(BLACK, 40_000, ago(600)));

        assertThat(
                        jdbc.queryForList(
                                "select sale_price from price_records order by sale_price",
                                Integer.class))
                .containsExactly(60_000, 70_000, 100_000);
    }

    @Test
    @DisplayName("따라간 가격과 내가 본 가격이 같은 상품이 함께 있으면, 내가 본 가격의 상품과 먼저 짝짓는다")
    void add_followedAndOwnPriceAreSame_prefersOwnPrice() {
        add(userId, item(BLACK, 159_000, FIVE_DAYS_AGO));
        add(
                userId,
                new WishlistAddItemRequest(
                        "브랜드", NAVY, null, null, 139_000, 130_000, FIVE_DAYS_AGO, false, false));
        add(otherUserId, item(BLACK, 139_000, ago(300)));

        WishlistAddResult result = add(userId, item(CUT, 139_000, ago(60))).getFirst();

        assertThat(result.item().name()).isEqualTo(NAVY);
        assertThat(result.item().couponPrice()).isEqualTo(130_000);
        assertThat(count()).isEqualTo(2);
    }

    @Test
    @DisplayName("따라간 가격보다 먼저 찍은 새 캡처를 보내면, 보이는 가격은 그대로고 내가 본 가격과 분류만 바뀐다")
    void add_captureBeforeFollowedTime_updatesOnlyOwnPrice() {
        add(userId, item(BLACK, 159_000, ago(3000)));
        add(otherUserId, item(BLACK, 139_000, ago(60)));

        WishlistAddResult result =
                add(
                                userId,
                                new WishlistAddItemRequest(
                                        "브랜드",
                                        BLACK,
                                        ProductCategory.OUTER,
                                        "레더",
                                        150_000,
                                        null,
                                        ago(600),
                                        false,
                                        false))
                        .getFirst();

        assertThat(result.previousSalePrice()).isNull();
        assertThat(result.item().salePrice()).isEqualTo(139_000);
        assertThat(result.item().category()).isEqualTo(ProductCategory.OUTER);
        assertThat(result.item().priceChange().changedAt()).isEqualTo(ago(60));
        assertThat(ownPrices()).containsExactly(tuple(150_000, ago(600)));
        assertThat(wishlistService.getItems(userId).items()).containsExactly(result.item());

        // 내가 본 가격보다도 먼저 찍은 캡처는 아무것도 바꾸지 않는다
        add(userId, item(BLACK, 155_000, ago(1200)));
        assertThat(ownPrices()).containsExactly(tuple(150_000, ago(600)));
    }

    @Test
    @DisplayName("다시 따라가도 내가 본 가격은 그대로고, 다시 캡처하거나 가격을 고치면 비운다")
    void ownPrice_isKeptWhileFollowing() {
        add(userId, item(BLACK, 159_000, ago(3000)));
        add(otherUserId, item(BLACK, 150_000, ago(2000)));
        Long itemId = rename();
        assertThat(ownPrices()).containsExactly(tuple(159_000, ago(3000)));

        add(otherUserId, item(BLACK, 139_000, ago(1000)));
        rename();
        assertThat(ownPrices()).containsExactly(tuple(159_000, ago(3000)));

        add(userId, item(BLACK, 139_000, ago(900)));
        assertThat(ownPrices()).containsExactly(tuple(null, null));

        add(otherUserId, item(BLACK, 130_000, ago(800)));
        rename();
        assertThat(ownPrices()).containsExactly(tuple(139_000, ago(900)));
        wishlistService.update(
                userId, itemId, new WishlistUpdateRequest(null, 120_000, null, null, null));
        assertThat(ownPrices()).containsExactly(tuple(null, null));
    }

    @Test
    @DisplayName("어떤 화면을 섞어 보내도, 다른 회원의 더 나중 가격이 있을 때와 없을 때 담기는 상품과 내가 본 가격이 같다")
    void add_randomScreens_areSameWithOrWithoutOthersPrices() {
        add(otherUserId, item(BLACK, 40_000, FIVE_DAYS_AGO), item(NAVY, 40_000, FIVE_DAYS_AGO));
        String[] names = {CUT, CUT, CUT, "레더 자켓 블...", "레더 자켓...", BLACK, NAVY};
        Random random = new Random(7);
        for (int round = 0; round < 100; round++) {
            Long alone = createUser();
            Long following = createUser();
            for (int request = 0; request < 4; request++) {
                int start = 600 * (1 + random.nextInt(6));
                WishlistAddItemRequest[] items =
                        IntStream.range(0, 1 + random.nextInt(5))
                                .mapToObj(
                                        n ->
                                                item(
                                                        names[random.nextInt(names.length)],
                                                        10_000 * (3 + random.nextInt(4)),
                                                        ago(start + 240 * random.nextInt(4))))
                                .toArray(WishlistAddItemRequest[]::new);

                jdbc.update("delete from product_prices");
                List<WishlistAddResult> expected = add(alone, items);
                jdbc.update("delete from product_prices");
                jdbc.update(
                        "insert into product_prices"
                                + " select id, ?, now, now from products,"
                                + " (select cast(? as timestamptz) as now) t"
                                + " where name in (?, ?)",
                        10_000 * (3 + random.nextInt(4)),
                        NOW.toString(),
                        BLACK,
                        NAVY);
                List<WishlistAddResult> results = add(following, items);

                assertThat(results)
                        .as("%d번째 %s", round, Arrays.toString(items))
                        .extracting(WishlistAddResult::status, result -> result.item().name())
                        .containsExactlyElementsOf(
                                expected.stream()
                                        .map(r -> tuple(r.status(), r.item().name()))
                                        .toList());
                assertThat(seenPrices(following)).isEqualTo(seenPrices(alone));
            }
        }
    }

    @Test
    @DisplayName("이번 요청에서 새로 담은 상품이 같은 요청에 또 있으면 이전 판매가를 주지 않는다")
    void add_newItemTwice_hasNoPreviousPrice() {
        List<WishlistAddResult> results =
                add(userId, item(BLACK, 159_000, ago(3000)), item(BLACK, 150_000, ago(2000)));

        assertThat(results)
                .extracting(WishlistAddResult::status, WishlistAddResult::previousSalePrice)
                .containsExactly(
                        tuple(WishlistAddStatus.ADDED, null),
                        tuple(WishlistAddStatus.ALREADY_IN, null));
    }

    @Test
    @DisplayName("어느 상품인지 모르는 결과는, 후보로 준 상품이 다른 회원의 가격을 따라가도 이전 판매가가 없다")
    void add_unknownItem_hasNoPreviousPrice() {
        add(userId, item(BLACK, 100_000, FIVE_DAYS_AGO), item(NAVY, 200_000, FIVE_DAYS_AGO));
        add(otherUserId, item(BLACK, 100_000, ago(60)));

        WishlistAddResult unknown =
                add(userId, item(BLACK, 90_000, ago(9000)), item(CUT, 150_000, ago(3000))).get(1);

        assertThat(unknown.status()).isEqualTo(WishlistAddStatus.ALREADY_IN);
        assertThat(unknown.item().name()).isEqualTo(BLACK);
        assertThat(unknown.previousSalePrice()).isNull();
        assertThat(count()).isEqualTo(2);
    }

    private void register(int salePrice) {
        adminPriceRecordService.register(
                new AdminPriceRecordRequest(
                        List.of(
                                new AdminPriceRecordItemRequest(
                                        "브랜드",
                                        BLACK,
                                        salePrice,
                                        null,
                                        LocalDate.parse("2026-12-23")))));
    }

    /** 가격을 건드리지 않는 수정으로, 따라간 가격을 저장하게 한다. */
    private Long rename() {
        Long itemId = wishlistService.getItems(userId).items().getFirst().id();
        return wishlistService
                .update(userId, itemId, new WishlistUpdateRequest("내 자켓", null, null, null, null))
                .id();
    }

    private List<Tuple> myItems() {
        return wishlistService.getItems(userId).items().stream()
                .map((WishlistItemResponse item) -> tuple(item.name(), item.salePrice()))
                .toList();
    }

    private List<Tuple> ownPrices() {
        return jdbc.query(
                "select own_price, own_priced_at from wishlist_items where user_id = ?",
                (row, n) ->
                        tuple(
                                row.getObject("own_price"),
                                row.getTimestamp("own_priced_at") == null
                                        ? null
                                        : row.getTimestamp("own_priced_at").toInstant()),
                userId);
    }

    /** 담은 순서대로, 상품 이름과 내가 마지막으로 본 가격과 시각. */
    private List<String> seenPrices(Long owner) {
        return jdbc.queryForList(
                "select concat_ws(' ', p.name, i.truncated_name,"
                        + " coalesce(i.own_price, i.sale_price),"
                        + " coalesce(i.own_priced_at, i.priced_at)) from wishlist_items i"
                        + " join products p on p.id = i.product_id where i.user_id = ?"
                        + " order by i.id",
                String.class,
                owner);
    }

    private Integer count() {
        return jdbc.queryForObject(
                "select count(*) from wishlist_items where user_id = ?", Integer.class, userId);
    }

    private List<WishlistAddResult> add(Long owner, WishlistAddItemRequest... items) {
        return wishlistService.add(owner, new WishlistAddRequest(List.of(items))).results();
    }

    private static Instant ago(int seconds) {
        return NOW.minusSeconds(seconds);
    }

    private static WishlistAddItemRequest item(String name, int salePrice, Instant capturedAt) {
        return new WishlistAddItemRequest(
                "브랜드", name, null, null, salePrice, null, capturedAt, false, false);
    }

    private Long createUser() {
        return jdbc.queryForObject(
                "insert into users (created_at, updated_at) values (now(), now()) returning id",
                Long.class);
    }
}
