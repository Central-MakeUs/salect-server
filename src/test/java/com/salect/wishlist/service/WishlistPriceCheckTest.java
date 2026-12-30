package com.salect.wishlist.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;

import com.salect.global.error.BusinessException;
import com.salect.global.error.ErrorCode;
import com.salect.support.MutableClock;
import com.salect.support.ServiceDbTest;
import com.salect.wishlist.dto.PriceCheckResponse;
import com.salect.wishlist.dto.WishlistAddItemRequest;
import com.salect.wishlist.dto.WishlistAddRequest;
import com.salect.wishlist.dto.WishlistAddResult;
import com.salect.wishlist.dto.WishlistAddStatus;
import com.salect.wishlist.dto.WishlistItemResponse;
import com.salect.wishlist.dto.WishlistPriceRecordResponse;
import com.salect.wishlist.dto.WishlistUpdateRequest;
import jakarta.persistence.EntityManagerFactory;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import org.assertj.core.groups.Tuple;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;

/** 이상한 가격은 회원이 확인하기 전까지 공용 가격 기록에 넣지 않는지 실제 PostgreSQL에서 확인한다. */
@ServiceDbTest
@Import(WishlistServiceTest.Services.class)
class WishlistPriceCheckTest {

    private static final PriceCheckResponse USUALLY_60000 = new PriceCheckResponse(60_000);

    /** 9등급이 30,000원에서 할인받는 금액. */
    private static final int GRADE_DISCOUNT = 1_200;

    private static final String USUAL_RECORD = "2026-12-01 60000 null USER_CAPTURE";

    @Autowired private WishlistService wishlistService;
    @Autowired private WishlistPriceRecordService priceRecordService;
    @Autowired private MutableClock clock;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private EntityManagerFactory entityManagerFactory;

    private Long userId;
    private Long otherUserId;

    @BeforeEach
    void setUp() {
        clock.set(Instant.parse("2026-12-23T03:00:00Z"));
        userId = createUser();
        otherUserId = createUser();
    }

    @ParameterizedTest
    @ValueSource(ints = {30_000, 120_000})
    @DisplayName("보통 가격의 절반 이하이거나 2배 이상이면 담되, 보통 가격을 알려 주고 기록하지 않는다")
    void add_outlier_asksAndIsNotRecorded(int salePrice) {
        recordUsualPrice();

        WishlistAddResult result = add(item("니트", salePrice, "2026-12-20"));

        assertThat(result.status()).isEqualTo(WishlistAddStatus.ADDED);
        assertThat(result.priceCheck()).isEqualTo(USUALLY_60000);
        assertThat(result.item().salePrice()).isEqualTo(salePrice);
        assertThat(records()).containsExactly(USUAL_RECORD);
    }

    @ParameterizedTest
    @ValueSource(ints = {30_001, 119_999})
    @DisplayName("절반보다 비싸고 2배보다 싸면 묻지 않고 바로 기록한다")
    void add_ordinaryPrice_isRecorded(int salePrice) {
        recordUsualPrice();

        WishlistAddResult result = add(item("니트", salePrice, "2026-12-20"));

        assertThat(result.priceCheck()).isNull();
        assertThat(records())
                .containsExactly(USUAL_RECORD, "2026-12-20 " + salePrice + " null USER_CAPTURE");
    }

    @Test
    @DisplayName("기록이 없는 상품은 묻지 않는다. 한 요청에 보낸 다른 색의 가격과는 견주지 않는다")
    void add_noRecord_doesNotAsk() {
        List<WishlistAddResult> results =
                add(
                        userId,
                        item("니트 블랙", 60_000, "2026-12-20"),
                        item("니트 네이비", 10_000, "2026-12-20"));

        assertThat(results).extracting(WishlistAddResult::priceCheck).containsOnlyNulls();
        assertThat(records()).hasSize(2);
    }

    @Test
    @DisplayName("직접 입력한 가격은 묻지도 기록하지도 않는다")
    void add_manualInput_doesNotAsk() {
        recordUsualPrice();

        assertThat(add(manualItem("니트", 30_000, "2026-12-20")).priceCheck()).isNull();
        assertThat(records()).containsExactly(USUAL_RECORD);
    }

    @Test
    @DisplayName("다른 색을 보통 가격과 견주고, 색이 다른 두 상품은 각각 묻는다")
    void add_otherColors_asksEach() {
        recordUsualPrice();

        assertThat(
                        priceChecks(
                                item("니트 블랙", 30_000, "2026-12-20"),
                                item("니트 네이비", 30_000, "2026-12-20")))
                .containsExactly(USUALLY_60000, USUALLY_60000);
    }

    @Test
    @DisplayName("다른 회원이 한 번 확인한 가격은 보통 가격을 바꾸지 않아, 같은 가격은 색이 달라도 다시 묻고 보통 가격은 바로 기록한다")
    void add_priceConfirmedByOther_asksAgain() {
        recordUsualPrice();
        Long others = add(otherUserId, item("니트", 30_000, "2026-12-19")).getFirst().item().id();
        wishlistService.confirmPrice(otherUserId, others, 30_000);

        assertThat(
                        priceChecks(
                                item("니트", 30_000, "2026-12-20"),
                                item("니트 블랙", 30_000, "2026-12-20"),
                                item("니트 네이비", 60_000, "2026-12-20")))
                .containsExactly(USUALLY_60000, USUALLY_60000, null);
        assertThat(records())
                .containsExactly(
                        USUAL_RECORD,
                        "2026-12-19 30000 null USER_CONFIRMED",
                        "2026-12-20 60000 null USER_CAPTURE");
    }

    @Test
    @DisplayName("다른 날 비슷한 가격이 두 번 확인되면 보통 가격이 내려가, 다음 회원의 비슷한 가격은 묻지 않고 기록한다")
    void add_similarPriceConfirmedTwice_stopsAsking() {
        recordUsualPrice();
        Long mine = add(item("니트", 30_000, "2026-12-19")).item().id();
        wishlistService.confirmPrice(userId, mine, 30_000);
        WishlistAddResult second = add(otherUserId, item("니트 블랙", 29_000, "2026-12-20")).getFirst();
        assertThat(second.priceCheck()).isEqualTo(USUALLY_60000);
        wishlistService.confirmPrice(otherUserId, second.item().id(), 29_000);

        WishlistAddResult third =
                add(createUser(), item("니트 네이비", 28_000, "2026-12-21")).getFirst();

        assertThat(third.priceCheck()).isNull();
        assertThat(records()).contains("2026-12-21 28000 null USER_CAPTURE");
    }

    @Test
    @DisplayName("한 번 확인한 기록만 남고 다른 기록이 180일을 넘기면 묻지 않고 바로 기록한다")
    void add_onlyConfirmedRecordLeft_doesNotAsk() {
        recordUsualPrice();
        wishlistService.confirmPrice(
                userId, add(item("니트", 30_000, "2026-12-20")).item().id(), 30_000);
        clock.set(Instant.parse("2027-06-01T03:00:00Z"));

        assertThat(add(item("니트", 10_000, "2027-06-01")).priceCheck()).isNull();
        assertThat(records()).contains("2027-06-01 10000 null USER_CAPTURE");
    }

    @Test
    @DisplayName("확인하기 전에는 다른 회원의 비교와 기록에 나오지 않고, 확인하면 나온다")
    void confirmPrice_outlier_becomesVisibleToOthers() {
        recordUsualPrice();
        Long others = items(otherUserId).getFirst().id();
        Long itemId = add(item("니트", 30_000, "2026-12-20")).item().id();
        assertThat(recordedPrices(otherUserId, others)).containsExactly(60_000);

        WishlistItemResponse confirmed = wishlistService.confirmPrice(userId, itemId, 30_000);

        assertThat(confirmed).isEqualTo(items(userId).getFirst());
        assertThat(confirmed.salePrice()).isEqualTo(30_000);
        assertThat(recordedPrices(otherUserId, others)).containsExactly(30_000, 60_000);
        assertThat(items(otherUserId).getFirst().priceComparison().lowestPrice()).isEqualTo(30_000);
    }

    @Test
    @DisplayName("확인한 가격은 캡처한 한국 날짜에 쿠폰가와 함께 USER_CONFIRMED로 한 건만 남고, 두 번 확인해도 그대로다")
    void confirmPrice_twice_recordsOnceOnCapturedDay() {
        recordUsualPrice();
        Instant koreanMidnight = Instant.parse("2026-12-20T15:00:00Z");
        Long itemId =
                add(new WishlistAddItemRequest(
                                "브랜드",
                                "니트",
                                null,
                                null,
                                30_000,
                                27_000,
                                koreanMidnight,
                                false,
                                false))
                        .item()
                        .id();

        WishlistItemResponse first = wishlistService.confirmPrice(userId, itemId, 30_000);
        WishlistItemResponse second = wishlistService.confirmPrice(userId, itemId, 30_000);

        assertThat(second).isEqualTo(first);
        assertThat(records())
                .containsExactly(USUAL_RECORD, "2026-12-21 30000 27000 USER_CONFIRMED");
    }

    @Test
    @DisplayName("화면에서 본 가격이 지금 기다리는 가격과 다르면 기록하지 않고 계속 기다리며, 지금 가격으로 확인하면 기록한다")
    void confirmPrice_priceNotWaiting_keepsWaiting() {
        recordUsualPrice();
        Long itemId = add(item("니트", 30_000, "2026-12-20")).item().id();
        WishlistItemResponse current = add(item("니트", 3_000, "2026-12-21")).item();

        assertThat(wishlistService.confirmPrice(userId, itemId, 30_000)).isEqualTo(current);
        assertThat(records()).containsExactly(USUAL_RECORD);

        wishlistService.confirmPrice(userId, itemId, 3_000);
        assertThat(records()).containsExactly(USUAL_RECORD, "2026-12-21 3000 null USER_CONFIRMED");
    }

    @Test
    @DisplayName("이전 버전 서버가 가격을 고쳐 대기 표시만 남았으면, 원래 본 가격으로 확인해도 기록하지 않는다")
    void confirmPrice_editedByPreviousVersion_isNotRecorded() {
        recordUsualPrice();
        Long itemId = add(item("니트", 30_000, "2026-12-20")).item().id();
        jdbc.update(
                "update wishlist_items set sale_price = 45000, priced_at = now() where id = ?",
                itemId);

        assertThat(wishlistService.confirmPrice(userId, itemId, 30_000).salePrice())
                .isEqualTo(45_000);

        assertThat(records()).containsExactly(USUAL_RECORD);
    }

    @Test
    @DisplayName("물은 적 없는 상품을 확인하면 아무것도 바꾸지 않고 상품을 준다")
    void confirmPrice_notWaiting_changesNothing() {
        recordUsualPrice();
        WishlistItemResponse manual = add(manualItem("니트", 30_000, "2026-12-20")).item();

        assertThat(wishlistService.confirmPrice(userId, manual.id(), 30_000)).isEqualTo(manual);
        assertThat(records()).containsExactly(USUAL_RECORD);
    }

    @Test
    @DisplayName("확인한 가격과 날짜·판매가가 같은 USER_CAPTURE 기록이 있으면 두 행이지만 비교와 가격 기록에서는 한 건이다")
    void confirmPrice_sameRecordFromCapture_countsOnce() {
        recordUsualPrice();
        Long itemId = add(item("니트", 30_000, "2026-12-20")).item().id();
        wishlistService.confirmPrice(userId, itemId, 30_000);
        jdbc.update(
                "insert into price_records (id, product_id, sale_price, source, captured_on)"
                        + " select gen_random_uuid(), product_id, sale_price, 'USER_CAPTURE',"
                        + " captured_on from price_records where source = 'USER_CONFIRMED'");

        assertThat(records()).hasSize(3);
        assertThat(recordedPrices(userId, itemId)).containsExactly(30_000, 60_000);
        assertThat(priceRecordService.getPriceRecords(userId, itemId).recordCount()).isEqualTo(2);
        assertThat(items(userId).getFirst().priceComparison().lowestPrice()).isEqualTo(60_000);
    }

    @Test
    @DisplayName("판매가를 고치면 확인해도 고친 가격과 캡처한 가격 모두 기록에 들어가지 않는다")
    void update_waitingPrice_neverRecords() {
        recordUsualPrice();
        WishlistAddItemRequest request = item("니트", 30_000, "2026-12-20");
        Long itemId = add(request).item().id();

        wishlistService.update(userId, itemId, price(35_000));
        wishlistService.confirmPrice(userId, itemId, 35_000);

        assertThat(add(request).priceCheck()).isNull();
        assertThat(items(userId).getFirst().salePrice()).isEqualTo(35_000);
        assertThat(records()).containsExactly(USUAL_RECORD);
    }

    @Test
    @DisplayName("같은 판매가로 고치거나 이름만 고치면 계속 확인을 기다린다")
    void update_samePriceOrName_keepsWaiting() {
        recordUsualPrice();
        Long itemId = add(item("니트", 30_000, "2026-12-20")).item().id();

        wishlistService.update(userId, itemId, price(30_000));
        wishlistService.update(
                userId, itemId, new WishlistUpdateRequest("내 니트", null, null, null, null));
        wishlistService.confirmPrice(userId, itemId, 30_000);

        assertThat(records()).containsExactly(USUAL_RECORD, "2026-12-20 30000 null USER_CONFIRMED");
    }

    @Test
    @DisplayName("기다리는 동안 같은 요청을 다시 보내면 다시 묻는다")
    void add_sameRequestWhileWaiting_asksAgain() {
        recordUsualPrice();
        // DB가 저장하지 못하는 나노초까지 보내도 같은 캡처로 알아봐야 한다
        WishlistAddItemRequest request =
                itemAt("니트", 30_000, Instant.parse("2026-12-20T01:00:00.123456789Z"));
        add(request);

        WishlistAddResult again = add(request);

        assertThat(again.status()).isEqualTo(WishlistAddStatus.ALREADY_IN);
        assertThat(again.previousSalePrice()).isNull();
        assertThat(again.priceCheck()).isEqualTo(USUALLY_60000);
        assertThat(records()).containsExactly(USUAL_RECORD);
    }

    @Test
    @DisplayName("확인을 끝낸 뒤 같은 요청이 다시 오면 묻지도 더 기록하지도 않고, 새로 캡처하면 다시 묻는다")
    void add_sameRequestAfterConfirm_doesNotAsk() {
        recordUsualPrice();
        WishlistAddItemRequest request = item("니트", 30_000, "2026-12-20");
        Long itemId = add(request).item().id();
        wishlistService.confirmPrice(userId, itemId, 30_000);
        List<String> confirmed = records();

        assertThat(add(request).priceCheck()).isNull();
        wishlistService.confirmPrice(userId, itemId, 30_000);
        assertThat(records()).isEqualTo(confirmed);

        assertThat(add(item("니트", 30_000, "2026-12-21")).priceCheck()).isEqualTo(USUALLY_60000);
        assertThat(records()).isEqualTo(confirmed);
    }

    @Test
    @DisplayName("확인한 뒤 다른 기록이 쌓여 보통 가격이 내려가도, 같은 요청으로 USER_CAPTURE 기록이 따로 생기지 않는다")
    void add_sameRequestAfterConfirm_leavesNoSecondRecord() {
        recordUsualPrice();
        WishlistAddItemRequest request = item("니트", 30_000, "2026-12-20");
        wishlistService.confirmPrice(userId, add(request).item().id(), 30_000);
        addWhenCaptured(otherUserId, item("니트", 31_000, "2026-12-02"));
        addWhenCaptured(otherUserId, item("니트", 32_000, "2026-12-03"));
        List<String> before = records();

        assertThat(add(request).priceCheck()).isNull();

        assertThat(records()).isEqualTo(before);
    }

    @Test
    @DisplayName("기다리는 동안 다른 기록이 쌓여 더는 이상한 가격이 아니어도, 같은 요청은 기록하지 않고 다시 묻는다")
    void add_sameRequestAfterUsualPriceChanged_keepsWaiting() {
        recordUsualPrice();
        WishlistAddItemRequest request = item("니트", 30_000, "2026-12-20");
        add(request);
        addWhenCaptured(otherUserId, item("니트", 31_000, "2026-12-02"));
        addWhenCaptured(otherUserId, item("니트", 32_000, "2026-12-03"));
        List<String> before = records();

        assertThat(add(request).priceCheck()).isEqualTo(new PriceCheckResponse(32_000));
        assertThat(records()).isEqualTo(before);
    }

    @Test
    @DisplayName("기다리는 동안 견줄 기록이 180일을 넘겨 없어지면 같은 요청에 묻지 않지만, 확인하기 전에는 기록하지 않는다")
    void add_sameRequestAfterRecordsExpired_staysUnrecorded() {
        recordUsualPrice();
        WishlistAddItemRequest request = item("니트", 30_000, "2026-12-20");
        add(request);
        clock.set(Instant.parse("2027-06-01T03:00:00Z"));

        assertThat(add(request).priceCheck()).isNull();
        assertThat(records()).containsExactly(USUAL_RECORD);
    }

    @Test
    @DisplayName("더 나중에 보통 가격으로 다시 캡처하면 그 가격만 기록하고 확인을 기다리지 않는다")
    void add_newerOrdinaryCapture_stopsWaiting() {
        recordUsualPrice();
        Long itemId = add(item("니트", 30_000, "2026-12-20")).item().id();

        WishlistAddResult result = add(item("니트", 58_000, "2026-12-21"));
        wishlistService.confirmPrice(userId, itemId, 58_000);

        assertThat(result.priceCheck()).isNull();
        assertThat(result.previousSalePrice()).isEqualTo(30_000);
        assertThat(records()).containsExactly(USUAL_RECORD, "2026-12-21 58000 null USER_CAPTURE");
    }

    @Test
    @DisplayName("더 나중에 이상한 가격으로 다시 캡처하면 새로 묻고, 확인하면 새 가격만 기록한다")
    void add_newerOutlierCapture_asksAgain() {
        recordUsualPrice();
        Long itemId = add(item("니트", 58_000, "2026-12-19")).item().id();
        add(item("니트", 6_000, "2026-12-20"));

        WishlistAddResult result = add(item("니트", 5_900, "2026-12-21"));
        wishlistService.confirmPrice(userId, itemId, 5_900);

        assertThat(result.priceCheck()).isEqualTo(new PriceCheckResponse(59_000));
        assertThat(records())
                .containsExactly(
                        USUAL_RECORD,
                        "2026-12-19 58000 null USER_CAPTURE",
                        "2026-12-21 5900 null USER_CONFIRMED");
    }

    @Test
    @DisplayName("기다리는 중에 더 나중 값을 직접 입력하면 확인해도 기록하지 않는다")
    void add_newerManualInput_stopsWaiting() {
        recordUsualPrice();
        Long itemId = add(item("니트", 30_000, "2026-12-20")).item().id();

        assertThat(add(manualItem("니트", 29_000, "2026-12-21")).priceCheck()).isNull();
        wishlistService.confirmPrice(userId, itemId, 29_000);

        assertThat(records()).containsExactly(USUAL_RECORD);
    }

    @Test
    @DisplayName("늦게 온 옛 캡처가 이상한 가격이면 묻지도 기록하지도 않는다")
    void add_olderOutlierCapture_isIgnored() {
        recordUsualPrice();
        Long itemId = add(item("니트", 58_000, "2026-12-20")).item().id();
        List<String> before = records();

        assertThat(add(item("니트", 6_000, "2026-12-19")).priceCheck()).isNull();
        wishlistService.confirmPrice(userId, itemId, 58_000);

        assertThat(records()).isEqualTo(before);
    }

    @ParameterizedTest
    @CsvSource({"6000, 1", "58000, 2"})
    @DisplayName("늦게 온 옛 캡처는 기다리는 상태를 바꾸지 않고, 보통 가격이면 그날의 기록으로만 남는다")
    void add_olderCaptureWhileWaiting_keepsWaiting(int olderPrice, int expectedRecords) {
        recordUsualPrice();
        WishlistAddItemRequest waiting = item("니트", 30_000, "2026-12-20");
        Long itemId = add(waiting).item().id();

        assertThat(add(item("니트", olderPrice, "2026-12-19")).priceCheck()).isNull();

        assertThat(records()).hasSize(expectedRecords);
        assertThat(add(waiting).priceCheck()).isNotNull();
        wishlistService.confirmPrice(userId, itemId, 30_000);
        assertThat(records()).contains("2026-12-20 30000 null USER_CONFIRMED");
    }

    @Test
    @DisplayName("한 요청에 같은 상품이 여러 번 있으면 마지막에 남은 가격의 결과에서만 묻는다")
    void add_sameProductSeveralTimes_asksOnlyForCurrentPrice() {
        recordUsualPrice();

        assertThat(
                        priceChecks(
                                item("니트 블랙", 30_000, "2026-12-20"),
                                item("니트 블랙", 58_000, "2026-12-21")))
                .containsExactly(null, null);
        assertThat(
                        priceChecks(
                                item("니트 네이비", 29_000, "2026-12-20"),
                                item("니트 네이비", 28_000, "2026-12-21"),
                                item("니트 네이비", 27_000, "2026-12-19")))
                .containsExactly(null, new PriceCheckResponse(59_000), null);
        // 시각이 같으면 먼저 온 가격이 남는다
        assertThat(
                        priceChecks(
                                item("니트 화이트", 27_000, "2026-12-20"),
                                item("니트 화이트", 26_000, "2026-12-20")))
                .containsExactly(new PriceCheckResponse(59_000), null);
        assertThat(records()).containsExactly(USUAL_RECORD, "2026-12-21 58000 null USER_CAPTURE");
    }

    @Test
    @DisplayName("없는 상품과 남의 상품, 탈퇴한 회원의 확인은 똑같이 W001이고 기록하지 않는다")
    void confirmPrice_notOwned_isNotFound() {
        recordUsualPrice();
        Long itemId = add(item("니트", 30_000, "2026-12-20")).item().id();

        Stream.<Runnable>of(
                        () -> wishlistService.confirmPrice(otherUserId, itemId, 30_000),
                        () -> wishlistService.confirmPrice(userId, 999L, 30_000),
                        () -> wishlistService.confirmPrice(999L, itemId, 30_000))
                .forEach(
                        request ->
                                assertThatThrownBy(request::run)
                                        .isInstanceOfSatisfying(
                                                BusinessException.class,
                                                e ->
                                                        assertThat(e.getErrorCode())
                                                                .isEqualTo(
                                                                        ErrorCode
                                                                                .WISHLIST_ITEM_NOT_FOUND)));
        assertThat(records()).containsExactly(USUAL_RECORD);
    }

    @Test
    @DisplayName("처음 담은 가격이 확인을 기다리면 그날 다른 회원의 기록에 담은 날을 붙이지 않고, 확인하면 내 기록에 붙인다")
    void getPriceRecords_waitingFirstPrice_doesNotMarkOthersRecord() {
        add(otherUserId, item("니트", 60_000, "2026-12-20"));
        Long itemId = add(item("니트", 30_000, "2026-12-20")).item().id();

        assertThat(addedDays(itemId)).containsExactly(tuple(60_000, false));

        wishlistService.confirmPrice(userId, itemId, 30_000);
        assertThat(addedDays(itemId)).containsExactly(tuple(30_000, true), tuple(60_000, false));
    }

    @Test
    @DisplayName("기다리는 동안 다른 회원이 같은 날 같은 가격을 확인했으면 그 기록에 담은 날을 붙인다")
    void getPriceRecords_waitingPriceConfirmedByOther_marksSamePrice() {
        recordUsualPrice();
        Long itemId = add(item("니트", 30_000, "2026-12-20")).item().id();
        Long others = add(otherUserId, item("니트", 30_000, "2026-12-20")).getFirst().item().id();

        wishlistService.confirmPrice(otherUserId, others, 30_000);

        assertThat(addedDays(itemId)).containsExactly(tuple(30_000, true), tuple(60_000, false));
    }

    @Test
    @DisplayName("기다리던 처음 가격을 고치면, 고친 가격이 다른 회원의 그날 가격과 같아도 담은 날을 붙이지 않는다")
    void getPriceRecords_waitingFirstPriceEdited_hasNoAddedDay() {
        add(otherUserId, item("니트", 60_000, "2026-12-20"));
        Long itemId = add(item("니트", 30_000, "2026-12-20")).item().id();

        wishlistService.update(userId, itemId, price(35_000));
        assertThat(addedDays(itemId)).containsExactly(tuple(60_000, false));

        wishlistService.update(userId, itemId, price(60_000));
        assertThat(addedDays(itemId)).containsExactly(tuple(60_000, false));
    }

    @ParameterizedTest
    @ValueSource(ints = {58_000, 60_000, 20_000})
    @DisplayName("기다리던 처음 가격을 다음 날 다시 캡처하면, 그 가격을 확인해도 처음 담은 날의 다른 회원 기록에는 붙이지 않는다")
    void getPriceRecords_waitingFirstPriceRecaptured_hasNoAddedDay(int newPrice) {
        add(otherUserId, item("니트", 60_000, "2026-12-20"));
        Long itemId = add(item("니트", 30_000, "2026-12-20")).item().id();

        add(item("니트", newPrice, "2026-12-21"));
        wishlistService.confirmPrice(userId, itemId, newPrice);

        assertThat(addedDays(itemId)).containsExactly(tuple(newPrice, false), tuple(60_000, false));
    }

    @Test
    @DisplayName("직접 입력으로 처음 담으면 같은 날 같은 가격의 기록에만 담은 날을 붙이고, 고친 뒤에는 붙이지 않는다")
    void getPriceRecords_manualFirstPrice_marksOnlySamePrice() {
        add(otherUserId, item("니트", 60_000, "2026-12-20"));
        Long itemId = add(manualItem("니트", 50_000, "2026-12-20")).item().id();
        Long samePriceId = add(manualItem("니트 블랙", 60_000, "2026-12-20")).item().id();
        assertThat(addedDays(itemId)).containsExactly(tuple(60_000, false));
        assertThat(addedDays(samePriceId)).containsExactly(tuple(60_000, true));

        wishlistService.update(userId, itemId, price(60_000));

        assertThat(addedDays(itemId)).containsExactly(tuple(60_000, false));
    }

    @Test
    @DisplayName("처음 담은 가격을 확인했으면 다시 캡처한 뒤에도 담은 날이 처음 기록에 붙는다")
    void getPriceRecords_confirmedFirstPriceRecaptured_keepsAddedDay() {
        recordUsualPrice();
        Long itemId = add(item("니트", 30_000, "2026-12-20")).item().id();
        wishlistService.confirmPrice(userId, itemId, 30_000);

        add(item("니트", 58_000, "2026-12-21"));

        assertThat(addedDays(itemId))
                .containsExactly(tuple(58_000, false), tuple(30_000, true), tuple(60_000, false));
    }

    @Test
    @DisplayName("처음 담은 가격은 기록됐고 다시 캡처한 가격만 기다리면 담은 날은 처음 기록에 그대로 붙는다")
    void getPriceRecords_waitingRecapture_keepsAddedDay() {
        Long itemId = add(item("니트", 60_000, "2026-12-20")).item().id();
        add(item("니트", 30_000, "2026-12-21"));

        assertThat(addedDays(itemId)).containsExactly(tuple(60_000, true));
    }

    @Test
    @DisplayName("200개가 모두 이상한 가격이어도, 다시 보내도 SQL은 상품 수만큼 늘지 않는다")
    void add_200Outliers_checksInBulk() {
        add(otherUserId, items200(60_000));

        assertThat(countStatements(() -> add(userId, items200(30_000)))).isEqualTo(200 + 11);
        assertThat(countStatements(() -> add(userId, items200(30_000)))).isEqualTo(12);

        assertThat(priceChecks(items200(30_000))).hasSize(200).containsOnly(USUALLY_60000);
        assertThat(records()).hasSize(200);
    }

    @Test
    @DisplayName("담은 뒤 목록을 다시 조회해도 담기 응답과 같은 보통 가격을 주고, 다른 회원의 상품에는 주지 않는다")
    void getItems_waitingPrice_hasUsualPrice() {
        recordUsualPrice();

        WishlistAddResult added = add(item("니트 블랙", 30_000, "2026-12-20"));

        assertThat(added.priceCheck()).isEqualTo(USUALLY_60000);
        assertThat(added.item().priceCheck()).isEqualTo(USUALLY_60000);
        assertThat(items(userId)).containsExactly(added.item());
        assertThat(items(otherUserId).getFirst().priceCheck()).isNull();
    }

    @Test
    @DisplayName("기다리는 상품과 아닌 상품이 섞여 있으면 기다리는 상품에만 자기 보통 가격을 준다")
    void getItems_mixedItems_onlyWaitingHaveUsualPrice() {
        recordUsualPrice();
        addWhenCaptured(otherUserId, item("바지", 100_000, "2026-12-01"));
        add(item("니트", 30_000, "2026-12-20"));
        add(item("니트 블랙", 59_000, "2026-12-19"));
        add(manualItem("니트 네이비", 30_000, "2026-12-18"));
        add(item("모자", 10_000, "2026-12-17"));
        add(item("바지", 10_000, "2026-12-16"));

        // 니트 블랙은 찍은 지 7일이 안 돼 기록됐으므로 니트의 보통 가격은 두 기록의 가운데다
        assertThat(items(userId))
                .extracting(WishlistItemResponse::name, WishlistItemResponse::priceCheck)
                .containsExactly(
                        tuple("니트", new PriceCheckResponse(59_500)),
                        tuple("니트 블랙", null),
                        tuple("니트 네이비", null),
                        tuple("모자", null),
                        tuple("바지", new PriceCheckResponse(100_000)));
    }

    @Test
    @DisplayName("확인하면 응답과 목록에서 보통 가격이 없어지고, 등급 할인과 예상가는 그대로다")
    void confirmPrice_waitingPrice_clearsPriceCheck() {
        recordUsualPrice();
        changeGrade(9);
        WishlistItemResponse waiting = add(item("니트", 30_000, "2026-12-20")).item();
        assertThat(items(userId)).containsExactly(waiting);

        WishlistItemResponse confirmed = wishlistService.confirmPrice(userId, waiting.id(), 30_000);

        assertThat(items(userId)).containsExactly(confirmed);
        assertThat(waiting.priceCheck()).isEqualTo(USUALLY_60000);
        assertThat(confirmed.priceCheck()).isNull();
        assertThat(List.of(waiting, confirmed))
                .extracting(
                        WishlistItemResponse::gradeDiscountAmount,
                        WishlistItemResponse::expectedPrice)
                .containsOnly(tuple(GRADE_DISCOUNT, 30_000 - GRADE_DISCOUNT));
    }

    @Test
    @DisplayName("본 가격이 달라 확인되지 않으면 응답과 목록에 보통 가격을 그대로 준다")
    void confirmPrice_otherPrice_keepsPriceCheck() {
        recordUsualPrice();
        Long itemId = add(item("니트", 30_000, "2026-12-20")).item().id();

        WishlistItemResponse unconfirmed = wishlistService.confirmPrice(userId, itemId, 29_000);

        assertThat(unconfirmed.priceCheck()).isEqualTo(USUALLY_60000);
        assertThat(items(userId)).containsExactly(unconfirmed);
    }

    @Test
    @DisplayName("이름·메모·고정만 고치면 보통 가격이 남고, 판매가를 고치면 응답과 목록에서 없어진다")
    void update_waitingPrice_clearsPriceCheckOnlyOnPriceChange() {
        recordUsualPrice();
        changeGrade(9);
        Long itemId = add(item("니트", 30_000, "2026-12-20")).item().id();

        WishlistItemResponse renamed =
                wishlistService.update(
                        userId, itemId, new WishlistUpdateRequest("내 니트", null, "메모", true, null));

        assertThat(renamed.name()).isEqualTo("내 니트");
        assertThat(renamed.priceCheck()).isEqualTo(USUALLY_60000);
        assertThat(renamed.gradeDiscountAmount()).isEqualTo(GRADE_DISCOUNT);
        assertThat(renamed.expectedPrice()).isEqualTo(30_000 - GRADE_DISCOUNT);
        assertThat(items(userId)).containsExactly(renamed);

        WishlistItemResponse repriced = wishlistService.update(userId, itemId, price(31_000));

        assertThat(repriced.priceCheck()).isNull();
        assertThat(items(userId)).containsExactly(repriced);
    }

    @Test
    @DisplayName("기다리는 동안 견줄 기록이 180일을 넘겨 없어지면 보통 가격을 주지 않는다")
    void getItems_recordsExpired_hasNoPriceCheck() {
        recordUsualPrice();
        WishlistItemResponse waiting = add(item("니트", 30_000, "2026-12-20")).item();
        clock.set(Instant.parse("2027-06-01T03:00:00Z"));

        assertThat(waiting.priceCheck()).isEqualTo(USUALLY_60000);
        assertThat(items(userId).getFirst().priceCheck()).isNull();
    }

    @Test
    @DisplayName("기다리는 상품에 더 오래된 캡처를 보내면 그 캡처는 묻지 않지만 상품은 계속 보통 가격을 준다")
    void add_olderCaptureWhileWaiting_itemKeepsPriceCheck() {
        recordUsualPrice();
        add(item("니트", 30_000, "2026-12-20"));

        WishlistAddResult older = add(item("니트", 6_000, "2026-12-19"));

        assertThat(older.priceCheck()).isNull();
        assertThat(older.item().priceCheck()).isEqualTo(USUALLY_60000);
        assertThat(items(userId)).containsExactly(older.item());
    }

    @Test
    @DisplayName("한 요청에서 같은 상품의 가격이 뒤에서 바뀌면, 앞 결과의 상품에는 보통 가격을 주지 않는다")
    void add_sameProductSeveralTimes_onlyCurrentPriceHasPriceCheck() {
        recordUsualPrice();

        List<WishlistAddResult> results =
                add(
                        userId,
                        item("니트", 29_000, "2026-12-20"),
                        item("니트", 28_000, "2026-12-21"),
                        item("니트", 27_000, "2026-12-19"));

        assertThat(results)
                .extracting(result -> result.item().priceCheck())
                .containsExactly(null, USUALLY_60000, USUALLY_60000);
        assertThat(results)
                .extracting(WishlistAddResult::priceCheck)
                .containsExactly(null, USUALLY_60000, null);
        assertThat(items(userId)).containsExactly(results.getLast().item());
    }

    @Test
    @DisplayName("같은 요청의 다른 색이 기록돼 보통 가격이 바뀌면, item에는 목록과 같은 바뀐 보통 가격을 준다")
    void add_otherColorRecordedTogether_itemMatchesList() {
        recordUsualPrice();

        List<WishlistAddResult> results =
                add(
                        userId,
                        item("니트 블랙", 30_000, "2026-12-20"),
                        item("니트 네이비", 58_000, "2026-12-19"));

        assertThat(results.getFirst().priceCheck()).isEqualTo(USUALLY_60000);
        assertThat(results.getFirst().item().priceCheck())
                .isEqualTo(new PriceCheckResponse(59_000));
        assertThat(items(userId))
                .containsExactlyElementsOf(results.stream().map(WishlistAddResult::item).toList());
    }

    @Test
    @DisplayName("목록은 기다리는 상품이 없으면 SQL 4번, 있으면 상품 수와 관계없이 5번이다")
    void getItems_waitingItems_addsOneStatement() {
        add(otherUserId, items200(60_000));
        add(item("상품 0", 60_000, "2026-12-20"));
        assertThat(countStatements(() -> items(userId))).isEqualTo(4);

        add(item("상품 1", 30_000, "2026-12-20"));
        assertThat(countStatements(() -> items(userId))).isEqualTo(5);

        add(userId, items200(30_000));
        assertThat(items(userId)).filteredOn(item -> item.priceCheck() != null).hasSize(199);
        assertThat(countStatements(() -> items(userId))).isEqualTo(5);
    }

    private void recordUsualPrice() {
        addWhenCaptured(otherUserId, item("니트", 60_000, "2026-12-01"));
    }

    private Long createUser() {
        return jdbc.queryForObject(
                "insert into users (created_at, updated_at) values (now(), now()) returning id",
                Long.class);
    }

    private void changeGrade(int grade) {
        jdbc.update("update users set musinsa_grade = ? where id = ?", grade, userId);
    }

    private WishlistAddResult add(WishlistAddItemRequest item) {
        return add(userId, item).getFirst();
    }

    private List<WishlistAddResult> add(Long owner, WishlistAddItemRequest... items) {
        return wishlistService.add(owner, new WishlistAddRequest(Arrays.asList(items))).results();
    }

    /** 며칠 지난 캡처는 기록되지 않으므로, 캡처한 때로 시계를 돌려 담는다. */
    private void addWhenCaptured(Long owner, WishlistAddItemRequest item) {
        Instant now = clock.instant();
        clock.set(item.capturedAt());
        add(owner, item);
        clock.set(now);
    }

    private List<PriceCheckResponse> priceChecks(WishlistAddItemRequest... items) {
        return add(userId, items).stream().map(WishlistAddResult::priceCheck).toList();
    }

    private List<WishlistItemResponse> items(Long owner) {
        return wishlistService.getItems(owner).items();
    }

    private static WishlistUpdateRequest price(int salePrice) {
        return new WishlistUpdateRequest(null, salePrice, null, null, null);
    }

    // 한국 시각으로 그날 오전에 캡처한 것으로 본다
    private static WishlistAddItemRequest item(String name, int salePrice, String day) {
        return itemAt(name, salePrice, Instant.parse(day + "T01:00:00Z"));
    }

    private static WishlistAddItemRequest itemAt(String name, int salePrice, Instant capturedAt) {
        return new WishlistAddItemRequest(
                "브랜드", name, null, null, salePrice, null, capturedAt, false, false);
    }

    private static WishlistAddItemRequest manualItem(String name, int salePrice, String day) {
        return new WishlistAddItemRequest(
                "브랜드",
                name,
                null,
                null,
                salePrice,
                null,
                Instant.parse(day + "T01:00:00Z"),
                true,
                false);
    }

    private static WishlistAddItemRequest[] items200(int salePrice) {
        return IntStream.range(0, 200)
                .mapToObj(n -> item("상품 " + n, salePrice, "2026-12-20"))
                .toArray(WishlistAddItemRequest[]::new);
    }

    private List<Integer> recordedPrices(Long owner, Long itemId) {
        return priceRecordService.getPriceRecords(owner, itemId).records().stream()
                .map(WishlistPriceRecordResponse::salePrice)
                .toList();
    }

    private List<Tuple> addedDays(Long itemId) {
        return priceRecordService.getPriceRecords(userId, itemId).records().stream()
                .map(record -> tuple(record.salePrice(), record.isAddedDay()))
                .toList();
    }

    private List<String> records() {
        return jdbc.queryForList(
                "select concat_ws(' ', captured_on, sale_price,"
                        + " coalesce(coupon_price::text, 'null'), source)"
                        + " from price_records order by captured_on, sale_price, source",
                String.class);
    }

    private long countStatements(Runnable request) {
        Statistics statistics = entityManagerFactory.unwrap(SessionFactory.class).getStatistics();
        statistics.setStatisticsEnabled(true);
        statistics.clear();
        try {
            request.run();
            return statistics.getPrepareStatementCount();
        } finally {
            statistics.setStatisticsEnabled(false);
        }
    }
}
