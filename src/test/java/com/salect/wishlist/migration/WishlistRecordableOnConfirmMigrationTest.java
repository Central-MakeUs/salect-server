package com.salect.wishlist.migration;

import static org.assertj.core.api.Assertions.assertThat;

import com.salect.SalectApplication;
import com.salect.product.migration.PriceGroupKeyMigration;
import com.salect.wishlist.service.WishlistService;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

/** 확인을 기다리는 상품이 이미 있는 V9 DB에서 서버를 띄워, 기존 상품과 이전 버전 서버가 담은 상품의 확인이 그대로 기록되는지 본다. */
@Testcontainers
class WishlistRecordableOnConfirmMigrationTest {

    @Container
    private static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:17");

    private JdbcTemplate jdbc;

    @BeforeEach
    void setUp() {
        DriverManagerDataSource dataSource =
                new DriverManagerDataSource(
                        POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword());
        jdbc = new JdbcTemplate(dataSource);
        jdbc.execute("drop schema public cascade");
        jdbc.execute("create schema public");
        Flyway.configure()
                .dataSource(dataSource)
                .locations("classpath:db/migration")
                .javaMigrations(new PriceGroupKeyMigration())
                .target("9")
                .load()
                .migrate();
        jdbc.update("insert into users (created_at, updated_at) values (now(), now())");
    }

    @Test
    @DisplayName("V9에서 기다리던 상품과 V10을 모르는 서버가 담은 상품은 [맞아요]를 누르면 기록된다")
    void confirmPrice_waitingItemFromPreviousVersion_isRecorded() {
        Long existing = insertWaitingItem("니트", 30_000);

        try (ConfigurableApplicationContext context = startServer()) {
            Long addedByPreviousVersion = insertWaitingItem("셔츠", 20_000);
            WishlistService wishlistService = context.getBean(WishlistService.class);

            wishlistService.confirmPrice(1L, existing, 30_000);
            wishlistService.confirmPrice(1L, addedByPreviousVersion, 20_000);
        }

        assertThat(
                        jdbc.queryForList(
                                "select sale_price from price_records"
                                        + " where source = 'USER_CONFIRMED' order by sale_price",
                                Integer.class))
                .containsExactly(20_000, 30_000);
    }

    // 이전 버전 서버가 담을 때처럼 새 컬럼을 적지 않는다
    private Long insertWaitingItem(String name, int salePrice) {
        Long productId =
                jdbc.queryForObject(
                        "insert into products (brand, name, created_at, updated_at)"
                                + " values ('브랜드', ?, now(), now()) returning id",
                        Long.class,
                        name);
        return jdbc.queryForObject(
                "insert into wishlist_items (user_id, product_id, category, sale_price, priced_at,"
                        + " added_at, is_must_buy, is_price_check_needed,"
                        + " is_added_price_recorded, created_at, updated_at)"
                        + " values (1, ?, 'ETC', ?, now(), now(), false, true, false, now(), now())"
                        + " returning id",
                Long.class,
                productId,
                salePrice);
    }

    private static ConfigurableApplicationContext startServer() {
        return new SpringApplicationBuilder(SalectApplication.class)
                .web(WebApplicationType.SERVLET)
                .run(
                        "--server.port=0",
                        "--spring.datasource.url=" + POSTGRES.getJdbcUrl(),
                        "--spring.datasource.username=" + POSTGRES.getUsername(),
                        "--spring.datasource.password=" + POSTGRES.getPassword());
    }
}
