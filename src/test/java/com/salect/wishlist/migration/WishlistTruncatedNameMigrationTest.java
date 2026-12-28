package com.salect.wishlist.migration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.salect.SalectApplication;
import com.salect.product.migration.PriceGroupKeyMigration;
import com.salect.wishlist.dto.WishlistAddItemRequest;
import com.salect.wishlist.dto.WishlistAddRequest;
import com.salect.wishlist.dto.WishlistAddResult;
import com.salect.wishlist.dto.WishlistAddStatus;
import com.salect.wishlist.service.WishlistService;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

/** 상품이 담긴 V14 DB에서 서버를 띄워, 묶음 키가 새 규칙으로 바뀌고 이전 버전 서버의 담기도 그대로 되는지 확인한다. */
@Testcontainers
class WishlistTruncatedNameMigrationTest {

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
                .target("14")
                .load()
                .migrate();
        jdbc.update("insert into users (created_at, updated_at) values (now(), now())");
    }

    @Test
    @DisplayName("이미 있는 상품의 묶음 키를 새 색 규칙으로 다시 계산하고, 잘린 이름의 키는 비운다")
    void startServer_withExistingProducts_recalculatesKeys() {
        insertItem("니트 챠콜", "브랜드\n니트챠콜");
        insertItem("니트 블랙", "브랜드\n니트");
        insertItem("후디 블랙 에디션", "브랜드\n후디에디션");
        insertItem("레더 자...", "브랜드\n레더자");
        insertItem("레더 자…", "브랜드\n레더자");

        startServer().close();

        Map<String, String> keys = new HashMap<>();
        jdbc.query(
                "select name, price_group_key from products",
                row -> {
                    keys.put(row.getString(1), row.getString(2));
                });
        assertThat(keys)
                .containsEntry("니트 챠콜", "브랜드\n니트")
                .containsEntry("니트 블랙", "브랜드\n니트")
                .containsEntry("후디 블랙 에디션", "브랜드\n후디블랙에디션")
                .containsEntry("레더 자...", null)
                .containsEntry("레더 자…", null);
    }

    @Test
    @DisplayName("이전 버전 서버가 담은 상품은 그대로 보이고, 같은 상품을 또 담는 것은 계속 막는다")
    void add_itemsFromPreviousVersion_areKept() {
        Long existing = insertItem("니트", "브랜드\n니트");

        try (ConfigurableApplicationContext context = startServer()) {
            Long addedByPreviousVersion = insertItem("셔츠", "브랜드\n셔츠");
            assertThatThrownBy(() -> insertWishlistItem("셔츠"))
                    .isInstanceOf(DuplicateKeyException.class);
            WishlistService wishlistService = context.getBean(WishlistService.class);

            List<WishlistAddResult> results =
                    wishlistService
                            .add(1L, new WishlistAddRequest(List.of(item("니트"), item("셔츠"))))
                            .results();

            assertThat(results)
                    .extracting(WishlistAddResult::status)
                    .containsOnly(WishlistAddStatus.ALREADY_IN);
            assertThat(results)
                    .extracting(result -> result.item().id())
                    .containsExactly(existing, addedByPreviousVersion);
        }
    }

    // 이전 버전 서버가 담을 때처럼 새 컬럼을 적지 않는다
    private Long insertItem(String name, String priceGroupKey) {
        jdbc.update(
                "insert into products (brand, name, price_group_key, created_at, updated_at)"
                        + " values ('브랜드', ?, ?, now(), now())",
                name,
                priceGroupKey);
        return insertWishlistItem(name);
    }

    private Long insertWishlistItem(String name) {
        return jdbc.queryForObject(
                "insert into wishlist_items (user_id, product_id, category, sale_price, priced_at,"
                        + " added_at, is_must_buy, is_price_check_needed, is_added_price_recorded,"
                        + " is_recordable_on_confirm, created_at, updated_at)"
                        + " select 1, id, 'ETC', 1000, now(), now(), false, false, true, true,"
                        + " now(), now() from products where name = ? returning id",
                Long.class,
                name);
    }

    private static WishlistAddItemRequest item(String name) {
        return new WishlistAddItemRequest("브랜드", name, null, null, 1_000, null, null, false, false);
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
