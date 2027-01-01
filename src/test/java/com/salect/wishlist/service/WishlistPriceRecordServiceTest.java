package com.salect.wishlist.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;

import com.salect.global.error.BusinessException;
import com.salect.global.error.ErrorCode;
import com.salect.product.domain.PriceLevel;
import com.salect.product.domain.PriceReliability;
import com.salect.product.repository.PriceRecordRepository;
import com.salect.product.service.PriceHistoryService;
import com.salect.support.MutableClock;
import com.salect.support.ServiceDbTest;
import com.salect.wishlist.dto.PriceComparisonResponse;
import com.salect.wishlist.dto.WishlistAddItemRequest;
import com.salect.wishlist.dto.WishlistAddRequest;
import com.salect.wishlist.dto.WishlistAddResult;
import com.salect.wishlist.dto.WishlistItemResponse;
import com.salect.wishlist.dto.WishlistPriceRangeResponse;
import com.salect.wishlist.dto.WishlistPriceRecordResponse;
import com.salect.wishlist.dto.WishlistPriceRecordsResponse;
import com.salect.wishlist.dto.WishlistUpdateRequest;
import jakarta.persistence.EntityManagerFactory;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.stream.Stream;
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

/** 가격 기록을 묶고 비교하는 규칙을 실제 PostgreSQL에서 확인한다. */
@ServiceDbTest
@Import(WishlistServiceTest.Services.class)
class WishlistPriceRecordServiceTest {

    private static final PriceComparisonResponse INSUFFICIENT =
            new PriceComparisonResponse(PriceReliability.INSUFFICIENT, null, null, null);

    @Autowired private WishlistPriceRecordService priceRecordService;
    @Autowired private WishlistService wishlistService;
    @Autowired private WishlistItemFinder wishlistItemFinder;
    @Autowired private CartCouponFinder cartCouponFinder;
    @Autowired private PriceRecordRepository priceRecordRepository;
    @Autowired private MutableClock clock;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private EntityManagerFactory entityManagerFactory;

    private Long userId;
    private Long otherUserId;

    @BeforeEach
    void setUp() {
        clock.set(Instant.parse("2026-12-23T03:00:00Z"));
        jdbc.update("truncate events restart identity cascade");
        userId = createUser();
        otherUserId = createUser();
    }

    @Test
    @DisplayName("색이 다른 네 기록을 합쳐 최저·최고·할인율과 기록별 변화를 준다")
    void getPriceRecords_fourRecordsOfTwoColors_comparesAll() {
        add(otherUserId, "니트 블랙", 66_000, "2026-10-14");
        add(otherUserId, "니트 네이비", 39_000, "2026-11-02");
        add(otherUserId, "니트 네이비", 49_000, "2026-12-02");
        Long itemId = add(userId, "니트 블랙", 60_000, "2026-12-16").id();

        assertThat(priceRecordService.getPriceRecords(userId, itemId))
                .isEqualTo(
                        new WishlistPriceRecordsResponse(
                                PriceReliability.SUFFICIENT,
                                4,
                                39_000,
                                LocalDate.parse("2026-11-02"),
                                "네이비",
                                66_000,
                                LocalDate.parse("2026-10-14"),
                                "블랙",
                                -54,
                                PriceLevel.EXPENSIVE,
                                new WishlistPriceRangeResponse(39_000, "네이비", 66_000, "블랙"),
                                true,
                                List.of(
                                        new WishlistPriceRecordResponse(
                                                LocalDate.parse("2026-12-16"),
                                                60_000,
                                                "블랙",
                                                11_000,
                                                true,
                                                false,
                                                false),
                                        new WishlistPriceRecordResponse(
                                                LocalDate.parse("2026-12-02"),
                                                49_000,
                                                "네이비",
                                                10_000,
                                                false,
                                                false,
                                                false),
                                        new WishlistPriceRecordResponse(
                                                LocalDate.parse("2026-11-02"),
                                                39_000,
                                                "네이비",
                                                -27_000,
                                                false,
                                                true,
                                                false),
                                        new WishlistPriceRecordResponse(
                                                LocalDate.parse("2026-10-14"),
                                                66_000,
                                                "블랙",
                                                null,
                                                false,
                                                false,
                                                true)),
                                null));
    }

    @Test
    @DisplayName("혼자 한 번 담은 상품은 INSUFFICIENT이고 비교 값 없이 기록 1건만 보인다")
    void getPriceRecords_singleRecord_isInsufficient() {
        WishlistItemResponse item = add(userId, "니트", 60_000, "2026-12-16");

        assertThat(item.priceComparison()).isEqualTo(INSUFFICIENT);
        assertThat(priceRecordService.getPriceRecords(userId, item.id()))
                .isEqualTo(
                        new WishlistPriceRecordsResponse(
                                PriceReliability.INSUFFICIENT,
                                1,
                                null,
                                null,
                                null,
                                null,
                                null,
                                null,
                                null,
                                null,
                                null,
                                false,
                                List.of(
                                        new WishlistPriceRecordResponse(
                                                LocalDate.parse("2026-12-16"),
                                                60_000,
                                                null,
                                                null,
                                                true,
                                                false,
                                                false)),
                                null));
    }

    @Test
    @DisplayName("어제 62,500원이던 상품을 오늘 60,000원에 담으면 최저가보다 4% 낮다")
    void add_cheaperThanLowest_hasPositiveDiscountRate() {
        add(otherUserId, "니트", 62_500, "2026-12-22");

        WishlistItemResponse item = add(userId, "니트", 60_000, "2026-12-23");

        PriceComparisonResponse expected =
                new PriceComparisonResponse(
                        PriceReliability.OBSERVED, 62_500, LocalDate.parse("2026-12-22"), 4);
        assertThat(item.priceComparison()).isEqualTo(expected);
        assertThat(comparisons(userId)).containsExactly(expected);
    }

    @Test
    @DisplayName("브랜드가 다르거나 없으면 색만 달라도 기록을 합치지 않는다")
    void getPriceRecords_otherBrand_isNotMerged() {
        add(otherUserId, item("다른 브랜드", "니트 네이비", 50_000, null, "2026-12-20", false));
        add(otherUserId, item(null, "니트 그린", 50_000, null, "2026-12-20", false));
        Long branded = add(userId, "니트 블랙", 60_000, "2026-12-21").id();
        Long unbranded = add(userId, item(null, "니트 블랙", 60_000, null, "2026-12-21", false)).id();

        assertThat(priceRecordService.getPriceRecords(userId, branded).recordCount()).isEqualTo(1);
        assertThat(priceRecordService.getPriceRecords(userId, unbranded).recordCount())
                .isEqualTo(1);
    }

    @Test
    @DisplayName("같은 날 두 색을 같은 가격에 담으면 한 건으로 보고 각자 자기 상품의 색을 보여 준다")
    void getPriceRecords_sameDaySamePrice_isOneRecordWithOwnColor() {
        Long navy = add(otherUserId, "니트 네이비", 50_000, "2026-12-20").id();
        Long black = add(userId, "니트 블랙", 50_000, "2026-12-20").id();

        WishlistPriceRecordsResponse mine = priceRecordService.getPriceRecords(userId, black);
        WishlistPriceRecordsResponse others = priceRecordService.getPriceRecords(otherUserId, navy);

        assertThat(mine.reliability()).isEqualTo(PriceReliability.INSUFFICIENT);
        assertThat(mine.isOtherColorIncluded()).isFalse();
        assertThat(mine.records())
                .extracting(WishlistPriceRecordResponse::colorName)
                .containsExactly("블랙");
        assertThat(others.records())
                .extracting(WishlistPriceRecordResponse::colorName)
                .containsExactly("네이비");
    }

    @Test
    @DisplayName("쿠폰가만 다른 기록은 한 건이다")
    void getPriceRecords_onlyCouponDiffers_isOneRecord() {
        add(otherUserId, item("브랜드", "니트", 50_000, 45_000, "2026-12-20", false));
        Long itemId = add(userId, "니트", 50_000, "2026-12-20").id();

        assertThat(priceRecordService.getPriceRecords(userId, itemId).recordCount()).isEqualTo(1);
    }

    @Test
    @DisplayName("영문 대소문자만 다른 색은 다른 색상 기록으로 보지 않고, 색을 모르는 기록은 다른 색상으로 본다")
    void getPriceRecords_isOtherColorIncluded_comparesColorNames() {
        add(otherUserId, "니트 BLACK", 50_000, "2026-12-20");
        Long itemId = add(userId, "니트 Black", 50_000, "2026-12-21").id();
        assertThat(priceRecordService.getPriceRecords(userId, itemId).isOtherColorIncluded())
                .isFalse();

        add(otherUserId, "니트", 50_000, "2026-12-22");
        assertThat(priceRecordService.getPriceRecords(userId, itemId).isOtherColorIncluded())
                .isTrue();
    }

    @Test
    @DisplayName("가격을 고치면 내 비교만 바뀌고 가격 기록과 다른 회원의 응답은 그대로다")
    void update_salePrice_changesOnlyOwnComparison() {
        add(otherUserId, "니트", 50_000, "2026-12-20");
        Long others = add(otherUserId, "니트", 40_000, "2026-12-21").id();
        Long mine = add(userId, "니트", 40_000, "2026-12-21").id();
        WishlistPriceRecordsResponse othersBefore =
                priceRecordService.getPriceRecords(otherUserId, others);

        WishlistItemResponse updated =
                wishlistService.update(
                        userId, mine, new WishlistUpdateRequest(null, 30_000, null, null, null));

        assertThat(updated.priceComparison())
                .isEqualTo(
                        new PriceComparisonResponse(
                                PriceReliability.OBSERVED,
                                40_000,
                                LocalDate.parse("2026-12-21"),
                                25));
        assertThat(priceRecordService.getPriceRecords(userId, mine).discountRate()).isEqualTo(25);
        assertThat(priceRecordService.getPriceRecords(otherUserId, others)).isEqualTo(othersBefore);
        assertThat(jdbc.queryForObject("select count(*) from price_records", Integer.class))
                .isEqualTo(2);
    }

    @Test
    @DisplayName("180일 전 기록은 쓰고 181일 전 기록은 쓰지 않는다. 날짜는 한국 자정에 바뀐다")
    void getPriceRecords_window_is180KoreanDays() {
        clock.set(Instant.parse("2026-12-23T14:59:59Z"));
        add(otherUserId, "니트", 50_000, "2026-06-25");
        add(otherUserId, "니트", 51_000, "2026-06-26");
        Long itemId = add(userId, "니트", 60_000, "2026-12-23").id();

        assertThat(recordedDays(itemId)).containsExactly("2026-12-23", "2026-06-26");
        assertThat(comparisons(userId).getFirst().lowestPrice()).isEqualTo(51_000);

        clock.advance(Duration.ofSeconds(1));

        assertThat(recordedDays(itemId)).containsExactly("2026-12-23");
        assertThat(comparisons(userId)).containsExactly(INSUFFICIENT);
    }

    @Test
    @DisplayName("상세를 조회하는 도중에 한국 자정이 지나도 비교와 기록은 같은 기준일을 쓴다")
    void getPriceRecords_midnightPasses_usesOneFirstDay() {
        clock.set(Instant.parse("2026-12-23T14:59:59Z"));
        add(otherUserId, "니트", 51_000, "2026-06-26");
        Long itemId = add(userId, "니트", 60_000, "2026-12-23").id();

        WishlistPriceRecordsResponse response = getPriceRecordsWhileMidnightPasses(itemId);

        assertThat(response.recordCount()).isEqualTo(2);
        assertThat(response.records()).hasSize(2);
    }

    @Test
    @DisplayName("상세를 조회하는 도중에 한국 자정이 지나도 쿠폰과 가격 기록은 같은 날짜로 본다")
    void getPriceRecords_midnightPasses_usesSameDayForCoupon() {
        clock.set(Instant.parse("2026-12-23T14:59:59Z"));
        add(otherUserId, "니트", 51_000, "2026-06-26");
        Long itemId = add(userId, "니트", 60_000, "2026-12-23").id();
        jdbc.update(
                "insert into owned_coupons (user_id, name, discount_amount, valid_until,"
                        + " created_at, updated_at)"
                        + " values (?, '오늘까지 쿠폰', 1000, date '2026-12-23', now(), now())",
                userId);

        WishlistPriceRecordsResponse response = getPriceRecordsWhileMidnightPasses(itemId);

        assertThat(response.recordCount()).isEqualTo(2);
        assertThat(response.cartCoupon()).isNotNull();
    }

    @Test
    @DisplayName("지금 가격과 같은 기록은 한국 날짜로 찾아 비교에서 뺀다")
    void compare_currentRecord_isExcludedByKoreanDate() {
        Instant midnight = Instant.parse("2026-12-20T15:00:00Z");
        add(otherUserId, itemAt("니트", 50_000, midnight.minusSeconds(1)));

        WishlistItemResponse item = add(userId, itemAt("니트", 50_000, midnight));

        assertThat(item.priceComparison())
                .isEqualTo(
                        new PriceComparisonResponse(
                                PriceReliability.OBSERVED,
                                50_000,
                                LocalDate.parse("2026-12-20"),
                                0));
        assertThat(priceRecordService.getPriceRecords(userId, item.id()).records())
                .extracting(
                        record -> record.recordedOn().toString(),
                        WishlistPriceRecordResponse::isAddedDay)
                .containsExactly(tuple("2026-12-21", true), tuple("2026-12-20", false));
    }

    @ParameterizedTest
    @CsvSource({
        "2026-12-08 2026-12-22, OBSERVED",
        "2026-12-09 2026-12-15 2026-12-22, OBSERVED",
        "2026-12-08 2026-12-15 2026-12-22, SUFFICIENT",
        "2026-12-08 2026-12-08 2026-12-22, OBSERVED",
        "2026-12-20 2026-12-21 2026-12-22 2026-12-23, OBSERVED"
    })
    @DisplayName("서로 다른 날 3일 이상이고 처음과 마지막이 14일 이상 떨어져야 SUFFICIENT다")
    void compare_reliability_needsDaysAndPeriod(String days, PriceReliability expected) {
        int price = 50_000;
        for (String day : days.split(" ")) {
            add(userId, "니트", price++, day);
        }

        assertThat(comparisons(userId).getFirst().reliability()).isEqualTo(expected);
    }

    @Test
    @DisplayName("최저가와 최고가가 여러 날이면 가장 최근 기록 하나에만 표시한다")
    void getPriceRecords_tiedPrices_marksMostRecent() {
        add(otherUserId, "니트", 40_000, "2026-12-01");
        add(otherUserId, "니트", 70_000, "2026-12-02");
        add(otherUserId, "니트", 40_000, "2026-12-03");
        add(otherUserId, "니트", 70_000, "2026-12-04");
        Long itemId = add(userId, "니트", 50_000, "2026-12-05").id();

        WishlistPriceRecordsResponse response = priceRecordService.getPriceRecords(userId, itemId);

        assertThat(response.lowestRecordedOn()).isEqualTo("2026-12-03");
        assertThat(response.highestRecordedOn()).isEqualTo("2026-12-04");
        assertThat(response.records())
                .filteredOn(WishlistPriceRecordResponse::isLowest)
                .extracting(record -> record.recordedOn().toString())
                .containsExactly("2026-12-03");
        assertThat(response.records())
                .filteredOn(WishlistPriceRecordResponse::isHighest)
                .extracting(record -> record.recordedOn().toString())
                .containsExactly("2026-12-04");
    }

    @Test
    @DisplayName("지금 가격이 가장 싸면 비교는 이전 기록과 하고, 최저 표시와 범위에는 지금 가격이 나온다")
    void getPriceRecords_currentIsCheapest_marksCurrentAsLowest() {
        add(otherUserId, "니트 네이비", 70_000, "2026-12-01");
        add(otherUserId, "니트 네이비", 62_500, "2026-12-02");
        Long itemId = add(userId, "니트 블랙", 60_000, "2026-12-05").id();

        WishlistPriceRecordsResponse response = priceRecordService.getPriceRecords(userId, itemId);

        assertThat(response.lowestPrice()).isEqualTo(62_500);
        assertThat(response.lowestRecordedOn()).isEqualTo("2026-12-02");
        assertThat(response.lowestColorName()).isEqualTo("네이비");
        assertThat(response.discountRate()).isEqualTo(4);
        assertThat(response.priceRange())
                .isEqualTo(new WishlistPriceRangeResponse(60_000, "블랙", 70_000, "네이비"));
        assertThat(lowestDays(response)).containsExactly("2026-12-05");
        assertThat(highestDays(response)).containsExactly("2026-12-01");
    }

    @Test
    @DisplayName("지금 가격이 가장 비싸면 비교용 최고가는 이전 기록이고, 최고 표시와 범위에는 지금 가격이 나온다")
    void getPriceRecords_currentIsMostExpensive_marksCurrentAsHighest() {
        add(otherUserId, "니트 네이비", 50_000, "2026-12-01");
        add(otherUserId, "니트 네이비", 62_500, "2026-12-02");
        Long itemId = add(userId, "니트 블랙", 70_000, "2026-12-05").id();

        WishlistPriceRecordsResponse response = priceRecordService.getPriceRecords(userId, itemId);

        assertThat(response.highestPrice()).isEqualTo(62_500);
        assertThat(response.highestRecordedOn()).isEqualTo("2026-12-02");
        assertThat(response.highestColorName()).isEqualTo("네이비");
        assertThat(response.discountRate()).isEqualTo(-40);
        assertThat(response.priceRange())
                .isEqualTo(new WishlistPriceRangeResponse(50_000, "네이비", 70_000, "블랙"));
        assertThat(lowestDays(response)).containsExactly("2026-12-01");
        assertThat(highestDays(response)).containsExactly("2026-12-05");
    }

    @ParameterizedTest
    @CsvSource({
        "30000, 30000, 블랙, 60000, 그린",
        "90000, 50000, 네이비, 90000, 블랙",
        "50000, 50000, 네이비, 60000, 그린",
        "60000, 50000, 네이비, 60000, 그린"
    })
    @DisplayName("지금 가격이 기록에 없으면 범위에만 내 색으로 넣고, 기록과 같은 가격이면 기록의 색을 쓴다. 표시는 기록 중에서 고른다")
    void getPriceRecords_currentIsNotRecorded_isOnlyInRange(
            int salePrice, int lowest, String lowestColor, int highest, String highestColor) {
        add(otherUserId, "니트 네이비", 50_000, "2026-12-01");
        add(otherUserId, "니트 그린", 60_000, "2026-12-02");
        Long itemId = add(userId, item("브랜드", "니트 블랙", salePrice, null, "2026-12-05", true)).id();
        wishlistService.update(
                userId, itemId, new WishlistUpdateRequest("내 옷 레드", null, null, null, null));

        WishlistPriceRecordsResponse response = priceRecordService.getPriceRecords(userId, itemId);

        assertThat(response.priceRange())
                .isEqualTo(
                        new WishlistPriceRangeResponse(lowest, lowestColor, highest, highestColor));
        assertThat(lowestDays(response)).containsExactly("2026-12-01");
        assertThat(highestDays(response)).containsExactly("2026-12-02");
    }

    @Test
    @DisplayName("지금 가격과 같은 가격의 기록이 더 최근에 있으면 그 기록에 표시하고 그 기록의 색을 쓴다")
    void getPriceRecords_newerRecordOfCurrentPrice_isMarked() {
        Long itemId = add(userId, "니트 블랙", 50_000, "2026-12-01").id();
        add(otherUserId, "니트 네이비", 50_000, "2026-12-05");
        add(otherUserId, "니트 그린", 50_000, "2026-12-03");

        WishlistPriceRecordsResponse response = priceRecordService.getPriceRecords(userId, itemId);

        assertThat(response.priceRange())
                .isEqualTo(new WishlistPriceRangeResponse(50_000, "네이비", 50_000, "네이비"));
        assertThat(lowestDays(response)).containsExactly("2026-12-05");
        assertThat(highestDays(response)).containsExactly("2026-12-05");
    }

    @Test
    @DisplayName("지금 가격의 기록이 같은 가격 중 가장 최근이면 그 기록에 표시하고 내 색을 쓴다")
    void getPriceRecords_currentIsNewestOfTiedPrices_isMarked() {
        add(otherUserId, "니트 네이비", 50_000, "2026-12-01");
        add(otherUserId, "니트 네이비", 60_000, "2026-12-02");
        Long itemId = add(userId, "니트 블랙", 50_000, "2026-12-05").id();

        WishlistPriceRecordsResponse response = priceRecordService.getPriceRecords(userId, itemId);

        assertThat(response.lowestRecordedOn()).isEqualTo("2026-12-01");
        assertThat(response.priceRange())
                .isEqualTo(new WishlistPriceRangeResponse(50_000, "블랙", 60_000, "네이비"));
        assertThat(lowestDays(response)).containsExactly("2026-12-05");
    }

    @Test
    @DisplayName("상세는 상품, 최근 가격, 비교, 가격 기록, 등급, 행사 쿠폰, 보유 쿠폰을 읽는 SQL 일곱 번으로 끝난다")
    void getPriceRecords_usesSevenStatements() {
        add(otherUserId, "니트 네이비", 62_500, "2026-12-01");
        Long itemId = add(userId, "니트 블랙", 60_000, "2026-12-05").id();

        assertThat(countStatements(itemId)).isEqualTo(7);
    }

    @Test
    @DisplayName("기록이 1건이라 INSUFFICIENT여도 SQL 일곱 번으로 끝난다")
    void getPriceRecords_insufficient_usesSevenStatements() {
        Long itemId = add(userId, "니트", 60_000, "2026-12-05").id();

        assertThat(countStatements(itemId)).isEqualTo(7);
    }

    @Test
    @DisplayName("SUFFICIENT면 보통 가격을 읽는 SQL이 한 번 더 나간다")
    void getPriceRecords_sufficient_usesEightStatements() {
        addUsually60000();
        Long itemId = addManual("니트", 60_000);

        assertThat(countStatements(itemId)).isEqualTo(8);
    }

    @ParameterizedTest
    @CsvSource({
        "54000, CHEAP",
        "54001, AVERAGE",
        "65999, AVERAGE",
        "66000, EXPENSIVE",
        "40000, CHEAP",
        "39999, CHEAP"
    })
    @DisplayName("직접 입력해 기록에 없는 가격도 보통 가격과 견줘 어느 편인지 준다")
    void getPriceRecords_manualInput_hasPriceLevel(int salePrice, PriceLevel expected) {
        addUsually60000();
        Long itemId = addManual("니트", salePrice);

        assertThat(priceLevel(itemId)).isEqualTo(expected);
    }

    @ParameterizedTest
    @CsvSource({"57999, CHEAP", "58000, AVERAGE"})
    @DisplayName("최저가보다 싸면 보통 가격과 10% 미만 차이여도 저렴한 편이고, 최저가와 같으면 보통 가격과 견준다")
    void getPriceRecords_belowLowest_isCheap(int salePrice, PriceLevel expected) {
        add(otherUserId, "니트", 58_000, "2026-12-01");
        add(otherUserId, "니트", 60_000, "2026-12-08");
        add(otherUserId, "니트", 62_000, "2026-12-15");
        Long itemId = addManual("니트", salePrice);

        assertThat(priceLevel(itemId)).isEqualTo(expected);
    }

    @Test
    @DisplayName("지금 가격의 기록도 보통 가격에 들어간다")
    void getPriceRecords_currentRecord_isCountedInUsualPrice() {
        addUsually60000();
        // 40,000, 60,000, 66,000, 80,000원의 중간값은 63,000원이다
        Long itemId = add(userId, "니트", 66_000, "2026-12-20").id();

        assertThat(priceLevel(itemId)).isEqualTo(PriceLevel.AVERAGE);
    }

    @ParameterizedTest
    @CsvSource({"30000, CHEAP", "120000, EXPENSIVE"})
    @DisplayName("확인을 기다리는 가격도 어느 편인지 준다")
    void getPriceRecords_waitingForConfirmation_hasPriceLevel(int salePrice, PriceLevel expected) {
        addUsually60000();
        WishlistItemResponse item = add(userId, "니트", salePrice, "2026-12-20");

        assertThat(item.priceCheck()).isNotNull();
        assertThat(priceLevel(item.id())).isEqualTo(expected);
    }

    @Test
    @DisplayName("기록한 기간이 짧아 OBSERVED면 최저가보다 싸도 어느 편인지 주지 않는다")
    void getPriceRecords_observed_hasNoPriceLevel() {
        add(otherUserId, "니트", 60_000, "2026-12-01");
        add(otherUserId, "니트", 60_000, "2026-12-08");
        Long itemId = addManual("니트", 50_000);

        WishlistPriceRecordsResponse response = priceRecordService.getPriceRecords(userId, itemId);

        assertThat(response.reliability()).isEqualTo(PriceReliability.OBSERVED);
        assertThat(response.priceLevel()).isNull();
    }

    @ParameterizedTest
    @CsvSource({"39999, CHEAP", "40000,", "60000,"})
    @DisplayName("한 번씩만 확인한 기록뿐이라 보통 가격이 없으면, 최저가보다 쌀 때만 저렴한 편이고 아니면 null이다")
    void getPriceRecords_noUsualPrice_isCheapOnlyBelowLowest(int salePrice, PriceLevel expected) {
        Long itemId = addManual("니트", salePrice);
        recordConfirmed(40_000, "2026-12-01");
        recordConfirmed(60_000, "2026-12-08");
        recordConfirmed(80_000, "2026-12-15");

        WishlistPriceRecordsResponse response = priceRecordService.getPriceRecords(userId, itemId);

        assertThat(response.reliability()).isEqualTo(PriceReliability.SUFFICIENT);
        assertThat(response.priceLevel()).isEqualTo(expected);
    }

    @Test
    @DisplayName("조회하는 도중에 한국 자정이 지나도 보통 가격은 비교와 같은 기준일로 구한다")
    void getPriceRecords_midnightPasses_usesSameFirstDayForUsualPrice() {
        clock.set(Instant.parse("2026-12-23T14:59:59Z"));
        add(otherUserId, "니트", 50_000, "2026-06-26");
        add(otherUserId, "니트", 50_000, "2026-12-01");
        add(otherUserId, "니트", 62_000, "2026-12-10");
        Long itemId = add(userId, "니트", 66_000, "2026-12-23").id();

        // 보통 가격은 6월 26일 기록을 넣으면 56,000원이라 비싼 편이고, 빼면 62,000원이라 평이한 편이다
        assertThat(getPriceRecordsWhileMidnightPasses(itemId).priceLevel())
                .isEqualTo(PriceLevel.EXPENSIVE);
    }

    @Test
    @DisplayName("담은 날 기록이 여럿이면 지금 판매가와 같은 기록에만 담은 날을 표시하고, 없으면 표시하지 않는다")
    void getPriceRecords_severalRecordsOnAddedDay_marksCurrentPriceOnly() {
        add(otherUserId, "니트", 40_000, "2026-12-20");
        Long itemId = add(userId, "니트", 50_000, "2026-12-20").id();

        assertThat(priceRecordService.getPriceRecords(userId, itemId).records())
                .extracting(
                        WishlistPriceRecordResponse::salePrice,
                        WishlistPriceRecordResponse::isAddedDay)
                .containsExactlyInAnyOrder(tuple(40_000, false), tuple(50_000, true));

        wishlistService.update(
                userId, itemId, new WishlistUpdateRequest(null, 30_000, null, null, null));
        assertThat(priceRecordService.getPriceRecords(userId, itemId).records())
                .extracting(WishlistPriceRecordResponse::isAddedDay)
                .containsExactly(false, false);
    }

    @Test
    @DisplayName("직접 입력한 상품은 내 기록이 없어 다른 기록 1건만으로는 INSUFFICIENT다")
    void compare_manualInputWithOneRecord_isInsufficient() {
        add(otherUserId, "니트", 50_000, "2026-12-20");

        WishlistItemResponse item =
                add(userId, item("브랜드", "니트", 40_000, null, "2026-12-21", true));

        assertThat(item.priceComparison()).isEqualTo(INSUFFICIENT);
        WishlistPriceRecordsResponse response =
                priceRecordService.getPriceRecords(userId, item.id());
        assertThat(response.records()).hasSize(1);
        assertThat(response.priceRange()).isNull();
        assertThat(lowestDays(response)).isEmpty();
        assertThat(highestDays(response)).isEmpty();
    }

    @Test
    @DisplayName("기록이 하나도 없으면 INSUFFICIENT이고 records는 비어 있다")
    void getPriceRecords_noRecord_isInsufficient() {
        WishlistItemResponse item =
                add(userId, item("브랜드", "니트", 40_000, null, "2026-12-21", true));

        WishlistPriceRecordsResponse response =
                priceRecordService.getPriceRecords(userId, item.id());

        assertThat(item.priceComparison()).isEqualTo(INSUFFICIENT);
        assertThat(response.recordCount()).isZero();
        assertThat(response.records()).isEmpty();
    }

    @Test
    @DisplayName("최저가가 1원이고 지금 1억 원이어도 할인율이 앱의 정수 범위를 넘지 않는다")
    void compare_extremePrices_staysInIntRange() {
        add(otherUserId, "니트", 1, "2026-12-20");

        Long itemId = add(userId, "니트", 100_000_000, "2026-12-21").id();

        assertThat(
                        wishlistService
                                .confirmPrice(userId, itemId, 100_000_000)
                                .priceComparison()
                                .discountRate())
                .isEqualTo(Integer.MIN_VALUE);
    }

    @Test
    @DisplayName("한 요청에 같은 상품이 두 번 있으면 각 결과는 그때의 판매가로 비교한다")
    void add_sameProductTwice_comparesEachPrice() {
        add(otherUserId, "니트", 50_000, "2026-12-19");

        List<WishlistAddResult> results =
                wishlistService
                        .add(
                                userId,
                                new WishlistAddRequest(
                                        List.of(
                                                item(
                                                        "브랜드",
                                                        "니트",
                                                        40_000,
                                                        null,
                                                        "2026-12-20",
                                                        false),
                                                item(
                                                        "브랜드",
                                                        "니트",
                                                        45_000,
                                                        null,
                                                        "2026-12-21",
                                                        false))))
                        .results();

        assertThat(results)
                .extracting(
                        result -> result.item().salePrice(),
                        result -> result.item().priceComparison().lowestPrice(),
                        result -> result.item().priceComparison().discountRate())
                .containsExactly(tuple(40_000, 45_000, 11), tuple(45_000, 40_000, -13));
    }

    @Test
    @DisplayName("상세와 목록의 신뢰도·최저가·할인율이 모든 상품에서 같다")
    void getPriceRecords_sameData_matchesList() {
        add(otherUserId, "니트 네이비", 39_000, "2026-11-02");
        add(otherUserId, "니트 화이트", 61_000, "2026-12-01");
        add(otherUserId, "후드", 30_000, "2026-12-20");
        add(otherUserId, "후드", 30_000, "2026-12-21");
        add(userId, "니트 블랙", 60_000, "2026-12-16");
        add(userId, "니트 네이비", 49_000, "2026-12-16");
        add(userId, "후드", 29_900, "2026-12-22");
        add(userId, "모자", 10_000, "2026-12-22");
        add(userId, item(null, "니트 블랙", 10_000, null, "2026-12-22", false));

        List<WishlistItemResponse> items = wishlistService.getItems(userId).items();

        assertThat(items).hasSize(5);
        assertThat(items)
                .extracting(item -> item.priceComparison().reliability())
                .contains(
                        PriceReliability.INSUFFICIENT,
                        PriceReliability.OBSERVED,
                        PriceReliability.SUFFICIENT);
        assertThat(items)
                .allSatisfy(
                        item -> {
                            WishlistPriceRecordsResponse detail =
                                    priceRecordService.getPriceRecords(userId, item.id());
                            assertThat(item.priceComparison())
                                    .isEqualTo(
                                            new PriceComparisonResponse(
                                                    detail.reliability(),
                                                    detail.lowestPrice(),
                                                    detail.lowestRecordedOn(),
                                                    detail.discountRate()));
                        });
    }

    @Test
    @DisplayName("상품이 500개여도 목록은 등급, 상품, 최근 가격, 가격 기록을 읽는 SQL 네 번으로 끝난다")
    void getItems_500Items_usesFourStatements() {
        jdbc.update(
                "insert into products (brand, name, price_group_key, created_at, updated_at)"
                        + " select '브랜드', '상품 ' || n, 'key ' || n, now(), now()"
                        + " from generate_series(1, 500) n");
        jdbc.update(
                "insert into wishlist_items (user_id, product_id, category, sale_price, priced_at,"
                        + " added_at, is_must_buy, created_at, updated_at)"
                        + " select ?, id, 'ETC', 900, now(), now(), false, now(), now()"
                        + " from products",
                userId);
        jdbc.update(
                "insert into price_records (id, product_id, sale_price, source, captured_on)"
                        + " select gen_random_uuid(), id, 1000, 'USER_CAPTURE', day"
                        + " from products, unnest(array[date '2026-12-01', '2026-12-02']) day");
        Statistics statistics = entityManagerFactory.unwrap(SessionFactory.class).getStatistics();
        statistics.setStatisticsEnabled(true);
        statistics.clear();
        try {
            assertThat(comparisons(userId))
                    .hasSize(500)
                    .extracting(PriceComparisonResponse::discountRate)
                    .containsOnly(10);

            assertThat(statistics.getPrepareStatementCount()).isEqualTo(4);
        } finally {
            statistics.setStatisticsEnabled(false);
        }
    }

    @ParameterizedTest
    @CsvSource({
        "니트 블랙, 블랙",
        "니트, ",
        "양말 5 COLOR, 5 COLOR",
        "니트 블랙/화이트, 블랙/화이트",
        "Hoodie Navy, Navy"
    })
    @DisplayName("상품의 색은 상품명에 적힌 그대로이고 상세의 내 기록 색과 같다. 이름을 고쳐도 바뀌지 않는다")
    void getItems_colorName_matchesOwnRecord(String name, String expected) {
        WishlistItemResponse added = add(userId, name, 50_000, "2026-12-22");

        WishlistItemResponse renamed =
                wishlistService.update(
                        userId,
                        added.id(),
                        new WishlistUpdateRequest("내 옷 레드", null, null, null, null));

        assertThat(added.colorName()).isEqualTo(expected);
        assertThat(renamed.name()).isEqualTo("내 옷 레드");
        assertThat(renamed.colorName()).isEqualTo(expected);
        assertThat(wishlistService.getItems(userId).items()).containsExactly(renamed);
        assertThat(priceRecordService.getPriceRecords(userId, added.id()).records())
                .extracting(WishlistPriceRecordResponse::colorName)
                .containsExactly(expected);
    }

    @Test
    @DisplayName("없는 상품과 남의 상품은 똑같이 W001이다")
    void getPriceRecords_notOwned_isNotFound() {
        Long others = add(otherUserId, "니트", 50_000, "2026-12-20").id();

        Stream.of(others, 999L)
                .forEach(
                        itemId ->
                                assertThatThrownBy(
                                                () ->
                                                        priceRecordService.getPriceRecords(
                                                                userId, itemId))
                                        .isInstanceOfSatisfying(
                                                BusinessException.class,
                                                e ->
                                                        assertThat(e.getErrorCode())
                                                                .isEqualTo(
                                                                        ErrorCode
                                                                                .WISHLIST_ITEM_NOT_FOUND)));
    }

    private Long createUser() {
        return jdbc.queryForObject(
                "insert into users (created_at, updated_at) values (now(), now()) returning id",
                Long.class);
    }

    /** 중간값이 60,000원이고 최저가가 40,000원인 기록. SUFFICIENT다. */
    private void addUsually60000() {
        add(otherUserId, "니트", 40_000, "2026-12-01");
        add(otherUserId, "니트", 60_000, "2026-12-08");
        add(otherUserId, "니트", 80_000, "2026-12-15");
    }

    private Long addManual(String name, int salePrice) {
        return add(userId, item("브랜드", name, salePrice, null, "2026-12-20", true)).id();
    }

    private void recordConfirmed(int salePrice, String day) {
        jdbc.update(
                "insert into price_records (id, product_id, sale_price, source, captured_on)"
                        + " select gen_random_uuid(), id, ?, 'USER_CONFIRMED', cast(? as date)"
                        + " from products",
                salePrice,
                day);
    }

    private PriceLevel priceLevel(Long itemId) {
        return priceRecordService.getPriceRecords(userId, itemId).priceLevel();
    }

    /** 시계를 읽을 때마다 1초씩 간다. */
    private WishlistPriceRecordsResponse getPriceRecordsWhileMidnightPasses(Long itemId) {
        Clock passing = mock(Clock.class);
        given(passing.instant())
                .willReturn(clock.instant(), clock.instant().plus(Duration.ofSeconds(1)));
        return new WishlistPriceRecordService(
                        wishlistItemFinder,
                        new PriceHistoryService(priceRecordRepository, passing),
                        cartCouponFinder,
                        passing)
                .getPriceRecords(userId, itemId);
    }

    private long countStatements(Long itemId) {
        Statistics statistics = entityManagerFactory.unwrap(SessionFactory.class).getStatistics();
        statistics.setStatisticsEnabled(true);
        statistics.clear();
        try {
            priceRecordService.getPriceRecords(userId, itemId);
            return statistics.getPrepareStatementCount();
        } finally {
            statistics.setStatisticsEnabled(false);
        }
    }

    private WishlistItemResponse add(Long owner, String name, int salePrice, String day) {
        return add(owner, item("브랜드", name, salePrice, null, day, false));
    }

    /** 며칠 지난 캡처는 기록되지 않으므로 캡처한 때로 시계를 돌려 담고, 지금 시각으로 되돌린 상품을 준다. */
    private WishlistItemResponse add(Long owner, WishlistAddItemRequest item) {
        Instant now = clock.instant();
        clock.set(item.capturedAt());
        WishlistItemResponse added =
                wishlistService
                        .add(owner, new WishlistAddRequest(List.of(item)))
                        .results()
                        .getFirst()
                        .item();
        clock.set(now);
        return added;
    }

    // 한국 시각으로 그날 오전에 캡처한 것으로 본다
    private static WishlistAddItemRequest item(
            String brand,
            String name,
            int salePrice,
            Integer couponPrice,
            String day,
            boolean isManualInput) {
        return new WishlistAddItemRequest(
                brand,
                name,
                null,
                null,
                salePrice,
                couponPrice,
                Instant.parse(day + "T01:00:00Z"),
                isManualInput,
                false);
    }

    private static WishlistAddItemRequest itemAt(String name, int salePrice, Instant capturedAt) {
        return new WishlistAddItemRequest(
                "브랜드", name, null, null, salePrice, null, capturedAt, false, false);
    }

    private List<PriceComparisonResponse> comparisons(Long owner) {
        return wishlistService.getItems(owner).items().stream()
                .map(WishlistItemResponse::priceComparison)
                .toList();
    }

    private static List<String> lowestDays(WishlistPriceRecordsResponse response) {
        return response.records().stream()
                .filter(WishlistPriceRecordResponse::isLowest)
                .map(record -> record.recordedOn().toString())
                .toList();
    }

    private static List<String> highestDays(WishlistPriceRecordsResponse response) {
        return response.records().stream()
                .filter(WishlistPriceRecordResponse::isHighest)
                .map(record -> record.recordedOn().toString())
                .toList();
    }

    private List<String> recordedDays(Long itemId) {
        return priceRecordService.getPriceRecords(userId, itemId).records().stream()
                .map(record -> record.recordedOn().toString())
                .toList();
    }
}
