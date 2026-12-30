package com.salect.wishlist.migration;

import static org.assertj.core.api.Assertions.assertThat;

import com.salect.product.migration.PriceGroupKeyColorExceptionMigration;
import com.salect.product.migration.PriceGroupKeyColorRuleMigration;
import com.salect.product.migration.PriceGroupKeyColorWordsMigration;
import com.salect.product.migration.PriceGroupKeyMigration;
import java.util.List;
import java.util.Map;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

/** 상품이 담긴 V21 DB에 V22를 적용해, 기존 값은 그대로이고 담았을 때 가격만 채워지는지 확인한다. */
@Testcontainers
class ProductPriceMigrationTest {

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
        migrateTo("21");
        jdbc.update("insert into users (created_at, updated_at) values (now(), now())");
    }

    @Test
    @DisplayName("담은 뒤 가격이 그대로이고 확인을 기다리지 않는 상품만 담았을 때 가격을 채우고, 다른 값은 바뀌지 않는다")
    void migrate_existingItems_getAddedPriceOnlyWhenUnchanged() {
        insertItem("그대로", "2026-12-20T01:00:00Z");
        insertItem("바뀜", "2026-12-21T01:00:00Z");
        insertItem("확인 대기", "2026-12-20T01:00:00Z");
        jdbc.update(
                "update wishlist_items set is_price_check_needed = true where product_id ="
                        + " (select id from products where name = '확인 대기')");
        List<Map<String, Object>> before = jdbc.queryForList("select * from wishlist_items");

        migrateTo("22");

        assertThat(newColumns())
                .containsExactlyInAnyOrder(
                        "그대로 CAPTURED 10000 null null null",
                        "바뀜 CAPTURED null null null null",
                        "확인 대기 CAPTURED null null null null");
        List<Map<String, Object>> after = jdbc.queryForList("select * from wishlist_items");
        after.forEach(
                row ->
                        row.keySet()
                                .removeAll(
                                        List.of(
                                                "price_source",
                                                "added_price",
                                                "price_changed_at",
                                                "own_price",
                                                "own_priced_at")));
        assertThat(after).containsExactlyInAnyOrderElementsOf(before);
        assertThat(jdbc.queryForObject("select count(*) from product_prices", Integer.class))
                .isZero();
    }

    @Test
    @DisplayName("새 컬럼을 모르는 이전 버전 서버도 상품을 담을 수 있다")
    void insert_byPreviousVersion_usesDefaults() {
        migrateTo("22");

        insertItem("니트", "2026-12-20T01:00:00Z");

        assertThat(newColumns()).containsExactly("니트 CAPTURED null null null null");
    }

    // 이전 버전 서버가 담을 때처럼 새 컬럼을 적지 않는다
    private void insertItem(String name, String pricedAt) {
        jdbc.update(
                "insert into products (name, created_at, updated_at) values (?, now(), now())",
                name);
        jdbc.update(
                "insert into wishlist_items (user_id, product_id, category, sale_price,"
                        + " coupon_price, priced_at, added_at, is_must_buy, created_at, updated_at)"
                        + " select 1, id, 'TOP', 10000, 9000, cast(? as timestamptz),"
                        + " timestamptz '2026-12-20T01:00:00Z', true, now(), now()"
                        + " from products where name = ?",
                pricedAt,
                name);
    }

    private List<String> newColumns() {
        return jdbc.queryForList(
                "select concat_ws(' ', p.name, i.price_source,"
                        + " coalesce(i.added_price::text, 'null'),"
                        + " coalesce(i.price_changed_at::text, 'null'),"
                        + " coalesce(i.own_price::text, 'null'),"
                        + " coalesce(i.own_priced_at::text, 'null')) from wishlist_items i"
                        + " join products p on p.id = i.product_id",
                String.class);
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
