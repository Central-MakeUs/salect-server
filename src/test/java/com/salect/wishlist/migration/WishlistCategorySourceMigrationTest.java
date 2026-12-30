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

/** 상품이 담긴 V19 DB에 V20을 적용해, 기존 상품은 그대로이고 분류가 어디서 왔는지만 채워지는지 확인한다. */
@Testcontainers
class WishlistCategorySourceMigrationTest {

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
        migrateTo("19");
        jdbc.update("insert into users (created_at, updated_at) values (now(), now())");
    }

    @Test
    @DisplayName("분류가 ETC인 상품은 GUESSED, 나머지는 CAPTURED가 되고 다른 값은 바뀌지 않는다")
    void migrate_existingItems_getSourceOnly() {
        insertItem("니트", "TOP");
        insertItem("가방", "BAG");
        insertItem("라인", "ETC");
        List<Map<String, Object>> before = jdbc.queryForList("select * from wishlist_items");

        migrateTo("20");

        assertThat(sources()).containsExactlyInAnyOrder("니트 CAPTURED", "가방 CAPTURED", "라인 GUESSED");
        List<Map<String, Object>> after = jdbc.queryForList("select * from wishlist_items");
        after.forEach(row -> row.remove("category_source"));
        assertThat(after).containsExactlyInAnyOrderElementsOf(before);
    }

    @Test
    @DisplayName("이 컬럼을 모르는 이전 버전 서버도 상품을 담을 수 있고, 그 분류는 다른 회원에게 쓰지 않는 GUESSED다")
    void insert_byPreviousVersion_isGuessed() {
        migrateTo("20");

        insertItem("니트", "TOP");

        assertThat(sources()).containsExactly("니트 GUESSED");
    }

    // 이전 버전 서버가 담을 때처럼 새 컬럼을 적지 않는다
    private void insertItem(String name, String category) {
        jdbc.update(
                "insert into products (name, created_at, updated_at) values (?, now(), now())",
                name);
        jdbc.update(
                "insert into wishlist_items (user_id, product_id, category, sub_category,"
                        + " option_text, sale_price, coupon_price, priced_at, added_at, is_must_buy,"
                        + " created_at, updated_at)"
                        + " select 1, id, ?, '세부', '메모', 10000, 9000, now(), now(), true,"
                        + " now(), now() from products where name = ?",
                category,
                name);
    }

    private List<String> sources() {
        return jdbc.queryForList(
                "select p.name || ' ' || i.category_source from wishlist_items i"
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
