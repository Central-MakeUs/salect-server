package com.salect.coupon.migration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.salect.product.migration.PriceGroupKeyMigration;
import org.flywaydb.core.Flyway;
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

/** 회원이 이미 있는 V13 DB에 V14를 적용해, 이전 버전 서버의 탈퇴가 막히지 않고 틀린 쿠폰은 DB도 거부하는지 확인한다. */
@Testcontainers
class OwnedCouponMigrationTest {

    @Container
    private static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:17");

    private DriverManagerDataSource dataSource;
    private JdbcTemplate jdbc;

    @BeforeEach
    void setUp() {
        dataSource =
                new DriverManagerDataSource(
                        POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword());
        jdbc = new JdbcTemplate(dataSource);
        jdbc.execute("drop schema public cascade");
        jdbc.execute("create schema public");
        migrateTo("13");
        jdbc.update("insert into users (created_at, updated_at) values (now(), now())");
        migrateTo("14");
    }

    @Test
    @DisplayName("쿠폰을 모르는 이전 버전 서버가 회원만 지워도 성공하고 쿠폰도 지워진다")
    void deleteUser_withCoupon_cascades() {
        insertCoupon("1000, null, null, null, null, '2027-01-15'");

        assertThat(jdbc.update("delete from users where id = 1")).isEqualTo(1);

        assertThat(jdbc.queryForObject("select count(*) from owned_coupons", Integer.class))
                .isZero();
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "1, null, 1, 1, null, '2020-01-01'",
                "100000000, null, 100000000, 100, null, '2100-12-31'",
                "null, 1, null, null, 1, '2027-01-15'",
                "null, 100, null, null, 100000000, '2027-01-15'"
            })
    @DisplayName("경계값은 저장된다")
    void insert_boundaryValue_succeeds(String values) {
        assertThat(insertCoupon(values)).isEqualTo(1);
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "null, null, null, null, null, '2027-01-15'",
                "1000, 10, null, null, null, '2027-01-15'",
                "0, null, null, null, null, '2027-01-15'",
                "100000001, null, null, null, null, '2027-01-15'",
                "null, 0, null, null, null, '2027-01-15'",
                "null, 101, null, null, null, '2027-01-15'",
                "1000, null, 0, null, null, '2027-01-15'",
                "1000, null, 100000001, null, null, '2027-01-15'",
                "1000, null, null, 0, null, '2027-01-15'",
                "1000, null, null, 101, null, '2027-01-15'",
                "null, 10, null, null, 0, '2027-01-15'",
                "null, 10, null, null, 100000001, '2027-01-15'",
                "1000, null, null, null, 500, '2027-01-15'",
                "1000, null, null, null, null, '2019-12-31'",
                "1000, null, null, null, null, '2101-01-01'"
            })
    @DisplayName("할인이 하나가 아니거나, 범위를 벗어나거나, 할인액에 최대 할인액이 있으면 DB도 거부한다")
    void insert_invalidValue_isRejected(String values) {
        assertThatThrownBy(() -> insertCoupon(values))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("check constraint");
    }

    @Test
    @DisplayName("이름은 50자까지 저장되고, 없거나 비었거나 50자를 넘으면 DB도 거부한다")
    void insert_name_isRequiredUpTo50() {
        String values = "1000, null, null, null, null, '2027-01-15'";

        assertThat(insertCoupon("가".repeat(50), values)).isEqualTo(1);
        for (String name : new String[] {null, "", "가".repeat(51)}) {
            assertThatThrownBy(() -> insertCoupon(name, values))
                    .isInstanceOf(DataIntegrityViolationException.class);
        }
    }

    private int insertCoupon(String values) {
        return insertCoupon("카드 할인", values);
    }

    // values는 할인액, 할인율, 최소 주문 금액, 최소 상품 수, 최대 할인액, 만료일 순서다
    private int insertCoupon(String name, String values) {
        return jdbc.update(
                "insert into owned_coupons (user_id, name, created_at, updated_at,"
                        + " discount_amount, discount_rate, min_amount, min_count,"
                        + " max_discount_amount, valid_until) values (1, ?, now(), now(), "
                        + values
                        + ")",
                name);
    }

    private void migrateTo(String version) {
        Flyway.configure()
                .dataSource(dataSource)
                .locations("classpath:db/migration")
                .javaMigrations(new PriceGroupKeyMigration())
                .target(version)
                .load()
                .migrate();
    }
}
