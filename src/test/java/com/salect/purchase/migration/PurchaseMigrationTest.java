package com.salect.purchase.migration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.salect.product.migration.PriceGroupKeyColorExceptionMigration;
import com.salect.product.migration.PriceGroupKeyColorRuleMigration;
import com.salect.product.migration.PriceGroupKeyColorWordsMigration;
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

/** 회원과 상품이 이미 있는 V22 DB에 V23을 적용해, 이전 버전 서버의 가입, 예산 저장, 상품 삭제, 탈퇴가 막히지 않는지 확인한다. */
@Testcontainers
class PurchaseMigrationTest {

    private static final String UNANSWERED = "'CUSTOM', null, null";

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
        migrateTo("22");
        jdbc.update(
                "insert into users (budget, created_at, updated_at) values (300000, now(), now())");
        jdbc.update(
                "insert into products (name, created_at, updated_at)"
                        + " select '상품 ' || n, now(), now() from generate_series(1, 2) n");
        jdbc.update(
                "insert into wishlist_items (user_id, product_id, category, sale_price, priced_at,"
                        + " added_at, is_must_buy, created_at, updated_at)"
                        + " select 1, id, 'TOP', 10000, now(), now(), false, now(), now()"
                        + " from products");
        migrateTo("23");
    }

    @Test
    @DisplayName("이미 있는 예산은 그대로고 언제 바꿨는지는 null이며, 이전 버전 서버가 가입과 예산 저장을 해도 성공한다")
    void users_existingBudget_hasNoUpdatedAt() {
        jdbc.update("insert into users (created_at, updated_at) values (now(), now())");
        jdbc.update("update users set budget = 200000 where id = 2");

        assertThat(jdbc.queryForList("select budget from users order by id", Integer.class))
                .containsExactly(300_000, 200_000);
        assertThat(
                        jdbc.queryForObject(
                                "select count(*) from users where budget_updated_at is null",
                                Integer.class))
                .isEqualTo(2);
    }

    @Test
    @DisplayName("구매 기록을 모르는 이전 버전 서버가 상품을 지우면 기록은 남고 상품 번호만 비며, 회원을 지우면 기록도 지워진다")
    void deleteUser_withPurchase_cascades() {
        insertPurchase(UNANSWERED);
        insertItem(1);
        insertItem(2);

        assertThat(jdbc.update("delete from wishlist_items where id = 1")).isEqualTo(1);
        assertThat(
                        jdbc.queryForList(
                                "select wishlist_item_id from purchase_items order by id",
                                Long.class))
                .containsExactly(null, 2L);

        jdbc.update("delete from wishlist_items");
        assertThat(count("purchase_items")).isEqualTo(2);
        assertThat(jdbc.update("delete from users where id = 1")).isEqualTo(1);
        assertThat(count("purchases")).isZero();
        assertThat(count("purchase_items")).isZero();
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "'MAX_DISCOUNT', null, null",
                "'MAX_COUNT', null, null",
                "'VARIETY', 'AS_PLANNED', now()",
                "'MUST_BUY_ONLY', 'DIFFERENT', now()",
                UNANSWERED
            })
    @DisplayName("정해진 kind와 답은 저장되고, 답과 답한 시각은 함께 비어 있을 수 있으며, 팝업은 숨기지 않은 상태로 시작한다")
    void insert_knownValues_succeeds(String values) {
        assertThat(insertPurchase(values)).isEqualTo(1);
        assertThat(jdbc.queryForObject("select is_prompt_hidden from purchases", Boolean.class))
                .isFalse();
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "'OTHER', null, null",
                "'CUSTOM', 'NOT_YET', now()",
                "'CUSTOM', 'AS_PLANNED', null",
                "'CUSTOM', null, now()"
            })
    @DisplayName("모르는 kind와 답, 답과 답한 시각 중 하나만 있는 행은 DB도 거부한다")
    void insert_invalidValue_isRejected(String values) {
        assertThatThrownBy(() -> insertPurchase(values))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("check constraint");
    }

    // values는 종류, 답, 답한 시각 순서다
    private int insertPurchase(String values) {
        return jdbc.update(
                "insert into purchases (user_id, payment_amount, saved_amount, went_at, created_at,"
                        + " updated_at, kind, answer, answered_at)"
                        + " values (1, 9000, 1000, now(), now(), now(), "
                        + values
                        + ")");
    }

    private void insertItem(long wishlistItemId) {
        jdbc.update(
                "insert into purchase_items (purchase_id, wishlist_item_id, name, category,"
                        + " sale_price, expected_price, is_must_buy, created_at, updated_at)"
                        + " values (1, ?, '상품', 'TOP', 10000, 9000, false, now(), now())",
                wishlistItemId);
    }

    private Integer count(String table) {
        return jdbc.queryForObject("select count(*) from " + table, Integer.class);
    }

    private void migrateTo(String version) {
        Flyway.configure()
                .dataSource(dataSource)
                .locations("classpath:db/migration")
                .javaMigrations(
                        new PriceGroupKeyMigration(),
                        new PriceGroupKeyColorRuleMigration(),
                        new PriceGroupKeyColorWordsMigration(),
                        new PriceGroupKeyColorExceptionMigration())
                .target(version)
                .load()
                .migrate();
    }
}
