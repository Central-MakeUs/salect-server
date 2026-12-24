package com.salect.product.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.salect.support.MutableClock;
import com.salect.support.ServiceDbTest;
import jakarta.persistence.EntityManagerFactory;
import java.time.Duration;
import java.time.Instant;
import java.util.Collections;
import java.util.List;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;

/** 보통 가격을 구하고 이상한 가격을 가리는 규칙을 실제 PostgreSQL에서 확인한다. */
@ServiceDbTest
@Import(PriceCheckServiceTest.Services.class)
class PriceCheckServiceTest {

    private static final String GROUP = "브랜드\n니트";

    @Autowired private PriceCheckService priceCheckService;
    @Autowired private MutableClock clock;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private EntityManagerFactory entityManagerFactory;

    @BeforeEach
    void setUp() {
        clock.set(Instant.parse("2026-12-23T03:00:00Z"));
    }

    @Test
    @DisplayName("기록이 없으면 보통 가격이 없고 이상한 가격도 아니다")
    void checkAll_noRecord_hasNoUsualPrice() {
        Long productId = product("니트", GROUP);

        assertThat(check(productId, 1)).isEqualTo(new PriceCheck(null, false));
    }

    @Test
    @DisplayName("기록이 1건이라도 있으면 그 가격과 비교한다")
    void checkAll_singleRecord_isCompared() {
        Long productId = product("니트", GROUP);
        record(productId, 60_000, null, "USER_CAPTURE", "2026-12-20");

        assertThat(check(productId, 30_000)).isEqualTo(new PriceCheck(60_000, true));
        assertThat(check(productId, 30_001)).isEqualTo(new PriceCheck(60_000, false));
        assertThat(check(productId, 119_999)).isEqualTo(new PriceCheck(60_000, false));
        assertThat(check(productId, 120_000)).isEqualTo(new PriceCheck(60_000, true));
    }

    @Test
    @DisplayName("기록이 홀수 건이면 가운데 값이고, 크게 틀린 한 건에 흔들리지 않는다")
    void checkAll_oddRecords_usesMiddle() {
        Long productId = product("니트", GROUP);
        record(productId, 100_000_000, null, "USER_CAPTURE", "2026-12-18");
        record(productId, 50_000, null, "USER_CAPTURE", "2026-12-19");
        record(productId, 60_000, null, "ADMIN", "2026-12-20");

        assertThat(check(productId, 55_000).usualPrice()).isEqualTo(60_000);
    }

    @Test
    @DisplayName("기록이 짝수 건이면 가운데 두 값의 평균을 1원 단위로 반올림한다")
    void checkAll_evenRecords_averagesMiddleTwo() {
        Long productId = product("니트", GROUP);
        record(productId, 10_000, null, "USER_CAPTURE", "2026-12-17");
        record(productId, 50_000, null, "USER_CAPTURE", "2026-12-18");
        record(productId, 60_001, null, "USER_CAPTURE", "2026-12-19");
        record(productId, 90_000, null, "USER_CAPTURE", "2026-12-20");

        assertThat(check(productId, 55_000).usualPrice()).isEqualTo(55_001);
    }

    @Test
    @DisplayName("색·쿠폰가·출처가 달라도 날짜와 판매가가 같으면 한 건으로 세고, 날짜가 다르면 따로 센다")
    void checkAll_sameDaySamePrice_countsOnce() {
        Long black = product("니트 블랙", GROUP);
        Long navy = product("니트 네이비", GROUP);
        record(black, 40_000, null, "USER_CAPTURE", "2026-12-18");
        record(black, 40_000, 39_000, "USER_CAPTURE", "2026-12-18");
        record(black, 40_000, null, "USER_CONFIRMED", "2026-12-18");
        record(black, 40_000, null, "ADMIN", "2026-12-18");
        record(navy, 40_000, null, "USER_CAPTURE", "2026-12-18");
        record(navy, 50_000, null, "USER_CAPTURE", "2026-12-19");
        record(black, 60_000, null, "USER_CAPTURE", "2026-12-20");
        assertThat(check(black, 55_000).usualPrice()).isEqualTo(50_000);

        record(black, 40_000, null, "USER_CAPTURE", "2026-12-21");
        record(black, 40_000, null, "USER_CAPTURE", "2026-12-22");

        assertThat(check(black, 55_000).usualPrice()).isEqualTo(40_000);
    }

    @Test
    @DisplayName("180일 전 기록은 쓰고 181일 전 기록은 쓰지 않는다. 날짜는 한국 자정에 바뀐다")
    void checkAll_window_is180KoreanDays() {
        clock.set(Instant.parse("2026-12-23T14:59:59Z"));
        Long productId = product("니트", GROUP);
        record(productId, 10_000, null, "USER_CAPTURE", "2026-06-25");
        record(productId, 60_000, null, "USER_CAPTURE", "2026-06-26");
        assertThat(check(productId, 10_000)).isEqualTo(new PriceCheck(60_000, true));

        clock.advance(Duration.ofSeconds(1));

        assertThat(check(productId, 10_000)).isEqualTo(new PriceCheck(null, false));
    }

    @Test
    @DisplayName("묶음 키가 같은 상품의 기록을 합치고, 키가 없는 상품은 자기 기록만 쓴다")
    void checkAll_group_mergesOnlySameKey() {
        Long black = product("니트 블랙", GROUP);
        Long navy = product("니트 네이비", GROUP);
        Long unknown = product("니트 그린", null);
        Long otherUnknown = product("니트 화이트", null);
        record(navy, 60_000, null, "USER_CAPTURE", "2026-12-20");
        record(otherUnknown, 90_000, null, "USER_CAPTURE", "2026-12-20");

        assertThat(check(black, 30_000)).isEqualTo(new PriceCheck(60_000, true));
        assertThat(check(unknown, 30_000)).isEqualTo(new PriceCheck(null, false));
        assertThat(check(otherUnknown, 30_000)).isEqualTo(new PriceCheck(90_000, true));
    }

    @Test
    @DisplayName("한 번만 확인한 가격은 보통 가격에 넣지 않아, 다른 색에서도 같은 가격이 계속 이상한 가격이다")
    void checkAll_confirmedOnce_isExcluded() {
        Long black = product("니트 블랙", GROUP);
        Long navy = product("니트 네이비", GROUP);
        record(black, 60_000, null, "USER_CAPTURE", "2026-12-19");
        record(black, 30_000, null, "USER_CONFIRMED", "2026-12-20");

        assertThat(check(black, 30_000)).isEqualTo(new PriceCheck(60_000, true));
        assertThat(check(navy, 30_000)).isEqualTo(new PriceCheck(60_000, true));
    }

    @ParameterizedTest
    @ValueSource(strings = {"USER_CAPTURE", "ADMIN"})
    @DisplayName("확인한 가격과 날짜·판매가가 같은 다른 출처의 기록은 센다")
    void checkAll_sameRecordFromOtherSource_isCounted(String source) {
        Long productId = product("니트", GROUP);
        record(productId, 60_000, null, "USER_CAPTURE", "2026-12-19");
        record(productId, 30_000, null, "USER_CONFIRMED", "2026-12-20");
        record(productId, 30_000, null, source, "2026-12-20");

        assertThat(check(productId, 30_000).usualPrice()).isEqualTo(45_000);
    }

    @Test
    @DisplayName("다른 기록이 180일을 넘기고 한 번 확인한 가격만 남으면 보통 가격이 없다")
    void checkAll_onlyConfirmedRecordLeft_hasNoUsualPrice() {
        Long productId = product("니트", GROUP);
        record(productId, 60_000, null, "USER_CAPTURE", "2026-06-25");
        record(productId, 30_000, null, "USER_CONFIRMED", "2026-12-20");

        assertThat(check(productId, 10_000)).isEqualTo(new PriceCheck(null, false));
    }

    @ParameterizedTest
    @CsvSource({
        // 정확히 10% 차이까지 비슷한 가격이다
        "30000, 2026-12-19, 29000, 2026-12-20, 30000",
        "30000, 2026-12-19, 30000, 2026-12-20, 30000",
        "30000, 2026-12-19, 27000, 2026-12-20, 30000",
        "27000, 2026-12-19, 30000, 2026-12-20, 30000",
        "30000, 2026-12-19, 26999, 2026-12-20, 60000",
        // 같은 날의 두 건은 짝이 아니다
        "30000, 2026-12-20, 29000, 2026-12-20, 60000",
        // 짝도 최근 180일 안에 있어야 한다
        "30000, 2026-06-26, 29000, 2026-12-20, 30000",
        "30000, 2026-06-25, 29000, 2026-12-20, 60000"
    })
    @DisplayName("다른 날 10% 이내의 가격이 한 번 더 확인되면 색이 달라도 둘 다 보통 가격에 넣는다")
    void checkAll_confirmedTwice_isIncludedWhenSimilar(
            int first, String firstDay, int second, String secondDay, int expected) {
        Long black = product("니트 블랙", GROUP);
        Long navy = product("니트 네이비", GROUP);
        record(black, 60_000, null, "USER_CAPTURE", "2026-12-01");
        record(black, first, null, "USER_CONFIRMED", firstDay);
        record(navy, second, null, "USER_CONFIRMED", secondDay);

        assertThat(check(black, 50_000).usualPrice()).isEqualTo(expected);
        assertThat(check(navy, 50_000).usualPrice()).isEqualTo(expected);
    }

    @Test
    @DisplayName("같은 상품에서 같은 날 여러 번 확인한 가격은 넣지 않는다")
    void checkAll_confirmedOnlyOnOneDay_isExcluded() {
        Long productId = product("니트", GROUP);
        record(productId, 60_000, null, "USER_CAPTURE", "2026-12-01");
        record(productId, 30_000, null, "USER_CONFIRMED", "2026-12-20");
        record(productId, 30_000, 28_000, "USER_CONFIRMED", "2026-12-20");
        record(productId, 29_000, null, "USER_CONFIRMED", "2026-12-20");

        assertThat(check(productId, 50_000).usualPrice()).isEqualTo(60_000);
    }

    @Test
    @DisplayName("확인한 세 건 중 비슷한 짝이 있는 두 건만 넣는다")
    void checkAll_confirmedWithoutPair_staysExcluded() {
        Long productId = product("니트", GROUP);
        record(productId, 60_000, null, "USER_CAPTURE", "2026-12-01");
        record(productId, 30_000, null, "USER_CONFIRMED", "2026-12-18");
        record(productId, 29_000, null, "USER_CONFIRMED", "2026-12-19");
        record(productId, 6_000, null, "USER_CONFIRMED", "2026-12-20");

        // 6,000원까지 넣으면 29,500원이 된다
        assertThat(check(productId, 50_000).usualPrice()).isEqualTo(30_000);
    }

    @ParameterizedTest
    @CsvSource({"2026-12-20, 2026-12-20, 2026-12-19", "2026-12-19, 2026-12-20, 2026-12-20"})
    @DisplayName("가격이 가장 가까운 기록이 같은 날이어도, 그 너머 다른 날의 10% 이내 기록과 짝이 된다")
    void checkAll_sameDayRecordBetween_stillFindsPair(String high, String middle, String low) {
        Long productId = product("니트", GROUP);
        record(productId, 60_000, null, "USER_CAPTURE", "2026-12-01");
        record(productId, 30_000, null, "USER_CONFIRMED", high);
        record(productId, 29_000, null, "USER_CONFIRMED", middle);
        record(productId, 28_000, null, "USER_CONFIRMED", low);

        assertThat(check(productId, 50_000).usualPrice()).isEqualTo(29_500);
    }

    @Test
    @DisplayName("바로 기록된 비슷한 가격은 확인한 가격의 짝이 되지 않는다")
    void checkAll_similarCapture_isNotPair() {
        Long productId = product("니트", GROUP);
        record(productId, 60_000, null, "USER_CAPTURE", "2026-12-01");
        record(productId, 60_000, null, "USER_CAPTURE", "2026-12-02");
        record(productId, 31_000, null, "ADMIN", "2026-12-19");
        record(productId, 30_000, null, "USER_CONFIRMED", "2026-12-20");

        // 30,000원까지 넣으면 45,500원이 된다
        assertThat(check(productId, 50_000).usualPrice()).isEqualTo(60_000);
    }

    @Test
    @DisplayName("짝이 있는 확인 가격과 날짜·판매가가 같은 다른 출처의 기록은 한 건으로 센다")
    void checkAll_pairOverlapsOtherSources_countsOnce() {
        Long productId = product("니트", GROUP);
        for (String day : List.of("2026-12-01", "2026-12-02", "2026-12-03")) {
            record(productId, 60_000, null, "USER_CAPTURE", day);
        }
        for (String day : List.of("2026-12-19", "2026-12-20")) {
            record(productId, 30_000, null, "USER_CONFIRMED", day);
            record(productId, 30_000, null, "USER_CAPTURE", day);
            record(productId, 30_000, null, "ADMIN", day);
        }

        assertThat(check(productId, 50_000).usualPrice()).isEqualTo(60_000);
    }

    @Test
    @DisplayName("묶음 키가 없는 상품은 자기가 확인된 기록끼리만 짝을 찾는다")
    void checkAll_withoutGroupKey_pairsOnlyOwnRecords() {
        Long mine = product("니트 블랙", null);
        Long other = product("니트 네이비", null);
        record(mine, 60_000, null, "USER_CAPTURE", "2026-12-01");
        record(mine, 30_000, null, "USER_CONFIRMED", "2026-12-18");
        record(other, 30_000, null, "USER_CONFIRMED", "2026-12-19");
        assertThat(check(mine, 50_000).usualPrice()).isEqualTo(60_000);

        record(mine, 29_000, null, "USER_CONFIRMED", "2026-12-20");

        assertThat(check(mine, 50_000).usualPrice()).isEqualTo(30_000);
    }

    @Test
    @DisplayName("1억 원끼리 비교해도 정수 범위를 넘지 않는다")
    void checkAll_maxPricePair_doesNotOverflow() {
        Long productId = product("니트", GROUP);
        record(productId, 10_000, null, "USER_CAPTURE", "2026-12-01");
        record(productId, 100_000_000, null, "USER_CONFIRMED", "2026-12-19");
        record(productId, 95_000_000, null, "USER_CONFIRMED", "2026-12-20");

        assertThat(check(productId, 10_000).usualPrice()).isEqualTo(95_000_000);
    }

    @Test
    @DisplayName("함께 조회해도 묶음이 다른 상품의 확인 기록끼리는 짝이 아니다")
    void checkAll_differentGroups_areNotPaired() {
        Long knit = product("니트", GROUP);
        Long cap = product("모자", "브랜드\n모자");
        record(knit, 60_000, null, "USER_CAPTURE", "2026-12-18");
        record(knit, 30_000, null, "USER_CONFIRMED", "2026-12-19");
        record(cap, 60_000, null, "USER_CAPTURE", "2026-12-18");
        record(cap, 29_000, null, "USER_CONFIRMED", "2026-12-20");

        assertThat(
                        priceCheckService.checkAll(
                                List.of(
                                        new ProductPrice(knit, 30_000),
                                        new ProductPrice(cap, 30_000),
                                        new ProductPrice(knit, 60_000))))
                .containsExactly(
                        new PriceCheck(60_000, true),
                        new PriceCheck(60_000, true),
                        new PriceCheck(60_000, false));
    }

    @Test
    @DisplayName("같은 상품이 여러 번 있어도 요청한 순서대로 하나씩 주고, 200개여도 SQL은 한 번이다")
    void checkAll_manyPrices_usesOneStatement() {
        Long knit = product("니트", GROUP);
        Long cap = product("모자", "브랜드\n모자");
        record(knit, 60_000, null, "USER_CAPTURE", "2026-12-20");
        List<ProductPrice> prices =
                List.of(
                        new ProductPrice(knit, 30_000),
                        new ProductPrice(cap, 30_000),
                        new ProductPrice(knit, 60_000));
        assertThat(priceCheckService.checkAll(prices))
                .containsExactly(
                        new PriceCheck(60_000, true),
                        new PriceCheck(null, false),
                        new PriceCheck(60_000, false));

        Statistics statistics = entityManagerFactory.unwrap(SessionFactory.class).getStatistics();
        statistics.setStatisticsEnabled(true);
        statistics.clear();
        try {
            assertThat(
                            priceCheckService.checkAll(
                                    Collections.nCopies(200, new ProductPrice(knit, 30_000))))
                    .hasSize(200)
                    .containsOnly(new PriceCheck(60_000, true));
            assertThat(statistics.getPrepareStatementCount()).isEqualTo(1);
        } finally {
            statistics.setStatisticsEnabled(false);
        }
    }

    private PriceCheck check(Long productId, int salePrice) {
        return priceCheckService
                .checkAll(List.of(new ProductPrice(productId, salePrice)))
                .getFirst();
    }

    private Long product(String name, String priceGroupKey) {
        return jdbc.queryForObject(
                "insert into products (name, price_group_key, created_at, updated_at)"
                        + " values (?, ?, now(), now()) returning id",
                Long.class,
                name,
                priceGroupKey);
    }

    private void record(
            Long productId, int salePrice, Integer couponPrice, String source, String day) {
        jdbc.update(
                "insert into price_records"
                        + " (id, product_id, sale_price, coupon_price, source, captured_on)"
                        + " values (gen_random_uuid(), ?, ?, ?, ?, cast(? as date))",
                productId,
                salePrice,
                couponPrice,
                source,
                day);
    }

    @ComponentScan(basePackageClasses = PriceCheckService.class)
    static class Services {}
}
