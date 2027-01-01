package com.salect.wishlist.migration;

import static org.assertj.core.api.Assertions.assertThat;

import com.salect.SalectApplication;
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
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

/** 상품이 담긴 V25 DB에서 서버를 띄워, 고치기 전 이름은 비어 있고 묶음 키가 새 차콜 규칙으로 바뀌는지 확인한다. */
@Testcontainers
class WishlistMisreadNameMigrationTest {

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
        migrateToV25();
        jdbc.update("insert into users (created_at, updated_at) values (now(), now())");
    }

    @Test
    @DisplayName("기존 상품은 묶음 키만 다시 계산되고, 담은 행에는 빈 misread_name만 생긴다")
    void startServer_withV25Items_recalculatesKeysOnly() {
        insertItem("니트 팬츠차콜", "브랜드\n니트팬츠차콜");
        insertItem("니트 팬츠 chacoal", "브랜드\n니트팬츠chacoal");
        insertItem("니트 팬츠 블랙", "브랜드\n니트팬츠");
        insertItem("니트 올블랙", "브랜드\n니트올블랙");
        List<Map<String, Object>> before = items();

        startServer();

        assertThat(
                        jdbc.queryForList(
                                "select price_group_key from products order by id", String.class))
                .containsExactly("브랜드\n니트팬츠", "브랜드\n니트팬츠", "브랜드\n니트팬츠", "브랜드\n니트올블랙");
        List<Map<String, Object>> after = items();
        assertThat(after).allSatisfy(row -> assertThat(row).containsEntry("misread_name", null));
        after.forEach(row -> row.remove("misread_name"));
        assertThat(after).isEqualTo(before);
    }

    @Test
    @DisplayName("이 컬럼을 모르는 이전 버전 서버도 상품을 담을 수 있다")
    void insert_byPreviousVersion_hasNoMisreadName() {
        startServer();

        insertItem("니트", "브랜드\n니트");

        assertThat(items())
                .singleElement()
                .satisfies(row -> assertThat(row).containsEntry("misread_name", null));
    }

    private List<Map<String, Object>> items() {
        return jdbc.queryForList("select * from wishlist_items order by id");
    }

    // 이전 버전 서버가 담을 때처럼 새 컬럼을 적지 않는다
    private void insertItem(String name, String priceGroupKey) {
        jdbc.update(
                "insert into products (brand, name, price_group_key, created_at, updated_at)"
                        + " values ('브랜드', ?, ?, now(), now())",
                name,
                priceGroupKey);
        jdbc.update(
                "insert into wishlist_items (user_id, product_id, category, sale_price, priced_at,"
                        + " added_at, is_must_buy, created_at, updated_at)"
                        + " select 1, id, 'TOP', 10000, now(), now(), false, now(), now()"
                        + " from products where name = ?",
                name);
    }

    private static void startServer() {
        new SpringApplicationBuilder(SalectApplication.class)
                .web(WebApplicationType.SERVLET)
                .run(
                        "--server.port=0",
                        "--spring.datasource.url=" + POSTGRES.getJdbcUrl(),
                        "--spring.datasource.username=" + POSTGRES.getUsername(),
                        "--spring.datasource.password=" + POSTGRES.getPassword())
                .close();
    }

    private void migrateToV25() {
        Flyway.configure()
                .dataSource(dataSource)
                .locations("classpath:db/migration")
                .javaMigrations(
                        new PriceGroupKeyMigration(),
                        new PriceGroupKeyColorRuleMigration(),
                        new PriceGroupKeyColorWordsMigration(),
                        new PriceGroupKeyColorExceptionMigration())
                .target("25")
                .load()
                .migrate();
    }
}
