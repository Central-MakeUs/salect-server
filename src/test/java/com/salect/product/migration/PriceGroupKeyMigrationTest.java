package com.salect.product.migration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

import com.salect.SalectApplication;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

/** 상품이 이미 있는 DB에서 서버를 띄워, 가격 묶음 키를 채우고 이전 버전도 그대로 뜰 수 있는지 확인한다. */
@Testcontainers
class PriceGroupKeyMigrationTest {

    private static final String KEY_OF = "select price_group_key from products where name = ?";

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
                .target("3")
                .load()
                .migrate();
    }

    @Test
    @DisplayName("V3까지 적용된 DB의 상품은 서버가 뜰 때 키가 채워지고, 브랜드가 없으면 null로 둔다")
    void startServer_withExistingProducts_fillsKeys() {
        insertProduct("브랜드", "니트 블랙");
        insertProduct("브랜드", "니트 네이비");
        insertProduct("다른 브랜드", "니트 화이트");
        insertProduct(null, "니트 그린");

        startServer();

        assertThat(keyOf("니트 블랙")).isNotNull().isEqualTo(keyOf("니트 네이비"));
        assertThat(keyOf("니트 화이트")).isNotNull().isNotEqualTo(keyOf("니트 블랙"));
        assertThat(keyOf("니트 그린")).isNull();
    }

    @Test
    @DisplayName("한 번에 읽는 개수보다 상품이 많아도 빠짐없이 채운다")
    void startServer_withManyProducts_fillsAll() {
        jdbc.update(
                "insert into products (brand, name, created_at, updated_at)"
                        + " select '브랜드', '상품 ' || n, now(), now()"
                        + " from generate_series(1, 2500) n");

        startServer();

        assertThat(
                        jdbc.queryForObject(
                                "select count(distinct price_group_key) from products",
                                Integer.class))
                .isEqualTo(2500);
    }

    @Test
    @DisplayName("서버를 다시 띄워도 이미 끝난 계산을 되풀이하지 않는다")
    void restartServer_doesNotRecalculate() {
        insertProduct("브랜드", "니트 블랙");
        startServer();
        jdbc.update("update products set price_group_key = 'other'");

        startServer();

        assertThat(keyOf("니트 블랙")).isEqualTo("other");
    }

    @Test
    @DisplayName("V17까지 적용된 DB의 상품은 바뀐 색 규칙으로 다시 계산한다")
    void startServer_afterV17_recalculates() {
        insertProduct("브랜드", "니트 블랙");
        insertProduct("브랜드", "니트 딥블루");
        Flyway.configure()
                .dataSource(jdbc.getDataSource())
                .locations("classpath:db/migration")
                .javaMigrations(
                        new PriceGroupKeyMigration(),
                        new PriceGroupKeyColorRuleMigration(),
                        new PriceGroupKeyColorWordsMigration())
                .target("17")
                .load()
                .migrate();
        jdbc.update("update products set price_group_key = 'old' where name = '니트 딥블루'");

        startServer();

        assertThat(keyOf("니트 딥블루")).isEqualTo(keyOf("니트 블랙"));
    }

    @Test
    @DisplayName("새 버전이 적용된 DB에서 V3까지만 아는 이전 버전도 Flyway 검증을 통과한다")
    void validate_byPreviousVersion_succeeds(@TempDir Path previousMigrations) throws IOException {
        for (String file :
                List.of(
                        "V1__create_auth_tables.sql",
                        "V2__create_social_unlink_tasks.sql",
                        "V3__create_wishlist_tables.sql")) {
            try (InputStream sql = getClass().getResourceAsStream("/db/migration/" + file)) {
                Files.copy(sql, previousMigrations.resolve(file));
            }
        }
        startServer();

        Flyway previous =
                Flyway.configure()
                        .dataSource(jdbc.getDataSource())
                        .locations("filesystem:" + previousMigrations)
                        .load();

        assertThatCode(previous::migrate).doesNotThrowAnyException();
        assertThat(
                        jdbc.queryForList(
                                "select version from flyway_schema_history order by installed_rank",
                                String.class))
                .containsExactly(
                        "1", "2", "3", "4", "5", "6", "7", "8", "9", "10", "11", "12", "13", "14",
                        "15", "16", "17", "18", "19", "20", "21", "22", "23", "24", "25", "26",
                        "27", "28");
    }

    private static void startServer() {
        try (ConfigurableApplicationContext context =
                new SpringApplicationBuilder(SalectApplication.class)
                        .web(WebApplicationType.SERVLET)
                        .run(
                                "--server.port=0",
                                "--spring.datasource.url=" + POSTGRES.getJdbcUrl(),
                                "--spring.datasource.username=" + POSTGRES.getUsername(),
                                "--spring.datasource.password=" + POSTGRES.getPassword())) {
            assertThat(context.isRunning()).isTrue();
        }
    }

    private void insertProduct(String brand, String name) {
        jdbc.update(
                "insert into products (brand, name, created_at, updated_at)"
                        + " values (?, ?, now(), now())",
                brand,
                name);
    }

    private String keyOf(String name) {
        return jdbc.queryForObject(KEY_OF, String.class, name);
    }
}
