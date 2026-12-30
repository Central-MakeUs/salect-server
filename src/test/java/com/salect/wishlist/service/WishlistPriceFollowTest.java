package com.salect.wishlist.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import com.salect.product.dto.AdminPriceRecordItemRequest;
import com.salect.product.dto.AdminPriceRecordRequest;
import com.salect.product.service.AdminPriceRecordService;
import com.salect.support.MutableClock;
import com.salect.support.ServiceDbTest;
import com.salect.wishlist.dto.PriceChangeResponse;
import com.salect.wishlist.dto.WishlistAddItemRequest;
import com.salect.wishlist.dto.WishlistAddRequest;
import com.salect.wishlist.dto.WishlistAddResult;
import com.salect.wishlist.dto.WishlistAddStatus;
import com.salect.wishlist.dto.WishlistItemResponse;
import com.salect.wishlist.dto.WishlistPriceRecordsResponse;
import com.salect.wishlist.dto.WishlistUpdateRequest;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import org.assertj.core.groups.Tuple;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;

/** 다른 회원의 캡처나 운영진 등록으로 바뀐 가격을 내 위시리스트가 따라가는 규칙을 실제 PostgreSQL에서 확인한다. */
@ServiceDbTest
@Import(WishlistServiceTest.Services.class)
class WishlistPriceFollowTest {

    private static final String NAME = "니트";
    private static final Instant ADDED_AT = Instant.parse("2026-12-20T01:00:00Z");
    private static final Instant FIRST = Instant.parse("2026-12-21T01:00:00Z");
    private static final Instant SECOND = Instant.parse("2026-12-22T01:00:00Z");
    private static final Instant NOW = Instant.parse("2026-12-23T03:00:00Z");

    @Autowired private WishlistService wishlistService;
    @Autowired private WishlistPriceRecordService priceRecordService;
    @Autowired private AdminPriceRecordService adminPriceRecordService;
    @Autowired private MutableClock clock;
    @Autowired private JdbcTemplate jdbc;

    private Long userId;
    private Long otherUserId;
    private Long thirdUserId;

    @BeforeEach
    void setUp() {
        clock.set(NOW);
        userId = createUser();
        otherUserId = createUser();
        thirdUserId = createUser();
    }

    @Test
    @DisplayName("다른 회원들이 차례로 캡처하면 마지막 가격으로 바뀌고, 담았을 때 가격과의 차이를 준다")
    void getItems_capturedByOthers_followsLatestPrice() {
        add(userId, item(159_000, 150_000, ADDED_AT));
        add(otherUserId, item(150_000, FIRST));
        add(thirdUserId, item(139_000, SECOND));

        WishlistItemResponse item = myItem();

        assertThat(item.salePrice()).isEqualTo(139_000);
        assertThat(item.couponPrice()).isNull();
        assertThat(item.expectedPrice()).isEqualTo(139_000);
        assertThat(item.addedAt()).isEqualTo(ADDED_AT);
        assertThat(item.priceChange()).isEqualTo(new PriceChangeResponse(159_000, -20_000, SECOND));
    }

    @Test
    @DisplayName("오른 가격도 따라가고 변화는 양수다")
    void getItems_raisedByOther_hasPositiveChange() {
        add(userId, item(100_000, ADDED_AT));
        add(otherUserId, item(120_000, FIRST));

        assertThat(myItem().priceChange())
                .isEqualTo(new PriceChangeResponse(100_000, 20_000, FIRST));
    }

    @Test
    @DisplayName("담았을 때 가격으로 되돌아오면 변화가 없다")
    void getItems_backToAddedPrice_hasNoChange() {
        add(userId, item(100_000, ADDED_AT));
        add(otherUserId, item(90_000, FIRST));
        rename();
        add(thirdUserId, item(100_000, SECOND));

        assertThat(myItem().salePrice()).isEqualTo(100_000);
        assertThat(myItem().priceChange()).isNull();
    }

    @Test
    @DisplayName("다른 회원이 같은 가격을 캡처하면 내 쿠폰가가 그대로 남고, 가격이 바뀐 시각도 그대로다")
    void getItems_samePriceByOther_changesNothing() {
        add(userId, item(100_000, 95_000, ADDED_AT));
        add(otherUserId, item(100_000, FIRST));

        assertThat(myItem().couponPrice()).isEqualTo(95_000);
        assertThat(myItem().priceChange()).isNull();
        assertThat(productPrices()).containsExactly(tuple(100_000, FIRST, ADDED_AT));
    }

    @Test
    @DisplayName("바뀐 가격이 계속 캡처돼도 changedAt은 처음 바뀐 시각이고, 정확히 7일까지만 변화를 준다")
    void getItems_changedSevenDaysAgo_isLastShown() {
        add(userId, item(100_000, ADDED_AT));
        add(otherUserId, item(90_000, FIRST));
        add(thirdUserId, item(90_000, SECOND));
        PriceChangeResponse change = new PriceChangeResponse(100_000, -10_000, FIRST);
        assertThat(myItem().priceChange()).isEqualTo(change);

        clock.set(FIRST.plus(Duration.ofDays(7)));
        assertThat(myItem().priceChange()).isEqualTo(change);

        clock.set(FIRST.plus(Duration.ofDays(7)).plusMillis(1));
        assertThat(myItem().priceChange()).isNull();
        assertThat(myItem().salePrice()).isEqualTo(90_000);
    }

    @Test
    @DisplayName("이미 그 가격이던 상품을 뒤늦게 다른 가격으로 담았으면, 바뀐 시각은 내가 그 가격을 본 때다")
    void getItems_changedBeforeMyCapture_usesMyCaptureTime() {
        add(otherUserId, item(90_000, ADDED_AT));
        add(userId, edited(100_000, FIRST));
        add(thirdUserId, item(90_000, SECOND));

        assertThat(myItem().priceChange())
                .isEqualTo(new PriceChangeResponse(100_000, -10_000, FIRST));
    }

    @ParameterizedTest
    @CsvSource({"-1, 100000", "0, 100000", "1, 90000"})
    @DisplayName("내 가격보다 나중에 본 가격만 따라간다. 같은 시각이면 바꾸지 않는다")
    void getItems_otherCapture_mustBeLater(int secondsAfterMine, int expected) {
        add(userId, item(100_000, FIRST));
        add(otherUserId, item(90_000, FIRST.plusSeconds(secondsAfterMine)));

        assertThat(myItem().salePrice()).isEqualTo(expected);
    }

    @Test
    @DisplayName("늦게 도착한 옛 캡처는 다른 회원의 가격을 바꾸지 않는다")
    void add_olderCaptureArrivesLate_isIgnored() {
        add(userId, item(159_000, ADDED_AT));
        add(otherUserId, item(139_000, SECOND));
        add(thirdUserId, item(150_000, FIRST));

        assertThat(myItem().salePrice()).isEqualTo(139_000);
        assertThat(productPrices()).containsExactly(tuple(139_000, SECOND, SECOND));
    }

    @Test
    @DisplayName("한 요청에 같은 상품이 여럿이면 가장 나중에 찍은 가격 하나만 쓴다")
    void add_sameProductTwice_usesLatestCapture() {
        add(userId, item(159_000, ADDED_AT));
        add(otherUserId, item(139_000, SECOND), item(150_000, FIRST));

        assertThat(myItem().salePrice()).isEqualTo(139_000);
        assertThat(productPrices()).containsExactly(tuple(139_000, SECOND, SECOND));
    }

    @Test
    @DisplayName("한 요청의 같은 시각 캡처가 가격이 다르면 담긴 가격과 같게 먼저 보낸 것을 쓴다")
    void add_sameProductSameTime_usesFirst() {
        add(userId, item(139_000, FIRST), item(150_000, FIRST));

        assertThat(myItem().salePrice()).isEqualTo(139_000);
        assertThat(productPrices()).containsExactly(tuple(139_000, FIRST, FIRST));
    }

    static Stream<WishlistAddItemRequest> unrecordedCaptures() {
        return Stream.of(
                edited(90_000, SECOND),
                item(90_000, null),
                new WishlistAddItemRequest(
                        "브랜드", NAME, null, null, 90_000, null, SECOND, true, false),
                // 보통 가격(100,000원)의 절반 이하라 확인을 기다린다
                item(50_000, SECOND),
                named("니...", 90_000, SECOND));
    }

    @ParameterizedTest
    @MethodSource("unrecordedCaptures")
    @DisplayName("공용 기록에 넣지 않는 캡처는 다른 회원의 가격을 바꾸지 않는다")
    void add_unrecordedCapture_isNotFollowed(WishlistAddItemRequest capture) {
        add(userId, item(100_000, ADDED_AT));

        add(otherUserId, capture);

        assertThat(myItem().salePrice()).isEqualTo(100_000);
        assertThat(productPrices()).containsExactly(tuple(100_000, ADDED_AT, ADDED_AT));
    }

    @Test
    @DisplayName("찍은 지 7일이 넘은 캡처와 데모 회원의 캡처는 다른 회원의 가격을 바꾸지 않는다")
    void add_tooOldOrDemo_isNotFollowed() {
        add(userId, item(100_000, ADDED_AT));
        Long demoUserId =
                jdbc.queryForObject(
                        "insert into users (is_demo, created_at, updated_at)"
                                + " values (true, now(), now()) returning id",
                        Long.class);

        add(demoUserId, item(90_000, FIRST));
        clock.set(SECOND.plus(Duration.ofDays(7)).plusSeconds(1));
        add(otherUserId, item(80_000, SECOND));

        assertThat(myItem().salePrice()).isEqualTo(100_000);
    }

    @Test
    @DisplayName("데모 회원의 위시리스트도 다른 회원의 가격을 따라간다")
    void getItems_demoUser_follows() {
        jdbc.update("update users set is_demo = true where id = ?", userId);
        add(userId, item(100_000, ADDED_AT));

        add(otherUserId, item(90_000, FIRST));

        assertThat(myItem().salePrice()).isEqualTo(90_000);
    }

    @Test
    @DisplayName("색만 다른 상품의 가격은 따라가지 않는다")
    void getItems_otherColor_isNotFollowed() {
        add(userId, named("니트 블랙", 100_000, ADDED_AT));
        add(otherUserId, named("니트 네이비", 90_000, FIRST));

        assertThat(myItem().salePrice()).isEqualTo(100_000);
        assertThat(myItem().priceChange()).isNull();
    }

    @Test
    @DisplayName("고친 가격은 바뀌지 않고, 다시 캡처하면 처음 담은 가격과 견주며 다시 따라간다")
    void getItems_editedPrice_isKeptUntilRecapture() {
        add(userId, item(159_000, ADDED_AT));
        clock.set(FIRST);
        updatePrice(145_000);
        clock.set(NOW);
        add(otherUserId, item(139_000, SECOND));
        assertThat(myItem().salePrice()).isEqualTo(145_000);
        assertThat(myItem().priceChange()).isNull();

        Instant recapturedAt = SECOND.plusSeconds(60);
        add(userId, item(145_000, recapturedAt));
        assertThat(myItem().priceChange())
                .isEqualTo(new PriceChangeResponse(159_000, -14_000, recapturedAt));

        add(otherUserId, item(135_000, recapturedAt.plusSeconds(60)));
        assertThat(myItem().priceChange())
                .isEqualTo(new PriceChangeResponse(159_000, -24_000, recapturedAt.plusSeconds(60)));
    }

    @Test
    @DisplayName("따라간 가격과 같은 값을 보내면 고친 것이 아니라서 계속 따라간다")
    void update_sameAsFollowedPrice_isNotEdit() {
        add(userId, item(159_000, ADDED_AT));
        add(otherUserId, item(150_000, FIRST));

        WishlistItemResponse updated = updatePrice(150_000);

        assertThat(updated.priceChange())
                .isEqualTo(new PriceChangeResponse(159_000, -9_000, FIRST));
        add(thirdUserId, item(139_000, SECOND));
        assertThat(myItem().salePrice()).isEqualTo(139_000);
    }

    @Test
    @DisplayName("직접 입력해 담은 가격은 바뀌지 않고, 처음 캡처한 가격부터 변화를 견준다")
    void getItems_manualInput_isKeptUntilRecapture() {
        add(
                userId,
                new WishlistAddItemRequest(
                        "브랜드", NAME, null, null, 159_000, null, ADDED_AT, true, false));
        add(otherUserId, item(150_000, FIRST));
        assertThat(myItem().salePrice()).isEqualTo(159_000);
        assertThat(myItem().priceChange()).isNull();

        add(userId, item(145_000, SECOND));
        assertThat(myItem().salePrice()).isEqualTo(145_000);
        assertThat(myItem().priceChange()).isNull();

        add(otherUserId, item(139_000, SECOND.plusSeconds(60)));
        assertThat(myItem().priceChange())
                .isEqualTo(new PriceChangeResponse(145_000, -6_000, SECOND.plusSeconds(60)));
    }

    @Test
    @DisplayName("담긴 상품에 직접 입력한 가격을 다시 보내면 고친 가격이 되어 따라가지 않는다")
    void add_manualInputForExisting_isEdited() {
        add(userId, item(159_000, ADDED_AT));
        add(
                userId,
                new WishlistAddItemRequest(
                        "브랜드", NAME, null, null, 145_000, null, FIRST, true, false));
        add(otherUserId, item(139_000, SECOND));

        assertThat(myItem().salePrice()).isEqualTo(145_000);
        assertThat(myItem().priceChange()).isNull();
    }

    @Test
    @DisplayName("내가 다시 캡처해 바뀐 가격도 변화로 주고, 확인을 기다리는 동안은 null이다")
    void add_recapture_hasChangeUnlessWaiting() {
        add(userId, item(100_000, ADDED_AT));

        assertThat(add(userId, item(90_000, FIRST)).getFirst().item().priceChange())
                .isEqualTo(new PriceChangeResponse(100_000, -10_000, FIRST));

        WishlistItemResponse waiting = add(userId, item(40_000, SECOND)).getFirst().item();
        assertThat(waiting.priceCheck()).isNotNull();
        assertThat(waiting.priceChange()).isNull();
        assertThat(wishlistService.confirmPrice(userId, waiting.id(), 40_000).priceChange())
                .isEqualTo(new PriceChangeResponse(100_000, -60_000, SECOND));
    }

    @Test
    @DisplayName("이미 가격이 바뀐 채 옮겨 온 상품은 바뀌기 전 가격과 견준다")
    void getItems_noAddedPrice_usesPriceBeforeChange() {
        add(userId, item(159_000, ADDED_AT));
        jdbc.update("update wishlist_items set added_price = null");
        assertThat(myItem().priceChange()).isNull();

        add(otherUserId, item(150_000, FIRST));

        assertThat(myItem().priceChange())
                .isEqualTo(new PriceChangeResponse(159_000, -9_000, FIRST));
        add(userId, item(140_000, SECOND));
        assertThat(myItem().priceChange())
                .isEqualTo(new PriceChangeResponse(159_000, -19_000, SECOND));
    }

    @Test
    @DisplayName("확인하지 않은 가격으로 담은 상품이 다른 가격을 따라가면, 그 가격부터 변화를 견준다")
    void getItems_unconfirmedThenFollowed_startsFromFollowedPrice() {
        addWaiting(ADDED_AT);
        add(otherUserId, item(159_000, FIRST));
        assertThat(myItem().salePrice()).isEqualTo(159_000);
        assertThat(myItem().priceChange()).isNull();
        rename();

        add(thirdUserId, item(139_000, SECOND));

        assertThat(myItem().priceChange())
                .isEqualTo(new PriceChangeResponse(159_000, -20_000, SECOND));
    }

    @Test
    @DisplayName("확인하지 않은 가격을 고친 뒤 다시 캡처하면, 고친 가격도 확인 전 가격도 아닌 새로 캡처한 가격부터 견준다")
    void add_unconfirmedEditedThenRecaptured_startsFromRecapture() {
        addWaiting(ADDED_AT);
        updatePrice(150_000);
        clock.advance(Duration.ofMinutes(2));
        Instant recapturedAt = NOW.plusSeconds(60);

        add(userId, item(159_000, recapturedAt));

        assertThat(myItem().salePrice()).isEqualTo(159_000);
        assertThat(myItem().priceChange()).isNull();
        assertThat(addedPrice()).isEqualTo(159_000);
    }

    @Test
    @DisplayName("확인하지 않은 채 다시 캡처하면 확인이 필요 없는 첫 가격부터 견준다")
    void add_unconfirmedThenRecaptured_startsFromFirstOrdinaryPrice() {
        addWaiting(ADDED_AT);
        jdbc.update("update wishlist_items set added_price = null");
        jdbc.update("delete from product_prices");

        add(userId, item(1_600, FIRST));
        assertThat(myItem().priceCheck()).isNotNull();
        assertThat(addedPrice()).isNull();

        add(userId, item(159_000, SECOND));
        assertThat(myItem().priceChange()).isNull();
        assertThat(addedPrice()).isEqualTo(159_000);
    }

    @ParameterizedTest
    @CsvSource({"false, false", "true, false", "false, true"})
    @DisplayName("[맞아요]로 확인하면 공용 기록에 넣지 않는 캡처나 데모 회원이어도 그 가격부터 변화를 견준다")
    void confirmPrice_firstPrice_becomesAddedPrice(boolean isDemo, boolean isEdited) {
        jdbc.update("update users set is_demo = ? where id = ?", isDemo, userId);
        add(otherUserId, item(100_000, ADDED_AT.minusSeconds(60)));
        Long itemId =
                add(userId, isEdited ? edited(40_000, ADDED_AT) : item(40_000, ADDED_AT))
                        .getFirst()
                        .item()
                        .id();
        assertThat(addedPrice()).isEqualTo(100_000);

        wishlistService.confirmPrice(userId, itemId, 40_000);

        assertThat(addedPrice()).isEqualTo(40_000);
        add(otherUserId, item(90_000, FIRST));
        assertThat(myItem().priceChange())
                .isEqualTo(new PriceChangeResponse(40_000, 50_000, FIRST));
    }

    @Test
    @DisplayName("이미 가격이 바뀐 채 옮겨 온 상품은 확인이 필요한 캡처로 바뀌어도 바뀌기 전 가격과 견준다")
    void confirmPrice_noAddedPriceButOrdinary_usesPriceBeforeChange() {
        Long itemId = add(userId, item(100_000, ADDED_AT)).getFirst().item().id();
        jdbc.update("update wishlist_items set added_price = null");

        add(userId, item(40_000, FIRST));
        wishlistService.confirmPrice(userId, itemId, 40_000);

        assertThat(myItem().priceChange())
                .isEqualTo(new PriceChangeResponse(100_000, -60_000, FIRST));
    }

    @Test
    @DisplayName("운영진이 지난 날 가격을 정정하면, 옛 가격을 이미 따라가 저장한 회원도 정정한 가격으로 바뀐다")
    void register_pastDayCorrected_isFollowedAgain() {
        add(userId, item(159_000, ADDED_AT));
        register(150_000, "2026-12-21");
        assertThat(rename().salePrice()).isEqualTo(150_000);

        register(139_000, "2026-12-21");

        assertThat(myItem().priceChange())
                .isEqualTo(
                        new PriceChangeResponse(
                                159_000, -20_000, Instant.parse("2026-12-20T15:00:00Z")));
    }

    @Test
    @DisplayName("[맞아요]로 한 번만 확인한 가격은 따라가지 않고, 다른 날 비슷한 가격을 또 확인하면 따라간다")
    void confirmPrice_onTwoDays_isFollowed() {
        add(userId, item(100_000, ADDED_AT));

        confirm(otherUserId, NAME, 40_000, FIRST);
        assertThat(myItem().salePrice()).isEqualTo(100_000);

        confirm(thirdUserId, NAME, 42_000, SECOND);
        assertThat(myItem().priceChange())
                .isEqualTo(new PriceChangeResponse(100_000, -58_000, SECOND));
    }

    @ParameterizedTest
    @CsvSource({
        // 높은 쪽의 정확히 10%까지
        "36000, 2026-12-22T01:00:00Z, 36000",
        "35999, 2026-12-22T01:00:00Z, 100000",
        // 한국 날짜가 같으면 다른 날이 아니다
        "40000, 2026-12-21T14:59:59Z, 100000",
        "40000, 2026-12-21T15:00:00Z, 40000"
    })
    @DisplayName("확인한 가격은 한국 날짜가 다르고 10% 이내인 확인이 또 있을 때만 따라간다")
    void confirmPrice_boundaries(int salePrice, Instant capturedAt, int expected) {
        add(userId, item(100_000, ADDED_AT));
        confirm(otherUserId, NAME, 40_000, FIRST);

        confirm(thirdUserId, NAME, salePrice, capturedAt);

        assertThat(myItem().salePrice()).isEqualTo(expected);
    }

    @ParameterizedTest
    @CsvSource({"2026-06-26, 40000", "2026-06-25, 100000"})
    @DisplayName("비슷한 가격의 확인은 보통 가격처럼 최근 180일 것만 센다")
    void confirmPrice_otherConfirmation_mustBeWithin180Days(String day, int expected) {
        add(userId, item(100_000, ADDED_AT));
        jdbc.update(
                "insert into price_records (id, product_id, sale_price, source, captured_on)"
                        + " select gen_random_uuid(), id, 40000, 'USER_CONFIRMED',"
                        + " cast(? as date) from products",
                day);

        confirm(otherUserId, NAME, 40_000, FIRST);

        assertThat(myItem().salePrice()).isEqualTo(expected);
    }

    @Test
    @DisplayName("색만 다른 상품의 확인도 세지만, 가격은 확인한 상품에만 반영한다")
    void confirmPrice_otherColorConfirmed_changesOnlyConfirmedProduct() {
        add(userId, named("니트 블랙", 100_000, ADDED_AT), named("니트 네이비", 100_000, ADDED_AT));
        confirm(otherUserId, "니트 네이비", 40_000, FIRST);

        confirm(thirdUserId, "니트 블랙", 40_000, SECOND);

        assertThat(wishlistService.getItems(userId).items())
                .extracting(WishlistItemResponse::name, WishlistItemResponse::salePrice)
                .containsExactlyInAnyOrder(tuple("니트 블랙", 40_000), tuple("니트 네이비", 100_000));
    }

    @Test
    @DisplayName("확인을 기다리던 가격은 더 나중 가격을 따라가면 풀리고, 그 뒤의 [맞아요]는 기록하지 않는다")
    void confirmPrice_afterFollowing_recordsNothing() {
        add(otherUserId, item(100_000, ADDED_AT));
        Long itemId = add(userId, item(40_000, FIRST)).getFirst().item().id();
        assertThat(myItem().priceCheck()).isNotNull();
        add(otherUserId, item(95_000, SECOND));

        assertThat(myItem().salePrice()).isEqualTo(95_000);
        assertThat(myItem().priceCheck()).isNull();
        WishlistItemResponse confirmed = wishlistService.confirmPrice(userId, itemId, 40_000);

        assertThat(confirmed.salePrice()).isEqualTo(95_000);
        assertThat(count("price_records where source = 'USER_CONFIRMED'")).isZero();
    }

    @Test
    @DisplayName("조회와 가격 기록 조회는 따라간 가격을 보여 주기만 하고 아무 행도 바꾸지 않는다")
    void getItems_following_writesNothing() {
        Long itemId = add(userId, item(159_000, ADDED_AT)).getFirst().item().id();
        add(otherUserId, item(139_000, FIRST));
        List<Map<String, Object>> before = jdbc.queryForList("select * from wishlist_items");
        List<Map<String, Object>> pricesBefore = jdbc.queryForList("select * from product_prices");

        assertThat(myItem().salePrice()).isEqualTo(139_000);
        priceRecordService.getPriceRecords(userId, itemId);

        assertThat(jdbc.queryForList("select * from wishlist_items")).isEqualTo(before);
        assertThat(jdbc.queryForList("select * from product_prices")).isEqualTo(pricesBefore);
    }

    @Test
    @DisplayName("다른 값을 고치면 따라간 가격이 함께 저장된다")
    void update_following_isSaved() {
        add(userId, item(159_000, 150_000, ADDED_AT));
        add(otherUserId, item(139_000, FIRST));

        assertThat(rename().salePrice()).isEqualTo(139_000);

        assertThat(
                        jdbc.queryForObject(
                                "select concat_ws(' ', price_source, sale_price,"
                                        + " coalesce(coupon_price::text, 'null'), added_price,"
                                        + " priced_at = price_changed_at)"
                                        + " from wishlist_items where user_id = ?",
                                String.class,
                                userId))
                .isEqualTo("FOLLOWED 139000 null 159000 t");
    }

    @Test
    @DisplayName("다시 캡처하면 따라간 가격과 견줘 이전 판매가를 주고, 변화는 담았을 때 가격과 견준다")
    void add_recaptureAfterFollowing_comparesWithFollowedPrice() {
        add(userId, item(159_000, ADDED_AT));
        add(otherUserId, item(150_000, FIRST));

        WishlistAddResult result = add(userId, item(139_000, SECOND)).getFirst();

        assertThat(result.status()).isEqualTo(WishlistAddStatus.ALREADY_IN);
        assertThat(result.previousSalePrice()).isEqualTo(150_000);
        assertThat(result.item().priceChange())
                .isEqualTo(new PriceChangeResponse(159_000, -20_000, SECOND));
    }

    @Test
    @DisplayName("따라간 가격을 그대로 다시 캡처하면 바뀐 시각은 그대로고 내 캡처의 쿠폰가가 들어간다")
    void add_recaptureSameAsFollowed_keepsChangedAt() {
        add(userId, item(159_000, ADDED_AT));
        add(otherUserId, item(139_000, FIRST));

        WishlistAddResult result = add(userId, item(139_000, 130_000, SECOND)).getFirst();

        assertThat(result.previousSalePrice()).isNull();
        assertThat(result.item().couponPrice()).isEqualTo(130_000);
        assertThat(result.item().priceChange())
                .isEqualTo(new PriceChangeResponse(159_000, -20_000, FIRST));
    }

    @Test
    @DisplayName("따라간 가격보다 먼저 찍은 내 캡처는 가격을 되돌리지 않는다")
    void add_olderThanFollowed_isIgnored() {
        add(userId, item(159_000, ADDED_AT));
        add(otherUserId, item(139_000, SECOND));

        WishlistAddResult result = add(userId, item(150_000, FIRST)).getFirst();

        assertThat(result.previousSalePrice()).isNull();
        assertThat(result.item().salePrice()).isEqualTo(139_000);
        assertThat(myItem()).isEqualTo(result.item());
    }

    @Test
    @DisplayName("따라간 가격의 시각은 내가 찍은 시각이 아니므로, 직후에 찍은 잘린 이름을 이어 찍은 다른 상품으로 보지 않는다")
    void add_truncatedJustAfterFollowed_isSameItem() {
        add(userId, named("레더 자켓 블랙", 159_000, ADDED_AT));
        add(otherUserId, named("레더 자켓 블랙", 150_000, FIRST));

        WishlistAddResult result =
                add(userId, named("레더 자...", 139_000, FIRST.plusSeconds(60))).getFirst();

        assertThat(result.status()).isEqualTo(WishlistAddStatus.ALREADY_IN);
        assertThat(result.previousSalePrice()).isEqualTo(150_000);
        assertThat(count("wishlist_items where user_id = " + userId)).isEqualTo(1);
        assertThat(count("products")).isEqualTo(1);
    }

    @Test
    @DisplayName("담은 날에 여러 가격이 기록돼도, 따라간 뒤에는 처음 담은 가격의 기록에만 담은 날을 표시한다")
    void getPriceRecords_followedOnAddedDay_marksAddedPrice() {
        Long itemId = add(userId, item(159_000, ADDED_AT)).getFirst().item().id();
        add(otherUserId, item(150_000, ADDED_AT.plusSeconds(60)));

        assertThat(addedDays(itemId)).containsExactly(tuple(150_000, false), tuple(159_000, true));
    }

    @Test
    @DisplayName("내 가격이 기록되지 않았어도 담은 날 같은 가격의 기록에 붙인 표시는 따라간 뒤에도 남는다")
    void getPriceRecords_unrecordedThenFollowed_keepsAddedDay() {
        add(otherUserId, item(159_000, ADDED_AT));
        Long itemId = add(userId, edited(159_000, ADDED_AT)).getFirst().item().id();
        assertThat(addedDays(itemId)).containsExactly(tuple(159_000, true));

        add(thirdUserId, item(150_000, ADDED_AT.plusSeconds(60)));

        assertThat(addedDays(itemId)).containsExactly(tuple(150_000, false), tuple(159_000, true));
    }

    @Test
    @DisplayName("가격 기록 조회도 따라간 가격으로 비교한다")
    void getPriceRecords_comparesFollowedPrice() {
        Long itemId = add(userId, item(100_000, ADDED_AT)).getFirst().item().id();
        add(otherUserId, item(90_000, FIRST));

        WishlistPriceRecordsResponse response = priceRecordService.getPriceRecords(userId, itemId);

        assertThat(response.lowestPrice()).isEqualTo(100_000);
        assertThat(response.discountRate()).isEqualTo(10);
    }

    @Test
    @DisplayName("운영진이 오늘 관측한 가격은 처음 등록한 시각의 가격으로 보고, 고치면 고친 가격을 따라간다")
    void register_today_isFollowed() {
        add(userId, item(159_000, NOW.minusSeconds(60)));

        register(150_000, "2026-12-23");
        clock.advance(Duration.ofMinutes(1));
        register(139_000, "2026-12-23");

        assertThat(myItem().priceChange())
                .isEqualTo(new PriceChangeResponse(159_000, -20_000, NOW));
    }

    @ParameterizedTest
    @CsvSource({
        // 12월 21일 0시(한국)는 12월 20일 15시(UTC)다
        "2026-12-20T14:59:59Z, 139000",
        "2026-12-20T15:00:00Z, 159000"
    })
    @DisplayName("운영진이 지난 날 관측한 가격은 그날 0시(한국)의 가격으로 본다")
    void register_pastDay_isStartOfKoreanDay(Instant myCapturedAt, int expected) {
        add(userId, item(159_000, myCapturedAt));

        register(139_000, "2026-12-21");

        assertThat(myItem().salePrice()).isEqualTo(expected);
    }

    private void register(int salePrice, String observedOn) {
        adminPriceRecordService.register(
                new AdminPriceRecordRequest(
                        List.of(
                                new AdminPriceRecordItemRequest(
                                        "브랜드",
                                        NAME,
                                        salePrice,
                                        null,
                                        LocalDate.parse(observedOn)))));
    }

    /** 보통 가격과 크게 달라 확인을 기다리는 가격을 담고 [맞아요]를 누른다. */
    private void confirm(Long owner, String name, int salePrice, Instant capturedAt) {
        WishlistAddResult added = add(owner, named(name, salePrice, capturedAt)).getFirst();
        assertThat(added.priceCheck()).isNotNull();
        wishlistService.confirmPrice(owner, added.item().id(), salePrice);
    }

    @Test
    @DisplayName("더 나중 가격이 있는 상품을 옛 캡처로 새로 담으면, 담기 응답부터 따라간 가격이고 다음 조회와 같다")
    void add_oldCaptureAsNew_followsBeforeResponse() {
        add(otherUserId, item(139_000, SECOND));

        WishlistAddResult result = add(userId, item(159_000, 150_000, FIRST)).getFirst();

        assertThat(result.status()).isEqualTo(WishlistAddStatus.ADDED);
        assertThat(result.previousSalePrice()).isNull();
        assertThat(result.item().salePrice()).isEqualTo(139_000);
        assertThat(result.item().priceChange())
                .isEqualTo(new PriceChangeResponse(159_000, -20_000, SECOND));
        assertThat(myItem()).isEqualTo(result.item());
    }

    @Test
    @DisplayName("확인이 필요한 옛 캡처로 담아도 더 나중 가격이 있으면 묻지 않고 그 가격으로 담는다")
    void add_oldOutlierAsNew_isNotAsked() {
        add(otherUserId, item(100_000, SECOND));

        WishlistAddResult result = add(userId, item(30_000, FIRST)).getFirst();

        assertThat(result.priceCheck()).isNull();
        assertThat(result.item().priceCheck()).isNull();
        assertThat(result.item().salePrice()).isEqualTo(100_000);
        assertThat(result.item().priceChange()).isNull();
        assertThat(myItem()).isEqualTo(result.item());
    }

    @Test
    @DisplayName("잘린 이름으로 담은 상품이 전체 이름으로 이어지면, 그 상품의 더 나중 가격이 담기 응답에 나온다")
    void add_linkedToFullName_followsBeforeResponse() {
        add(userId, named("레더 자...", 159_000, ADDED_AT));
        add(otherUserId, named("레더 자켓 블랙", 139_000, SECOND));

        WishlistAddResult result = add(userId, named("레더 자켓 블랙", 159_000, FIRST)).getFirst();

        assertThat(result.status()).isEqualTo(WishlistAddStatus.ALREADY_IN);
        assertThat(result.previousSalePrice()).isEqualTo(159_000);
        assertThat(result.item().salePrice()).isEqualTo(139_000);
        assertThat(result.item().priceChange())
                .isEqualTo(new PriceChangeResponse(159_000, -20_000, SECOND));
        assertThat(myItem()).isEqualTo(result.item());
    }

    @Test
    @DisplayName("내 가격과 같은 가격이 더 나중에 있으면, 그 사이에 찍은 다른 가격을 보내도 응답과 다음 조회가 같다")
    void add_captureBetweenSamePrices_matchesNextList() {
        add(userId, item(100_000, ADDED_AT));
        add(otherUserId, item(100_000, SECOND));

        WishlistAddResult result = add(userId, item(90_000, FIRST)).getFirst();

        assertThat(result.previousSalePrice()).isNull();
        assertThat(result.item().salePrice()).isEqualTo(100_000);
        assertThat(result.item().priceChange()).isNull();
        assertThat(myItem()).isEqualTo(result.item());
    }

    @Test
    @DisplayName("따라간 가격과 같은 시각에 찍은 내 캡처는 내 가격이 되고, 응답과 다음 조회가 같다")
    void add_sameTimeAsFollowed_matchesNextList() {
        add(userId, item(100_000, ADDED_AT));
        add(otherUserId, item(90_000, FIRST));
        rename();

        WishlistAddResult result = add(userId, item(80_000, FIRST)).getFirst();

        assertThat(result.item().salePrice()).isEqualTo(80_000);
        assertThat(myItem()).isEqualTo(result.item());
    }

    @Test
    @DisplayName("한 화면의 잘린 이름은 따라가기 전 캡처 가격으로 짝지어, 옛 화면을 새로 담아도 같은 상품이 둘이 되지 않는다")
    void add_oldScreensAsNew_pairsByCapturedPrice() {
        add(otherUserId, named("레더 자켓 블랙", 70_000, SECOND));

        List<WishlistAddResult> results =
                add(
                        userId,
                        named("레더 자켓 블랙", 60_000, FIRST),
                        named("레더 자...", 60_000, FIRST.plusSeconds(60)),
                        named("레더 자...", 50_000, FIRST.plusSeconds(60)));

        assertThat(results)
                .extracting(WishlistAddResult::status)
                .containsExactly(
                        WishlistAddStatus.ADDED,
                        WishlistAddStatus.ALREADY_IN,
                        WishlistAddStatus.ADDED);
        assertThat(count("wishlist_items where user_id = " + userId)).isEqualTo(2);
        assertThat(results.get(1).item().salePrice()).isEqualTo(70_000);
    }

    @Test
    @DisplayName("확인을 기다리는 가격으로 담으면 그때의 최근 가격이 기준이라, 조회만 해도 그 뒤의 변화가 보인다")
    void getItems_waitingWithLatestPrice_comparesWithLatestAtAdding() {
        add(otherUserId, item(100_000, ADDED_AT));
        add(userId, item(30_000, ADDED_AT.plusSeconds(60)));

        add(otherUserId, item(95_000, FIRST));
        assertThat(myItem().priceChange())
                .isEqualTo(new PriceChangeResponse(100_000, -5_000, FIRST));

        add(otherUserId, item(90_000, SECOND));
        assertThat(myItem().priceChange())
                .isEqualTo(new PriceChangeResponse(100_000, -10_000, SECOND));
    }

    @Test
    @DisplayName("확인을 기다리던 가격에서 따라가면 바뀐 시각은 내가 잘못 읽은 때가 아니라 그 가격으로 바뀐 때다")
    void getItems_waitingThenFollowed_usesChangedAt() {
        add(otherUserId, item(100_000, ADDED_AT));
        add(userId, item(110_000, ADDED_AT.plusSeconds(60)));
        add(otherUserId, item(90_000, FIRST));
        add(userId, item(30_000, FIRST.plusSeconds(60)));
        add(thirdUserId, item(90_000, SECOND));

        assertThat(myItem().priceChange())
                .isEqualTo(new PriceChangeResponse(110_000, -20_000, FIRST));
    }

    @Test
    @DisplayName("오늘 잘못 등록한 가격을 다음 날 같은 관측일로 고치면, 이미 따라가 저장한 회원도 고친 가격으로 바뀐다")
    void register_correctedNextDay_isFollowedAgain() {
        add(userId, item(159_000, NOW.minusSeconds(60)));
        register(13_900, "2026-12-23");
        assertThat(rename().salePrice()).isEqualTo(13_900);

        clock.advance(Duration.ofDays(1));
        register(139_000, "2026-12-23");

        assertThat(myItem().priceChange())
                .isEqualTo(new PriceChangeResponse(159_000, -20_000, NOW));
        assertThat(productPrices()).containsExactly(tuple(139_000, NOW, NOW));
    }

    @ParameterizedTest
    @CsvSource({"150000", "145000"})
    @DisplayName("오늘 가격을 등록한 뒤 회원이 다른 가격을 캡처했으면, 같은 파일을 다시 보내거나 고쳐 보내도 그 가격이 남는다")
    void register_againAfterCapture_keepsCapturedPrice(int resentPrice) {
        register(150_000, "2026-12-23");
        Instant capturedAt = NOW.plusSeconds(3600);
        clock.set(capturedAt);
        add(otherUserId, item(139_000, capturedAt));

        clock.advance(Duration.ofHours(1));
        register(resentPrice, "2026-12-23");

        assertThat(productPrices()).containsExactly(tuple(139_000, capturedAt, capturedAt));
    }

    @Test
    @DisplayName("회원이 더 나중 날에 본 가격은, 같은 값이던 지난 날의 운영진 가격을 고쳐도 그대로다")
    void register_correctedOlderDay_keepsPriceSeenLater() {
        register(159_000, "2026-12-20");
        add(otherUserId, item(159_000, SECOND));

        register(139_000, "2026-12-20");

        assertThat(jdbc.queryForObject("select sale_price from product_prices", Integer.class))
                .isEqualTo(159_000);
    }

    @Test
    @DisplayName("전부터 같던 가격을 오늘 잘못 등록했다가 고치면, 바뀐 시각은 고친 가격을 본 때다")
    void register_correctedUnchangedPrice_changesAtObservedTime() {
        add(otherUserId, item(159_000, ADDED_AT));
        add(userId, item(159_000, FIRST));
        register(159_000, "2026-12-23");

        clock.advance(Duration.ofHours(1));
        register(139_000, "2026-12-23");

        assertThat(myItem().priceChange())
                .isEqualTo(new PriceChangeResponse(159_000, -20_000, NOW));
    }

    @Test
    @DisplayName("최근 가격은 위시리스트를 모두 저장한 뒤에 써서, 다른 회원이 기다리는 시간을 줄인다")
    void add_latestPrice_isWrittenLast() {
        add(userId, item(159_000, ADDED_AT));
        jdbc.execute("create table price_write_log (sale_price integer)");
        jdbc.execute(
                "create function log_price_write() returns trigger language plpgsql as $$ begin"
                        + " insert into price_write_log select sale_price from wishlist_items"
                        + " where product_id = new.product_id; return new; end $$");
        jdbc.execute(
                "create trigger log_price_write before insert on product_prices"
                        + " for each row execute function log_price_write()");
        try {
            add(userId, item(139_000, FIRST));

            assertThat(jdbc.queryForList("select sale_price from price_write_log", Integer.class))
                    .containsExactly(139_000);
        } finally {
            jdbc.execute("drop trigger log_price_write on product_prices");
            jdbc.execute("drop function log_price_write()");
            jdbc.execute("drop table price_write_log");
        }
    }

    /** 159,000원 기록이 있는 상품을 1,590원으로 잘못 읽어 담아 확인을 기다리게 한다. */
    private void addWaiting(Instant capturedAt) {
        add(otherUserId, item(159_000, capturedAt.minusSeconds(60)));
        assertThat(add(userId, item(1_590, capturedAt)).getFirst().priceCheck()).isNotNull();
    }

    private Integer addedPrice() {
        return jdbc.queryForObject(
                "select added_price from wishlist_items where user_id = ?", Integer.class, userId);
    }

    private WishlistItemResponse rename() {
        return wishlistService.update(
                userId, myItem().id(), new WishlistUpdateRequest("내 니트", null, null, null, null));
    }

    private WishlistItemResponse updatePrice(int salePrice) {
        return wishlistService.update(
                userId,
                myItem().id(),
                new WishlistUpdateRequest(null, salePrice, null, null, null));
    }

    private List<Tuple> addedDays(Long itemId) {
        return priceRecordService.getPriceRecords(userId, itemId).records().stream()
                .map(record -> tuple(record.salePrice(), record.isAddedDay()))
                .toList();
    }

    private List<Tuple> productPrices() {
        return jdbc.query(
                "select sale_price, priced_at, changed_at from product_prices",
                (row, n) ->
                        tuple(
                                row.getInt("sale_price"),
                                row.getTimestamp("priced_at").toInstant(),
                                row.getTimestamp("changed_at").toInstant()));
    }

    private WishlistItemResponse myItem() {
        List<WishlistItemResponse> items = wishlistService.getItems(userId).items();
        assertThat(items).hasSize(1);
        return items.getFirst();
    }

    private List<WishlistAddResult> add(Long owner, WishlistAddItemRequest... items) {
        return wishlistService.add(owner, new WishlistAddRequest(List.of(items))).results();
    }

    private static WishlistAddItemRequest item(int salePrice, Instant capturedAt) {
        return item(salePrice, null, capturedAt);
    }

    private static WishlistAddItemRequest item(
            int salePrice, Integer couponPrice, Instant capturedAt) {
        return new WishlistAddItemRequest(
                "브랜드", NAME, null, null, salePrice, couponPrice, capturedAt, false, false);
    }

    private static WishlistAddItemRequest edited(int salePrice, Instant capturedAt) {
        return new WishlistAddItemRequest(
                "브랜드", NAME, null, null, salePrice, null, capturedAt, false, true);
    }

    private static WishlistAddItemRequest named(String name, int salePrice, Instant capturedAt) {
        return new WishlistAddItemRequest(
                "브랜드", name, null, null, salePrice, null, capturedAt, false, false);
    }

    private Long createUser() {
        return jdbc.queryForObject(
                "insert into users (created_at, updated_at) values (now(), now()) returning id",
                Long.class);
    }

    private Integer count(String table) {
        return jdbc.queryForObject("select count(*) from " + table, Integer.class);
    }
}
