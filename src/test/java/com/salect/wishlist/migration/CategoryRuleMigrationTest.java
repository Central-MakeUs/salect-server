package com.salect.wishlist.migration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.salect.product.migration.PriceGroupKeyColorExceptionMigration;
import com.salect.product.migration.PriceGroupKeyColorRuleMigration;
import com.salect.product.migration.PriceGroupKeyColorWordsMigration;
import com.salect.product.migration.PriceGroupKeyMigration;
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

/** V21의 제약이 요청 검증을 거치지 않은 틀린 규칙도 막는지 확인한다. */
@Testcontainers
class CategoryRuleMigrationTest {

    @Container
    private static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:17");

    private static JdbcTemplate jdbc;

    @BeforeAll
    static void migrate() {
        DriverManagerDataSource dataSource =
                new DriverManagerDataSource(
                        POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword());
        Flyway.configure()
                .dataSource(dataSource)
                .locations("classpath:db/migration")
                .javaMigrations(
                        new PriceGroupKeyMigration(),
                        new PriceGroupKeyColorRuleMigration(),
                        new PriceGroupKeyColorWordsMigration(),
                        new PriceGroupKeyColorExceptionMigration())
                .target("21")
                .load()
                .migrate();
        jdbc = new JdbcTemplate(dataSource);
    }

    @BeforeEach
    void setUp() {
        jdbc.execute("truncate category_rules");
    }

    @Test
    @DisplayName("조건이 하나라도 다른 규칙은 모두 저장한다")
    void insert_valid_isSaved() {
        insert("'MODEL', '구름상점', '별빛', null, 'SHOES', true, false");
        insert("'MODEL', '바람상점', '별빛', null, 'SHOES', false, false");
        insert("'BRAND', '구름상점', null, null, 'SHOES', false, true");
        insert("'WORD', '구름상점', '별빛', '후디', 'OUTER', false, false");
        insert("'WORD', null, '별빛', '후디', 'OUTER', false, false");

        assertThat(jdbc.queryForObject("select count(*) from category_rules", Integer.class))
                .isEqualTo(5);
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "'OTHER', '구름상점', '별빛', null, 'SHOES', false, false",
                "'MODEL', null, '별빛', null, 'SHOES', false, false",
                "'MODEL', '구름상점', null, null, 'SHOES', false, false",
                "'MODEL', '구름상점', '별빛', '후디', 'SHOES', false, false",
                "'MODEL', '구름상점', '별빛', null, null, false, false",
                "'MODEL', '구름상점', '별빛', null, 'SHOES', false, true",
                "'BRAND', null, null, null, 'SHOES', false, false",
                "'BRAND', '구름상점', '별빛', null, 'SHOES', false, false",
                "'BRAND', '구름상점', null, null, 'SHOES', true, false",
                "'WORD', '구름상점', null, '후디', 'SHOES', false, false",
                "'WORD', '구름상점', '별빛', null, 'SHOES', false, false"
            })
    @DisplayName("종류에 필요한 값이 없거나 쓰지 않는 값이 있으면 저장하지 않는다")
    void insert_invalid_isRejected(String values) {
        assertThatThrownBy(() -> insert(values))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "'MODEL', '구름상점', '별빛', null, '%s', false, false",
                "'BRAND', '구름상점', null, null, '%s', false, false",
                "'WORD', null, '별빛', '후디', '%s', false, false"
            })
    @DisplayName("조건이 같은 규칙은 분류가 달라도 하나만 저장한다")
    void insert_sameCondition_isRejected(String values) {
        insert(values.formatted("SHOES"));

        assertThatThrownBy(() -> insert(values.formatted("BAG")))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    private static void insert(String values) {
        jdbc.update(
                "insert into category_rules (type, brand, name_part, last_word, category,"
                        + " is_before_words, is_usable_when_truncated, created_at, updated_at)"
                        + " values (%s, now(), now())".formatted(values));
    }
}
