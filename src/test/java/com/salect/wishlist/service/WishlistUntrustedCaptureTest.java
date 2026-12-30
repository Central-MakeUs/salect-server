package com.salect.wishlist.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.salect.support.MutableClock;
import com.salect.support.ServiceDbTest;
import com.salect.wishlist.dto.PriceCheckResponse;
import com.salect.wishlist.dto.WishlistAddItemRequest;
import com.salect.wishlist.dto.WishlistAddRequest;
import com.salect.wishlist.dto.WishlistAddResult;
import com.salect.wishlist.dto.WishlistAddStatus;
import com.salect.wishlist.dto.WishlistItemResponse;
import com.salect.wishlist.dto.WishlistPriceRecordResponse;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;

/** 오래됐거나, 찍은 날짜를 모르거나, 편집한 캡처의 가격이 공용 가격 기록에 들어가지 않는지 실제 PostgreSQL에서 확인한다. */
@ServiceDbTest
@Import(WishlistServiceTest.Services.class)
class WishlistUntrustedCaptureTest {

    private static final Instant NOW = Instant.parse("2026-12-23T03:00:00Z");
    private static final Instant YESTERDAY = NOW.minus(Duration.ofDays(1));
    private static final Instant SEVEN_DAYS_AGO = NOW.minus(Duration.ofDays(7));
    private static final Instant TOO_OLD = SEVEN_DAYS_AGO.minus(1, ChronoUnit.MICROS);

    @Autowired private WishlistService wishlistService;
    @Autowired private WishlistPriceRecordService priceRecordService;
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

    static Stream<WishlistAddItemRequest> untrustedOutliers() {
        return Stream.of(
                captured(30_000, TOO_OLD), captured(30_000, null), edited(30_000, YESTERDAY));
    }

    @Test
    @DisplayName("찍은 지 정확히 7일이면 기록한다")
    void add_capturedSevenDaysAgo_isRecorded() {
        add(captured(50_000, SEVEN_DAYS_AGO));

        assertThat(records()).containsExactly("2026-12-16 50000 USER_CAPTURE");
    }

    @Test
    @DisplayName("7일에서 1마이크로초라도 지난 캡처는 담기만 하고 기록하지 않는다")
    void add_capturedOverSevenDaysAgo_isNotRecorded() {
        WishlistAddResult result = add(captured(50_000, TOO_OLD));

        assertThat(result.status()).isEqualTo(WishlistAddStatus.ADDED);
        assertThat(result.item().salePrice()).isEqualTo(50_000);
        assertThat(records()).isEmpty();
    }

    @Test
    @DisplayName("찍은 날짜를 모르는 캡처는 지금 담은 것으로 보고 기록하지 않는다")
    void add_unknownCapturedAt_isAddedNowWithoutRecord() {
        WishlistAddResult result = add(captured(50_000, null));

        assertThat(result.status()).isEqualTo(WishlistAddStatus.ADDED);
        assertThat(result.item().addedAt()).isEqualTo(NOW);
        assertThat(records()).isEmpty();
    }

    @Test
    @DisplayName("찍은 날짜를 모르는 캡처는 이미 담긴 상품의 가격을 바꾸고, 그 뒤의 캡처가 다시 바꿀 수 있다")
    void add_unknownCapturedAt_isComparedAsNow() {
        add(captured(50_000, YESTERDAY));

        assertThat(add(captured(49_000, null)).previousSalePrice()).isEqualTo(50_000);

        clock.advance(Duration.ofMinutes(1));
        assertThat(add(captured(48_000, clock.instant())).previousSalePrice()).isEqualTo(49_000);
    }

    @Test
    @DisplayName("편집한 캡처는 담기만 하고 기록하지 않는다")
    void add_edited_isNotRecorded() {
        assertThat(add(edited(50_000, YESTERDAY)).status()).isEqualTo(WishlistAddStatus.ADDED);

        assertThat(records()).isEmpty();
    }

    @Test
    @DisplayName("한 요청에 섞여 있으면 믿을 수 있는 캡처만 기록한다")
    void add_mixedItems_recordsOnlyTrusted() {
        List<WishlistAddResult> results =
                add(
                        userId,
                        captured("오래된 니트", 10_000, TOO_OLD),
                        captured("니트", 20_000, YESTERDAY),
                        captured("날짜 없는 니트", 30_000, null));

        assertThat(results)
                .extracting(WishlistAddResult::status)
                .containsOnly(WishlistAddStatus.ADDED);
        assertThat(records()).containsExactly("2026-12-22 20000 USER_CAPTURE");
    }

    @ParameterizedTest
    @MethodSource("untrustedOutliers")
    @DisplayName("이상한 가격이면 똑같이 묻고, 확인하면 대기만 풀리고 기록하지 않는다")
    void confirmPrice_untrustedOutlier_stopsAskingWithoutRecord(WishlistAddItemRequest request) {
        // 캡처보다 나중에 본 가격이 있으면 묻지 않고 그 가격을 따라가므로, 가장 오래된 캡처보다 먼저 기록한다
        Instant beforeAll = TOO_OLD.minus(Duration.ofDays(1));
        clock.set(beforeAll);
        add(otherUserId, captured(60_000, beforeAll));
        clock.set(NOW);
        List<String> before = records();

        WishlistAddResult result = add(request);
        assertThat(result.priceCheck()).isEqualTo(new PriceCheckResponse(60_000));
        assertThat(isWaiting()).isTrue();
        wishlistService.confirmPrice(userId, result.item().id(), 30_000);

        assertThat(isWaiting()).isFalse();
        assertThat(records()).isEqualTo(before);
    }

    @Test
    @DisplayName("담을 때 믿을 수 있던 캡처는 7일이 지난 뒤에 확인하거나 다시 보내도 기록한다")
    void confirmPrice_trustedOutlierAfterSevenDays_isRecorded() {
        recordUsualPrice();
        WishlistAddItemRequest request = captured(30_000, YESTERDAY);
        Long itemId = add(request).item().id();
        clock.advance(Duration.ofDays(8));

        assertThat(add(request).priceCheck()).isEqualTo(new PriceCheckResponse(60_000));
        wishlistService.confirmPrice(userId, itemId, 30_000);

        assertThat(records()).contains("2026-12-22 30000 USER_CONFIRMED");
    }

    @Test
    @DisplayName("기록하지 않은 상품을 믿을 수 있는 캡처로 다시 담으면 그 가격은 기록된다")
    void add_trustedAfterUntrusted_isRecorded() {
        add(edited(50_000, YESTERDAY));

        add(captured(49_000, NOW));

        assertThat(records()).containsExactly("2026-12-23 49000 USER_CAPTURE");
    }

    @Test
    @DisplayName("편집한 이상 가격 뒤에 믿을 수 있는 이상 가격을 담고 확인하면 기록한다")
    void confirmPrice_trustedAfterUntrusted_isRecorded() {
        recordUsualPrice();
        add(edited(30_000, YESTERDAY));

        Long itemId = add(captured(29_000, NOW)).item().id();
        wishlistService.confirmPrice(userId, itemId, 29_000);

        assertThat(records()).contains("2026-12-23 29000 USER_CONFIRMED");
    }

    @Test
    @DisplayName("믿을 수 있는 이상 가격 뒤에 편집한 이상 가격을 담고 확인하면 기록하지 않는다")
    void confirmPrice_untrustedAfterTrusted_isNotRecorded() {
        recordUsualPrice();
        List<String> before = records();
        add(captured(30_000, YESTERDAY));

        Long itemId = add(edited(29_000, NOW)).item().id();
        wishlistService.confirmPrice(userId, itemId, 29_000);

        assertThat(records()).isEqualTo(before);
    }

    @Test
    @DisplayName("늦게 온 옛 캡처가 가격을 바꾸지 않으면, 확인할 때도 지금 가격의 판단을 쓴다")
    void confirmPrice_afterOlderUntrustedCapture_isRecorded() {
        recordUsualPrice();
        Long itemId = add(captured(30_000, YESTERDAY)).item().id();

        add(captured(29_000, TOO_OLD));
        wishlistService.confirmPrice(userId, itemId, 30_000);

        assertThat(records()).contains("2026-12-22 30000 USER_CONFIRMED");
    }

    @Test
    @DisplayName("기록하지 않은 가격은 담은 날이라고 다른 회원의 기록에 붙이지 않고, 확인한 뒤에도 그대로다")
    void getPriceRecords_untrustedCapture_doesNotMarkOthersRecord() {
        recordUsualPrice();
        Long itemId = add(edited(30_000, YESTERDAY)).item().id();
        assertThat(addedDays(itemId)).containsExactly(false);

        wishlistService.confirmPrice(userId, itemId, 30_000);

        assertThat(addedDays(itemId)).containsExactly(false);
    }

    @Test
    @DisplayName("기록하지 않은 가격도 기존 기록과 비교해 주지만, 다른 회원의 비교에는 나오지 않는다")
    void add_untrustedCapture_affectsOnlyOwnComparison() {
        recordUsualPrice();
        WishlistItemResponse othersBefore =
                add(otherUserId, captured(58_000, NOW)).getFirst().item();

        WishlistAddResult mine = add(edited(50_000, NOW));

        assertThat(mine.item().priceComparison().lowestPrice()).isEqualTo(58_000);
        assertThat(wishlistService.getItems(otherUserId).items()).containsExactly(othersBefore);
    }

    // 믿을 수 없는 캡처들과 같은 한국 날짜에 다른 회원의 기록을 하나 둔다
    private void recordUsualPrice() {
        add(otherUserId, captured(60_000, YESTERDAY));
    }

    private Long createUser() {
        return jdbc.queryForObject(
                "insert into users (created_at, updated_at) values (now(), now()) returning id",
                Long.class);
    }

    private WishlistAddResult add(WishlistAddItemRequest item) {
        return add(userId, item).getFirst();
    }

    private List<WishlistAddResult> add(Long owner, WishlistAddItemRequest... items) {
        return wishlistService.add(owner, new WishlistAddRequest(Arrays.asList(items))).results();
    }

    private static WishlistAddItemRequest captured(int salePrice, Instant capturedAt) {
        return captured("니트", salePrice, capturedAt);
    }

    private static WishlistAddItemRequest captured(String name, int salePrice, Instant capturedAt) {
        return new WishlistAddItemRequest(
                "브랜드", name, null, null, salePrice, null, capturedAt, false, false);
    }

    private static WishlistAddItemRequest edited(int salePrice, Instant capturedAt) {
        return new WishlistAddItemRequest(
                "브랜드", "니트", null, null, salePrice, null, capturedAt, false, true);
    }

    private boolean isWaiting() {
        return jdbc.queryForObject(
                "select is_price_check_needed from wishlist_items where user_id = ?",
                Boolean.class,
                userId);
    }

    private List<Boolean> addedDays(Long itemId) {
        return priceRecordService.getPriceRecords(userId, itemId).records().stream()
                .map(WishlistPriceRecordResponse::isAddedDay)
                .toList();
    }

    private List<String> records() {
        return jdbc.queryForList(
                "select concat_ws(' ', captured_on, sale_price, source)"
                        + " from price_records order by captured_on, sale_price, source",
                String.class);
    }
}
