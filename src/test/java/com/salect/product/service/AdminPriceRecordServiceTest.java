package com.salect.product.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.salect.coupon.service.OwnedCouponService;
import com.salect.event.service.CartCouponService;
import com.salect.global.error.BusinessException;
import com.salect.global.error.ErrorCode;
import com.salect.product.dto.AdminPriceRecordItemRequest;
import com.salect.product.dto.AdminPriceRecordRequest;
import com.salect.product.dto.AdminPriceRecordResponse;
import com.salect.product.repository.PriceRecordRepository;
import com.salect.support.Concurrently;
import com.salect.support.MutableClock;
import com.salect.support.ServiceDbTest;
import com.salect.wishlist.dto.WishlistAddItemRequest;
import com.salect.wishlist.dto.WishlistAddRequest;
import com.salect.wishlist.dto.WishlistAddResponse;
import com.salect.wishlist.service.WishlistService;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.stream.IntStream;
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
import org.springframework.transaction.support.TransactionTemplate;

/** 받는 날짜의 경계와, 등록끼리 또는 등록과 담기가 겹쳤을 때 서로 기다리는 순서를 확인한다. */
@ServiceDbTest
@Import(AdminPriceRecordServiceTest.Services.class)
class AdminPriceRecordServiceTest {

    private static final LocalDate DAY = LocalDate.of(2026, 12, 20);

    @Autowired private AdminPriceRecordService adminPriceRecordService;
    @Autowired private PriceRecordRepository priceRecordRepository;
    @Autowired private WishlistService wishlistService;
    @Autowired private MutableClock clock;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private TransactionTemplate transactionTemplate;

    @BeforeEach
    void setUp() {
        clock.set(Instant.parse("2026-12-22T15:00:00Z"));
    }

    @ParameterizedTest
    @CsvSource({
        "2026-12-22T14:59:59Z, 2026-12-22",
        "2026-12-22T15:00:00Z, 2026-12-23",
        "2026-12-22T15:00:00Z, 2020-01-01"
    })
    @DisplayName("2020-01-01부터 한국 날짜로 오늘까지 받는다")
    void register_dayInRange_isAccepted(Instant now, LocalDate observedOn) {
        clock.set(now);

        assertThatCode(() -> register(item(1, 1_000, observedOn))).doesNotThrowAnyException();
    }

    @ParameterizedTest
    @CsvSource({
        "2026-12-22T14:59:59Z, 2026-12-23",
        "2026-12-22T15:00:00Z, 2026-12-24",
        "2026-12-22T15:00:00Z, 2019-12-31"
    })
    @DisplayName("한국 날짜로 내일이거나 2020년보다 이르면 C001이다")
    void register_dayOutOfRange_isRejected(Instant now, LocalDate observedOn) {
        clock.set(now);

        assertThatThrownBy(() -> register(item(1, 1_000, observedOn)))
                .isInstanceOfSatisfying(
                        BusinessException.class,
                        e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.INVALID_INPUT_VALUE));
    }

    @ParameterizedTest
    @ValueSource(strings = {"레더 자...", "레더 자…", "레더 자.."})
    @DisplayName("잘린 이름이 하나라도 있으면 C001이고 아무것도 등록하지 않는다")
    void register_truncatedName_isRejected(String name) {
        AdminPriceRecordItemRequest truncated =
                new AdminPriceRecordItemRequest("브랜드", name, 1_000, null, DAY);

        assertThatThrownBy(() -> register(List.of(item(1, 1_000, DAY), truncated)))
                .isInstanceOfSatisfying(
                        BusinessException.class,
                        e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.INVALID_INPUT_VALUE));
        assertThat(count("products")).isZero();
    }

    @Test
    @DisplayName("공백과 밑줄만 다른 이름은 이미 있는 상품에 등록한다")
    void register_spacingDiffers_usesExistingProduct() {
        register(item(1, 1_000, DAY));

        AdminPriceRecordResponse response =
                register(new AdminPriceRecordItemRequest("브랜드", "상품_1", 2_000, null, DAY));

        assertThat(response).isEqualTo(new AdminPriceRecordResponse(1, 0, 0, 1, 0));
        assertThat(count("products")).isEqualTo(1);
    }

    @Test
    @DisplayName("공백과 밑줄만 다른 이름이 한 날짜에 두 번 있으면 C001이고 아무것도 등록하지 않는다")
    void register_sameDaySpacingDiffers_isRejected() {
        AdminPriceRecordItemRequest other =
                new AdminPriceRecordItemRequest("브랜드", "상품_1", 2_000, null, DAY);

        assertThatThrownBy(() -> register(List.of(item(1, 1_000, DAY), other)))
                .isInstanceOfSatisfying(
                        BusinessException.class,
                        e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.INVALID_INPUT_VALUE));
        assertThat(count("products")).isZero();
    }

    @Test
    @DisplayName("새 상품들을 반대 순서로 등록하고 담는 요청이 모두 중간에서 멈췄다 이어져도 교착이 없다")
    void registerAndAdd_inReverseOrder_locksInSameOrder() throws Exception {
        Long userId = createUser();

        List<Object> results =
                runWhileHolding(
                        "insert into products (brand, name, created_at, updated_at)"
                                + " values ('브랜드', '상품 15', now(), now())",
                        () -> register(items(1_000).reversed()),
                        () -> wishlistService.add(userId, captures()));

        assertThat(results.getFirst()).isInstanceOf(AdminPriceRecordResponse.class);
        assertThat(results.getLast()).isInstanceOf(WishlistAddResponse.class);
        assertThat(count("products")).isEqualTo(30);
        assertThat(count("price_records")).isEqualTo(60);
    }

    @Test
    @DisplayName("같은 날의 다른 가격을 반대 순서로 등록하는 두 요청이 모두 중간에서 멈췄다 이어져도 교착이 없다")
    void register_otherPricesInReverseOrder_doesNotDeadlock() throws Exception {
        register(items(1_000));

        List<Object> results =
                runWhileHolding(
                        "do $$ begin perform 1 from price_records where product_id ="
                                + " (select id from products where name = '상품 15')"
                                + " for update; end $$",
                        () -> register(items(2_000)),
                        () -> register(items(3_000).reversed()));

        assertThat(results).containsOnly(new AdminPriceRecordResponse(30, 0, 0, 30, 0)).hasSize(2);
        assertThat(
                        jdbc.queryForObject(
                                "select count(distinct sale_price) from price_records",
                                Integer.class))
                .isEqualTo(1);
    }

    @Test
    @DisplayName("다른 등록이 가격 기록을 쓰는 중이어도 이미 있는 상품은 바로 담을 수 있다")
    void add_whileRegistering_doesNotWait() throws Exception {
        register(items(1_000));
        Long userId = createUser();

        Object result =
                transactionTemplate.execute(
                        status -> {
                            // 등록이 최근 가격을 바꾸기 바로 전까지 한 일이다. 그 뒤로는 커밋할 때까지 잠깐 기다린다
                            priceRecordRepository.lockAdminPrices();
                            jdbc.update("update price_records set sale_price = 2000");
                            return CompletableFuture.supplyAsync(
                                            () -> wishlistService.add(userId, captures()))
                                    .orTimeout(10, TimeUnit.SECONDS)
                                    .join();
                        });

        assertThat(result).isInstanceOf(WishlistAddResponse.class);
    }

    @Test
    @DisplayName("같은 상품들의 최근 가격을 반대 순서로 바꾸는 등록과 담기가 모두 중간에서 멈췄다 이어져도 교착이 없다")
    void registerAndAdd_latestPricesInReverseOrder_locksInSameOrder() throws Exception {
        register(items(1_000));
        Long userId = createUser();

        List<Object> results =
                runWhileHolding(
                        "do $$ begin perform 1 from product_prices where product_id ="
                                + " (select id from products where name = '상품 15')"
                                + " for update; end $$",
                        () -> register(items(2_000).reversed()),
                        () -> wishlistService.add(userId, captures()));

        assertThat(results.getFirst()).isInstanceOf(AdminPriceRecordResponse.class);
        assertThat(results.getLast()).isInstanceOf(WishlistAddResponse.class);
        // 담은 시각이 그날 0시보다 나중이라 어느 쪽이 먼저 끝나도 담은 가격이 남는다
        assertThat(count("product_prices where sale_price = 1000")).isEqualTo(30);
    }

    @Test
    @DisplayName("한 상품의 여러 날 가격을 한꺼번에 등록하면 가장 최근 날의 가격이 최근 가격이 된다")
    void register_severalDays_keepsLatestDay() {
        register(
                List.of(
                        item(1, 3_000, DAY.minusDays(1)),
                        item(1, 1_000, DAY),
                        item(1, 2_000, DAY.minusDays(2))));
        register(item(1, 4_000, DAY.minusDays(3)));

        assertThat(count("product_prices where sale_price = 1000")).isEqualTo(1);
        assertThat(count("product_prices")).isEqualTo(1);
    }

    /** 가운데 행을 잡은 트랜잭션을 열어 둔 채 두 요청을 시작하고, 둘 다 막힌 뒤에 커밋한다. */
    private List<Object> runWhileHolding(
            String holdMiddleRow, Callable<Object> first, Callable<Object> second)
            throws Exception {
        CompletableFuture<List<Object>> running =
                transactionTemplate.execute(
                        status -> {
                            jdbc.execute(holdMiddleRow);
                            CompletableFuture<List<Object>> started =
                                    CompletableFuture.supplyAsync(() -> runBoth(first, second));
                            awaitTwoBlockedRequests();
                            return started;
                        });
        return running.get(20, TimeUnit.SECONDS);
    }

    private static List<Object> runBoth(Callable<Object> first, Callable<Object> second) {
        try {
            return Concurrently.run(first, second);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private void awaitTwoBlockedRequests() {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
        while (count("pg_locks where not granted") < 2) {
            assertThat(System.nanoTime()).as("두 요청이 모두 막혀야 한다").isLessThan(deadline);
            Thread.onSpinWait();
        }
    }

    private AdminPriceRecordResponse register(AdminPriceRecordItemRequest item) {
        return register(List.of(item));
    }

    private AdminPriceRecordResponse register(List<AdminPriceRecordItemRequest> items) {
        return adminPriceRecordService.register(new AdminPriceRecordRequest(items));
    }

    private static List<AdminPriceRecordItemRequest> items(int salePrice) {
        return IntStream.range(0, 30).mapToObj(number -> item(number, salePrice, DAY)).toList();
    }

    private static AdminPriceRecordItemRequest item(
            int number, int salePrice, LocalDate observedOn) {
        return new AdminPriceRecordItemRequest("브랜드", "상품 " + number, salePrice, null, observedOn);
    }

    private static WishlistAddRequest captures() {
        return new WishlistAddRequest(
                IntStream.range(0, 30)
                        .mapToObj(
                                number ->
                                        new WishlistAddItemRequest(
                                                "브랜드",
                                                "상품 " + number,
                                                null,
                                                null,
                                                1_000,
                                                null,
                                                Instant.parse("2026-12-20T05:12:00Z"),
                                                false,
                                                false))
                        .toList());
    }

    private Long createUser() {
        return jdbc.queryForObject(
                "insert into users (created_at, updated_at) values (now(), now()) returning id",
                Long.class);
    }

    private Integer count(String table) {
        return jdbc.queryForObject("select count(*) from " + table, Integer.class);
    }

    @ComponentScan(
            basePackageClasses = {
                WishlistService.class,
                AdminPriceRecordService.class,
                CartCouponService.class,
                OwnedCouponService.class
            })
    static class Services {}
}
