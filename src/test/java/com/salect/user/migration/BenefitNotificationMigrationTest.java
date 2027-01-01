package com.salect.user.migration;

import static org.assertj.core.api.Assertions.assertThat;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

/** 회원이 이미 있는 V23 DB에 V24를 적용해, 기존 회원과 이전 버전 서버에 영향이 없는지 확인한다. */
@Testcontainers
class BenefitNotificationMigrationTest {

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
        migrateTo("23");
        jdbc.update(INSERT_USER);
        migrateTo("24");
    }

    @Test
    @DisplayName("기존 회원도, 새 컬럼을 모르는 서버가 만든 회원도 혜택 알림에 동의하지 않음이다")
    void migrate_existingAndNewUsers_areNotAgreed() {
        jdbc.update(INSERT_USER);

        assertThat(
                        jdbc.queryForObject(
                                "select count(*) from users"
                                        + " where not is_benefit_notification_agreed"
                                        + " and benefit_notification_changed_at is null",
                                Integer.class))
                .isEqualTo(2);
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
