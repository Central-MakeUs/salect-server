package com.salect.user.migration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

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

/** 회원이 이미 있는 V12 DB에 V13을 적용해, 기존 회원과 이전 버전 서버에 영향이 없는지 확인한다. */
@Testcontainers
class UserNameMigrationTest {

    // 이전 버전 서버가 회원을 만들 때처럼 새 컬럼을 적지 않는다
    private static final String INSERT_USER =
            "insert into users (is_demo, created_at, updated_at) values (false, now(), now())";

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
        migrateTo("12");
        jdbc.update(INSERT_USER);
        migrateTo("13");
    }

    @Test
    @DisplayName("기존 회원의 이름은 null이고, 새 컬럼을 모르는 서버도 회원을 만들 수 있다")
    void migrate_withExistingUser_keepsUserWithNullName() {
        assertThatCode(() -> jdbc.update(INSERT_USER)).doesNotThrowAnyException();

        assertThat(
                        jdbc.queryForObject(
                                "select count(*) from users where name is null", Integer.class))
                .isEqualTo(2);
    }

    @ParameterizedTest
    @ValueSource(ints = {1, 100})
    @DisplayName("1자와 100자는 저장된다")
    void update_boundaryLength_succeeds(int length) {
        assertThat(jdbc.update("update users set name = ?", "가".repeat(length))).isEqualTo(1);
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 101})
    @DisplayName("빈 이름과 101자는 DB도 거부한다")
    void update_invalidLength_isRejected(int length) {
        assertThatThrownBy(() -> jdbc.update("update users set name = ?", "가".repeat(length)))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    private void migrateTo(String version) {
        Flyway.configure()
                .dataSource(dataSource)
                .locations("classpath:db/migration")
                .target(version)
                .load()
                .migrate();
    }
}
