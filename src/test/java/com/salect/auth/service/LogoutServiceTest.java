package com.salect.auth.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;

import com.salect.global.security.JwtConfig;
import com.salect.notification.service.UserDeviceService;
import com.salect.support.ServiceDbTest;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.transaction.support.TransactionTemplate;

/** 로그아웃이 토큰과 기기를 한 번에 지우는지 실제 PostgreSQL에서 확인한다. */
@ServiceDbTest
@Import({
    LogoutService.class,
    TokenService.class,
    AccessTokenIssuer.class,
    UserDeviceService.class,
    JwtConfig.class
})
class LogoutServiceTest {

    @Autowired private LogoutService logoutService;
    @Autowired private TokenService tokenService;
    @MockitoSpyBean private UserDeviceService userDeviceService;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private TransactionTemplate transactionTemplate;

    private Long userId;
    private Long otherUserId;
    private String refreshToken;

    @BeforeEach
    void setUp() {
        userId = insertUser();
        otherUserId = insertUser();
        refreshToken = tokenService.issue(userId).refreshToken();
        userDeviceService.register(userId, "phone");
        userDeviceService.register(userId, "tablet");
        userDeviceService.register(otherUserId, "others-phone");
    }

    @Test
    @DisplayName("fid를 보내면 이 기기의 로그인과 그 기기만 지운다")
    void logout_withFid_deletesTokenAndThatDevice() {
        tokenService.issue(userId);

        logoutService.logout(userId, refreshToken, "phone");

        assertThat(countTokens()).isEqualTo(1);
        assertThat(fids()).containsExactly("others-phone", "tablet");
    }

    @Test
    @DisplayName("fid가 없으면 로그인만 끝내고 기기는 모두 그대로 둔다")
    void logout_withoutFid_keepsDevices() {
        logoutService.logout(userId, refreshToken, null);

        assertThat(countTokens()).isZero();
        assertThat(fids()).containsExactly("others-phone", "phone", "tablet");
    }

    @Test
    @DisplayName("남의 기기나 없는 기기를 보내도 로그인은 끝나고 기기는 그대로다")
    void logout_othersOrUnknownFid_isIgnored() {
        logoutService.logout(userId, refreshToken, "others-phone");
        logoutService.logout(userId, refreshToken, "unknown");

        assertThat(countTokens()).isZero();
        assertThat(fids()).containsExactly("others-phone", "phone", "tablet");
    }

    @Test
    @DisplayName("토큰이 이미 없어도 보낸 기기는 지운다")
    void logout_unknownToken_stillDeletesDevice() {
        logoutService.logout(userId, "unknown-token", "phone");

        assertThat(countTokens()).isEqualTo(1);
        assertThat(fids()).containsExactly("others-phone", "tablet");
    }

    @Test
    @DisplayName("기기를 지우지 못하면 로그아웃도 되돌린다")
    void logout_deviceDeletionFails_keepsToken() {
        doThrow(new IllegalStateException()).when(userDeviceService).unregister(any(), any());

        assertThatThrownBy(() -> logoutService.logout(userId, refreshToken, "phone"))
                .isInstanceOf(IllegalStateException.class);

        assertThat(countTokens()).isEqualTo(1);
    }

    @Test
    @DisplayName("기기 등록이 커밋되기 전에 로그아웃하면 기다렸다가 막 등록된 기기까지 지운다")
    void logout_duringRegistration_leavesNoDevice() throws Exception {
        CompletableFuture<Void> logout =
                transactionTemplate.execute(
                        status -> {
                            userDeviceService.register(userId, "new");
                            CompletableFuture<Void> started =
                                    CompletableFuture.runAsync(
                                            () ->
                                                    logoutService.logout(
                                                            userId, "unknown-token", "new"));
                            assertThatThrownBy(() -> started.get(500, TimeUnit.MILLISECONDS))
                                    .as("등록이 끝날 때까지 기다려야 한다")
                                    .isInstanceOf(TimeoutException.class);
                            return started;
                        });

        logout.get(10, TimeUnit.SECONDS);

        assertThat(fids()).containsExactly("others-phone", "phone", "tablet");
    }

    private Integer countTokens() {
        return jdbc.queryForObject("select count(*) from refresh_tokens", Integer.class);
    }

    private List<String> fids() {
        return jdbc.queryForList("select fid from user_devices order by fid", String.class);
    }

    private Long insertUser() {
        return jdbc.queryForObject(
                "insert into users (created_at, updated_at) values (now(), now()) returning id",
                Long.class);
    }
}
