package com.salect.combination.migration;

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

/** 회원과 상품이 이미 있는 V18 DB에 V19를 적용해, 이전 버전 서버의 탈퇴와 상품 삭제가 막히지 않는지 확인한다. */
@Testcontainers
class SavedCombinationMigrationTest {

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
        migrateTo("18");
        jdbc.update("insert into users (created_at, updated_at) values (now(), now())");
        jdbc.update(
                "insert into products (name, created_at, updated_at)"
                        + " select '상품 ' || n, now(), now() from generate_series(1, 2) n");
        jdbc.update(
                "insert into wishlist_items (user_id, product_id, category, sale_price, priced_at,"
                        + " added_at, is_must_buy, created_at, updated_at)"
                        + " select 1, id, 'TOP', 10000, now(), now(), false, now(), now()"
                        + " from products");
        migrateTo("19");
    }

    @Test
    @DisplayName("조합을 모르는 이전 버전 서버가 상품과 회원만 지워도 성공하고 조합도 지워진다")
    void deleteUser_withCombination_cascades() {
        insertCombination("'MAX_DISCOUNT', 300000, 2");
        insertItem(1);
        insertItem(2);

        assertThat(jdbc.update("delete from wishlist_items where id = 1")).isEqualTo(1);
        assertThat(count("saved_combination_items")).isEqualTo(1);
        assertThat(count("saved_combinations")).isEqualTo(1);

        jdbc.update("delete from wishlist_items");
        assertThat(jdbc.update("delete from users where id = 1")).isEqualTo(1);
        assertThat(count("saved_combination_items")).isZero();
        assertThat(count("saved_combinations")).isZero();
    }

    @Test
    @DisplayName("조합을 지우면 조합의 상품 행만 지워지고 위시리스트 상품은 남는다")
    void deleteCombination_keepsWishlistItems() {
        insertCombination("'CUSTOM', null, 1");
        insertItem(1);

        jdbc.update("delete from saved_combinations");

        assertThat(count("saved_combination_items")).isZero();
        assertThat(count("wishlist_items")).isEqualTo(2);
    }

    @ParameterizedTest
    @ValueSource(strings = {"MAX_DISCOUNT", "MAX_COUNT", "VARIETY", "MUST_BUY_ONLY", "CUSTOM"})
    @DisplayName("정해진 kind는 예산이 없어도 저장된다")
    void insert_knownKind_succeeds(String kind) {
        assertThat(insertCombination("'" + kind + "', null, 1")).isEqualTo(1);
    }

    @ParameterizedTest
    @ValueSource(strings = {"'OTHER', null, 1", "'CUSTOM', null, 0"})
    @DisplayName("모르는 kind와 0개인 상품 수는 DB도 거부한다")
    void insert_invalidValue_isRejected(String values) {
        assertThatThrownBy(() -> insertCombination(values))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("check constraint");
    }

    @Test
    @DisplayName("한 조합에 같은 상품을 두 번 넣으면 DB도 거부한다")
    void insert_sameItemTwice_isRejected() {
        insertCombination("'CUSTOM', null, 1");
        insertItem(1);

        assertThatThrownBy(() -> insertItem(1))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("unique constraint");
    }

    // values는 종류, 예산, 상품 수 순서다
    private int insertCombination(String values) {
        return jdbc.update(
                "insert into saved_combinations (user_id, saved_at, created_at, updated_at,"
                        + " kind, budget, item_count) values (1, now(), now(), now(), "
                        + values
                        + ")");
    }

    private void insertItem(long wishlistItemId) {
        jdbc.update(
                "insert into saved_combination_items (saved_combination_id, wishlist_item_id,"
                        + " saved_expected_price, created_at, updated_at)"
                        + " values (1, ?, 9000, now(), now())",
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
