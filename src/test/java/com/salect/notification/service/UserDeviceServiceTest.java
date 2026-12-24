package com.salect.notification.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.salect.global.error.BusinessException;
import com.salect.global.error.ErrorCode;
import com.salect.support.Concurrently;
import com.salect.support.MutableClock;
import com.salect.support.ServiceDbTest;
import java.sql.Timestamp;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.stream.IntStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.RepeatedTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

/** 기기 등록·이동·해제와 10대 제한을, 동시 요청까지 포함해 실제 PostgreSQL에서 확인한다. */
@ServiceDbTest
@Import(UserDeviceService.class)
class UserDeviceServiceTest {

    @Autowired private UserDeviceService userDeviceService;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private MutableClock clock;
    @Autowired private TransactionTemplate transactionTemplate;

    private Long userId;
    private Long otherUserId;

    @BeforeEach
    void setUp() {
        userId = insertUser();
        otherUserId = insertUser();
    }

    @Test
    @DisplayName("한 회원이 여러 기기를 등록할 수 있다")
    void register_newDevices_areSaved() {
        userDeviceService.register(userId, "phone");
        userDeviceService.register(userId, "tablet");

        assertThat(fidsOf(userId)).containsExactlyInAnyOrder("phone", "tablet");
    }

    @Test
    @DisplayName("이미 등록한 기기를 다시 등록하면 갱신 시각만 바뀐다")
    void register_again_changesOnlyUpdatedAt() {
        userDeviceService.register(userId, "phone");
        Map<String, Object> before = device("phone");
        clock.advance(Duration.ofHours(1));

        userDeviceService.register(userId, "phone");

        Map<String, Object> after = device("phone");
        assertThat(after.get("id")).isEqualTo(before.get("id"));
        assertThat(after.get("user_id")).isEqualTo(userId);
        assertThat(after.get("created_at")).isEqualTo(before.get("created_at"));
        assertThat(((Timestamp) after.get("updated_at")).toInstant()).isEqualTo(clock.instant());
    }

    @Test
    @DisplayName("다른 회원에게 등록된 기기를 등록하면 지금 회원에게만 남는다")
    void register_othersDevice_movesToCurrentUser() {
        userDeviceService.register(otherUserId, "phone");
        userDeviceService.register(otherUserId, "tablet");

        userDeviceService.register(userId, "phone");

        assertThat(fidsOf(userId)).containsExactly("phone");
        assertThat(fidsOf(otherUserId)).containsExactly("tablet");
    }

    @Test
    @DisplayName("11번째 기기를 등록하면 가장 오래전에 갱신된 내 기기만 지워진다")
    void register_overLimit_deletesLeastRecentlyUpdated() {
        userDeviceService.register(otherUserId, "others-old");
        registerMany(userId, "d", 10);
        clock.advance(Duration.ofMinutes(1));
        userDeviceService.register(userId, "d1");
        assertThat(fidsOf(userId)).hasSize(10);

        clock.advance(Duration.ofMinutes(1));
        userDeviceService.register(userId, "new");

        assertThat(fidsOf(userId))
                .containsExactlyInAnyOrder(
                        "d1", "d3", "d4", "d5", "d6", "d7", "d8", "d9", "d10", "new");
        assertThat(fidsOf(otherUserId)).containsExactly("others-old");
    }

    @Test
    @DisplayName("서버 시계가 뒤로 가도 방금 등록한 기기는 지우지 않는다")
    void register_overLimitWithEarlierClock_keepsNewDevice() {
        registerMany(userId, "d", 10);
        clock.advance(Duration.ofHours(-1));

        userDeviceService.register(userId, "new");

        assertThat(fidsOf(userId)).hasSize(10).contains("new").doesNotContain("d1");
    }

    @Test
    @DisplayName("없는 회원이면 A001이고 기기를 남기지 않는다")
    void register_missingUser_isUnauthorized() {
        assertThatThrownBy(() -> userDeviceService.register(-1L, "phone"))
                .isInstanceOfSatisfying(
                        BusinessException.class,
                        e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.UNAUTHORIZED));
        assertThat(countDevices()).isZero();
    }

    @Test
    @DisplayName("해제하면 그 기기만 지워진다")
    void unregister_ownDevice_deletesOnlyThat() {
        userDeviceService.register(userId, "phone");
        userDeviceService.register(userId, "tablet");

        userDeviceService.unregister(userId, "phone");

        assertThat(fidsOf(userId)).containsExactly("tablet");
    }

    @Test
    @DisplayName("남의 기기나 없는 기기를 해제하면 아무 일도 하지 않는다")
    void unregister_othersOrUnknownDevice_isIgnored() {
        userDeviceService.register(otherUserId, "phone");

        assertThatCode(
                        () -> {
                            userDeviceService.unregister(userId, "phone");
                            userDeviceService.unregister(userId, "unknown");
                        })
                .doesNotThrowAnyException();

        assertThat(fidsOf(otherUserId)).containsExactly("phone");
    }

    @Test
    @DisplayName("모두 지우면 그 회원의 기기만 지워진다")
    void deleteAll_deletesOnlyOwnDevices() {
        userDeviceService.register(userId, "phone");
        userDeviceService.register(userId, "tablet");
        userDeviceService.register(otherUserId, "others-phone");

        userDeviceService.deleteAll(userId);

        assertThat(fidsOf(userId)).isEmpty();
        assertThat(fidsOf(otherUserId)).containsExactly("others-phone");
    }

    @RepeatedTest(10)
    @DisplayName("여러 회원이 같은 기기를 동시에 등록해도 모두 성공하고 한 회원에게만 남는다")
    @SuppressWarnings("unchecked") // 제네릭 배열은 만들 수 없다
    void register_sameFidConcurrently_leavesOneOwner() throws Exception {
        List<Long> userIds = List.of(userId, otherUserId, insertUser(), insertUser(), insertUser());

        List<Object> results =
                Concurrently.run(
                        userIds.stream()
                                .map(id -> registration(id, "phone"))
                                .toArray(Callable[]::new));

        assertThat(results).containsOnly("done");
        assertThat(countDevices()).isEqualTo(1);
    }

    @RepeatedTest(5)
    @DisplayName("한 회원이 새 기기를 동시에 등록해도 10대를 넘지 않는다")
    @SuppressWarnings("unchecked") // 제네릭 배열은 만들 수 없다
    void register_sameUserConcurrently_keepsLimit() throws Exception {
        registerMany(userId, "d", 9);

        List<Object> results =
                Concurrently.run(
                        IntStream.rangeClosed(1, 6)
                                .mapToObj(n -> registration(userId, "new" + n))
                                .toArray(Callable[]::new));

        assertThat(results).containsOnly("done");
        assertThat(fidsOf(userId)).hasSize(10);
    }

    // 두 회원이 서로의 기기를 가져가면서 기다리면 교착이 된다
    @Test
    @DisplayName("지울 기기를 다른 회원이 가져가는 중이면 기다리지 않고 등록을 끝낸다")
    void register_overLimitWhileOldestIsMoving_doesNotWait() {
        registerMany(userId, "d", 10);

        transactionTemplate.executeWithoutResult(
                status -> {
                    userDeviceService.register(otherUserId, "d1");
                    CompletableFuture<Void> registration =
                            CompletableFuture.runAsync(
                                    () -> userDeviceService.register(userId, "new"));
                    assertThatCode(() -> registration.get(5, TimeUnit.SECONDS))
                            .doesNotThrowAnyException();
                });

        assertThat(fidsOf(userId)).hasSize(10).contains("new", "d2").doesNotContain("d1");
        assertThat(fidsOf(otherUserId)).containsExactly("d1");
    }

    @RepeatedTest(10)
    @DisplayName("기기가 가득 찬 두 회원이 서로의 가장 오래된 기기를 동시에 등록해도 교착이 없다")
    void register_swappingOldestDevices_succeeds() throws Exception {
        registerMany(userId, "a", 10);
        registerMany(otherUserId, "b", 10);

        List<Object> results =
                Concurrently.run(registration(userId, "b1"), registration(otherUserId, "a1"));

        assertThat(results).containsOnly("done");
        assertThat(fidsOf(userId)).hasSizeLessThanOrEqualTo(10).contains("b1");
        assertThat(fidsOf(otherUserId)).hasSizeLessThanOrEqualTo(10).contains("a1");
    }

    private Callable<Object> registration(Long ownerId, String fid) {
        return () -> {
            userDeviceService.register(ownerId, fid);
            return "done";
        };
    }

    /** prefix1이 가장 오래된 기기가 되도록 1분 간격으로 등록한다. */
    private void registerMany(Long ownerId, String prefix, int count) {
        for (int n = 1; n <= count; n++) {
            clock.advance(Duration.ofMinutes(1));
            userDeviceService.register(ownerId, prefix + n);
        }
    }

    private Map<String, Object> device(String fid) {
        return jdbc.queryForMap("select * from user_devices where fid = ?", fid);
    }

    private List<String> fidsOf(Long ownerId) {
        return jdbc.queryForList(
                "select fid from user_devices where user_id = ?", String.class, ownerId);
    }

    private Integer countDevices() {
        return jdbc.queryForObject("select count(*) from user_devices", Integer.class);
    }

    private Long insertUser() {
        return jdbc.queryForObject(
                "insert into users (created_at, updated_at) values (now(), now()) returning id",
                Long.class);
    }
}
