package com.salect.event.migration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

/** V12의 제약이 요청 검증을 거치지 않은 틀린 값도 막는지 확인한다. */
@Testcontainers
class EventMigrationTest {

    private static final String INSERT_EVENT =
            "insert into events (code, name, starts_at, ends_at, created_at, updated_at)"
                    + " values (%s, now(), now()) returning id";
    private static final String VALID_EVENT = "'event', '행사', '2027-03-01Z', '2027-03-02Z'";
    private static final String INSERT_COUPON =
            "insert into cart_coupons (event_id, code, min_amount, min_count, discount_amount,"
                    + " discount_rate, max_discount_amount, valid_from, valid_until, is_stackable,"
                    + " collected_at, created_at, updated_at)"
                    + " values (%d, %s, true, now(), now(), now())";
    private static final String VALID_COUPON =
            "'coupon', null, null, 1, null, null, '2027-03-01Z', '2027-03-02Z'";

    @Container
    private static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:17");

    private static JdbcTemplate jdbc;

    private Long eventId;

    @BeforeAll
    static void migrate() {
        DriverManagerDataSource dataSource =
                new DriverManagerDataSource(
                        POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword());
        Flyway.configure()
                .dataSource(dataSource)
                .locations("classpath:db/migration")
                .target("12")
                .load()
                .migrate();
        jdbc = new JdbcTemplate(dataSource);
    }

    @BeforeEach
    void setUp() {
        jdbc.execute("truncate events cascade");
        eventId = insertEvent(VALID_EVENT);
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                VALID_EVENT,
                "'Upper', '행사', '2027-03-01Z', '2027-03-02Z'",
                "'', '행사', '2027-03-01Z', '2027-03-02Z'",
                "'other', ' ', '2027-03-01Z', '2027-03-02Z'",
                "'other', '행사', '2027-03-01Z', '2027-03-01Z'",
                "'other', '행사', '2019-12-31Z', '2027-03-01Z'",
                "'other', '행사', '2027-03-01Z', '2101-01-01Z'"
            })
    @DisplayName("행사 코드가 겹치거나 값이 틀리면 저장하지 않는다")
    void insertEvent_invalid_isRejected(String values) {
        assertThatThrownBy(() -> insertEvent(values))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "'Upper', null, null, 1, null, null, '2027-03-01Z', '2027-03-02Z'",
                "'a', 0, null, 1, null, null, '2027-03-01Z', '2027-03-02Z'",
                "'a', 100000001, null, 1, null, null, '2027-03-01Z', '2027-03-02Z'",
                "'a', null, 0, 1, null, null, '2027-03-01Z', '2027-03-02Z'",
                "'a', null, 101, 1, null, null, '2027-03-01Z', '2027-03-02Z'",
                "'a', null, null, null, null, null, '2027-03-01Z', '2027-03-02Z'",
                "'a', null, null, 0, null, null, '2027-03-01Z', '2027-03-02Z'",
                "'a', null, null, 100000001, null, null, '2027-03-01Z', '2027-03-02Z'",
                "'a', null, null, 1, 1, null, '2027-03-01Z', '2027-03-02Z'",
                "'a', null, null, 1, null, 1, '2027-03-01Z', '2027-03-02Z'",
                "'a', null, null, null, 0, null, '2027-03-01Z', '2027-03-02Z'",
                "'a', null, null, null, 101, null, '2027-03-01Z', '2027-03-02Z'",
                "'a', null, null, null, 1, 0, '2027-03-01Z', '2027-03-02Z'",
                "'a', null, null, null, 1, 100000001, '2027-03-01Z', '2027-03-02Z'",
                "'a', null, null, 1, null, null, '2027-03-01Z', '2027-03-01Z'",
                "'a', null, null, 1, null, null, '2019-12-31Z', '2027-03-01Z'",
                "'a', null, null, 1, null, null, '2027-03-01Z', '2101-01-01Z'"
            })
    @DisplayName("쿠폰 값이 틀리면 저장하지 않는다")
    void insertCoupon_invalid_isRejected(String values) {
        assertThatThrownBy(() -> insertCoupon(eventId, values))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    @DisplayName("쿠폰 코드는 한 행사 안에서만 겹칠 수 없다")
    void insertCoupon_sameCode_isUniquePerEvent() {
        Long otherEventId = insertEvent("'other', '행사', '2027-03-01Z', '2027-03-02Z'");
        insertCoupon(eventId, VALID_COUPON);
        insertCoupon(otherEventId, VALID_COUPON);

        assertThatThrownBy(() -> insertCoupon(eventId, VALID_COUPON))
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThat(jdbc.queryForObject("select count(*) from cart_coupons", Integer.class))
                .isEqualTo(2);
    }

    private static Long insertEvent(String values) {
        return jdbc.queryForObject(INSERT_EVENT.formatted(values), Long.class);
    }

    private static void insertCoupon(Long eventId, String values) {
        jdbc.update(INSERT_COUPON.formatted(eventId, values));
    }
}
