package com.salect.notification.migration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

/** 회원이 이미 있는 V10 DB에 V11을 적용해, 기존 회원과 이전 버전 서버에 영향이 없는지 확인한다. */
@Testcontainers
class NotificationMigrationTest {

    // 이전 버전 서버가 회원을 만들 때처럼 새 컬럼을 적지 않는다
    private static final String INSERT_USER =
            "insert into users (is_demo, musinsa_grade, budget, created_at, updated_at)"
                    + " values (false, null, null, now(), now()) returning id";

    @Container
    private static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:17");

    private DriverManagerDataSource dataSource;
    private JdbcTemplate jdbc;
    private Long existingUserId;

    @BeforeEach
    void setUp() {
        dataSource =
                new DriverManagerDataSource(
                        POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword());
        jdbc = new JdbcTemplate(dataSource);
        jdbc.execute("drop schema public cascade");
        jdbc.execute("create schema public");
        migrateTo("10");
        existingUserId = insertUser();
        migrateTo("11");
    }

    @Test
    @DisplayName("기존 회원도, 새 컬럼을 모르는 서버가 만든 회원도 두 알림이 켜져 있다")
    void migrate_existingAndNewUsers_haveBothEnabled() {
        insertUser();

        assertThat(
                        jdbc.queryForObject(
                                "select count(*) from users"
                                        + " where is_recombination_notification_enabled"
                                        + " and is_coupon_deadline_notification_enabled",
                                Integer.class))
                .isEqualTo(2);
    }

    @Test
    @DisplayName("기기를 모르는 서버가 회원만 지워도 성공하고, 그 회원의 기기만 함께 지워진다")
    void deleteUser_byOldServer_deletesOnlyOwnDevices() {
        Long otherUserId = insertUser();
        insertDevice(existingUserId, "mine");
        insertDevice(otherUserId, "others");

        jdbc.update("delete from users where id = ?", existingUserId);

        assertThat(jdbc.queryForList("select fid from user_devices", String.class))
                .containsExactly("others");
    }

    @Test
    @DisplayName("같은 fid는 회원이 달라도 두 번 저장되지 않는다")
    void insertDevice_duplicateFid_isRejected() {
        insertDevice(existingUserId, "same");

        assertThatThrownBy(() -> insertDevice(insertUser(), "same"))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    private Long insertUser() {
        return jdbc.queryForObject(INSERT_USER, Long.class);
    }

    private void insertDevice(Long userId, String fid) {
        jdbc.update(
                "insert into user_devices (user_id, fid, created_at, updated_at)"
                        + " values (?, ?, now(), now())",
                userId,
                fid);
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
