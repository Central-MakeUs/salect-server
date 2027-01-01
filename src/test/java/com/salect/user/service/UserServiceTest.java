package com.salect.user.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;

import com.salect.auth.domain.SocialProvider;
import com.salect.auth.service.SocialAccountService;
import com.salect.global.error.BusinessException;
import com.salect.global.error.ErrorCode;
import com.salect.global.security.JwtConfig;
import com.salect.global.security.SocialAuthorizationRevoker;
import com.salect.global.security.SocialIdTokenVerifier;
import com.salect.global.security.SocialUnlinker;
import com.salect.support.Concurrently;
import com.salect.support.MutableClock;
import com.salect.support.ServiceDbTest;
import com.salect.terms.domain.TermsType;
import com.salect.terms.dto.TermsAgreementResponse;
import com.salect.terms.service.TermsService;
import com.salect.user.domain.User;
import com.salect.user.dto.NotificationSettingsResponse;
import com.salect.user.dto.UserResponse;
import com.salect.user.repository.UserRepository;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Named;
import org.junit.jupiter.api.RepeatedTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.invocation.InvocationOnMock;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.transaction.support.TransactionTemplate;

/** 회원 설정의 저장과 조회, 동시에 온 저장과 탈퇴를 실제 PostgreSQL에서 확인한다. */
@ServiceDbTest
@Import({WithdrawalServiceTest.Services.class, JwtConfig.class})
class UserServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-30T05:12:00Z");

    @Autowired private UserService userService;
    @Autowired private UserDeletionService userDeletionService;
    @Autowired private UserRepository userRepository;
    @Autowired private MutableClock clock;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private TransactionTemplate transactionTemplate;
    @MockitoSpyBean private SocialAccountService socialAccountService;
    @MockitoSpyBean private TermsService termsService;
    @MockitoBean private SocialIdTokenVerifier idTokenVerifier;
    @MockitoBean private SocialUnlinker unlinker;
    @MockitoBean private SocialAuthorizationRevoker revoker;

    private Long userId;

    @BeforeEach
    void setUp() {
        clock.set(NOW);
        userId = insertUser();
    }

    @Test
    @DisplayName("소셜 계정이 없고 아무것도 정하지 않은 회원은 두 알림만 켜져 있고 나머지는 null이다")
    void getMe_nothingSet_returnsDefaults() {
        assertThat(userService.getMe(userId)).isEqualTo(response(null, null, true, true));
    }

    @ParameterizedTest
    @EnumSource(SocialProvider.class)
    @DisplayName("본인에게 연결된 소셜 계정의 제공자를 준다")
    void getMe_socialUser_returnsProvider(SocialProvider provider) {
        SocialProvider otherProvider =
                provider == SocialProvider.KAKAO ? SocialProvider.APPLE : SocialProvider.KAKAO;
        linkSocialAccount(insertUser(), otherProvider);
        linkSocialAccount(userId, provider);

        assertThat(userService.getMe(userId).provider()).isEqualTo(provider);
    }

    @Test
    @DisplayName("저장한 값은 응답과 다음 조회에 나오고, 다른 회원은 바뀌지 않는다")
    void change_savesOwnSettingsOnly() {
        Long otherUserId = insertUser();

        userService.changeBudget(userId, 300_000);
        UserResponse changed = userService.changeMusinsaGrade(userId, 3);

        assertThat(changed).isEqualTo(response(3, 300_000, true, true));
        assertThat(userService.getMe(userId)).isEqualTo(changed);
        assertThat(userService.getMe(otherUserId)).isEqualTo(response(null, null, true, true));
    }

    @Test
    @DisplayName("예산을 바꾼 시각은 값이 바뀔 때만 바뀌고, 같은 예산이나 다른 설정을 저장하면 그대로다")
    void changeBudget_updatedAt_changesOnlyWithValue() {
        userService.changeBudget(userId, 300_000);
        clock.advance(Duration.ofDays(1));

        assertThat(userService.changeBudget(userId, 300_000).budgetUpdatedAt()).isEqualTo(NOW);
        assertThat(userService.changeMusinsaGrade(userId, 3).budgetUpdatedAt()).isEqualTo(NOW);
        assertThat(userService.changeBudget(userId, 200_000).budgetUpdatedAt())
                .isEqualTo(NOW.plus(Duration.ofDays(1)));
        assertThat(userService.getMe(userId).budgetUpdatedAt())
                .isEqualTo(NOW.plus(Duration.ofDays(1)));
    }

    @Test
    @DisplayName("언제 바꿨는지 모르는 옛 예산은 시각이 null이고, 같은 값을 다시 저장해도 null이다")
    void changeBudget_unknownUpdatedAt_staysNull() {
        jdbc.update("update users set budget = 300000 where id = ?", userId);

        assertThat(userService.getMe(userId).budgetUpdatedAt()).isNull();
        assertThat(userService.changeBudget(userId, 300_000).budgetUpdatedAt()).isNull();
    }

    @Test
    @DisplayName("예산을 끝내면 예산과 바꾼 시각만 null이 되고, 다시 정하면 그때 시각이 된다")
    void endBudget_clearsBudgetOnly() {
        Long otherUserId = insertUser();
        userService.changeBudget(otherUserId, 100_000);
        userService.changeBudget(userId, 300_000);
        userService.changeMusinsaGrade(userId, 3);

        userService.endBudget(userId);

        assertThat(userService.getMe(userId)).isEqualTo(response(3, null, true, true));
        assertThat(userService.getMe(otherUserId)).isEqualTo(response(null, 100_000, true, true));
        assertThat(userService.changeBudget(userId, 300_000).budgetUpdatedAt()).isEqualTo(NOW);
    }

    @ParameterizedTest
    @CsvSource({"true, false", "false, true", "false, false", "true, true"})
    @DisplayName("두 알림을 따로 저장하고, 예산과 등급, 다른 회원의 설정은 그대로다")
    void changeNotificationSettings_eachCombination_savesOnlyOwnNotifications(
            boolean recombination, boolean couponDeadline) {
        Long otherUserId = insertUser();
        userService.changeBudget(userId, 300_000);
        userService.changeMusinsaGrade(userId, 3);

        UserResponse changed =
                userService.changeNotificationSettings(userId, recombination, couponDeadline, null);

        assertThat(changed).isEqualTo(response(3, 300_000, recombination, couponDeadline));
        assertThat(userService.getMe(userId)).isEqualTo(changed);
        assertThat(userService.getMe(otherUserId)).isEqualTo(response(null, null, true, true));
    }

    @Test
    @DisplayName("혜택 알림 동의와 바꾼 시각은 값이 바뀔 때만 바뀌고, 다른 회원은 그대로다")
    void changeNotificationSettings_benefit_changesTimeOnlyWithValue() {
        Long otherUserId = insertUser();
        Instant turnedOnAt = NOW.plus(Duration.ofDays(1));
        Instant turnedOffAt = NOW.plus(Duration.ofDays(3));

        assertThat(changeBenefit(false)).isEqualTo(settings(false, null));
        clock.set(turnedOnAt);
        assertThat(changeBenefit(true)).isEqualTo(settings(true, turnedOnAt));
        clock.advance(Duration.ofDays(1));
        assertThat(changeBenefit(true)).isEqualTo(settings(true, turnedOnAt));
        assertThat(changeBenefit(null)).isEqualTo(settings(true, turnedOnAt));
        clock.set(turnedOffAt);
        assertThat(changeBenefit(false)).isEqualTo(settings(false, turnedOffAt));
        clock.advance(Duration.ofDays(1));
        assertThat(changeBenefit(null)).isEqualTo(settings(false, turnedOffAt));

        assertThat(userService.getMe(userId).notificationSettings())
                .isEqualTo(settings(false, turnedOffAt));
        assertThat(userService.getMe(otherUserId).notificationSettings())
                .isEqualTo(settings(false, null));
    }

    @Test
    @DisplayName("혜택 알림을 꺼도 다른 두 알림은 보낸 값 그대로 남는다")
    void changeNotificationSettings_benefitOff_keepsOtherNotifications() {
        userService.changeNotificationSettings(userId, true, false, true);

        userService.changeNotificationSettings(userId, true, false, false);

        assertThat(userService.getMe(userId).notificationSettings())
                .isEqualTo(new NotificationSettingsResponse(true, false, false, NOW));
    }

    @Test
    @DisplayName("혜택 알림을 켜면 동의한 버전을 남기고, 껐다가 다시 켜도 처음 기록 그대로다")
    void changeNotificationSettings_benefitOnAgain_keepsFirstAgreement() {
        changeBenefit(true);
        clock.advance(Duration.ofDays(1));
        changeBenefit(false);
        changeBenefit(true);

        assertThat(userService.getTermsAgreements(userId).agreements())
                .containsExactly(
                        new TermsAgreementResponse(
                                TermsType.BENEFIT_NOTIFICATION, "혜택 알림(광고) 받기", "1", NOW));
    }

    @Test
    @DisplayName("동의 버전을 남기지 못하면 알림 설정도 저장되지 않는다")
    void changeNotificationSettings_agreementFails_rollsBackSettings() {
        doThrow(new IllegalStateException("저장 실패"))
                .when(termsService)
                .agreeToBenefitNotification(userId);

        assertThatThrownBy(() -> userService.changeNotificationSettings(userId, false, false, true))
                .isInstanceOf(IllegalStateException.class);

        assertThat(userService.getMe(userId)).isEqualTo(response(null, null, true, true));
    }

    @RepeatedTest(20)
    @DisplayName("혜택 알림을 동시에 켜도 모두 성공하고 동의 기록은 하나다")
    void changeNotificationSettings_benefitOnConcurrently_savesOneAgreement() throws Exception {
        List<Object> results =
                Concurrently.run(
                        () -> changeBenefit(true),
                        () -> changeBenefit(true),
                        () -> changeBenefit(true));

        assertThat(results).containsOnly(settings(true, NOW));
        assertThat(userService.getTermsAgreements(userId).agreements()).hasSize(1);
    }

    @Test
    @DisplayName("이 서버가 만든 새 회원은 두 알림이 켜져 있다")
    void getMe_userCreatedByServer_hasNotificationsEnabled() {
        Long newUserId = userRepository.save(new User()).getId();

        assertThat(userService.getMe(newUserId)).isEqualTo(response(null, null, true, true));
    }

    @Test
    @DisplayName("등급을 null로 되돌려도 예산은 그대로다")
    void changeMusinsaGrade_null_clearsGradeOnly() {
        userService.changeBudget(userId, 300_000);
        userService.changeMusinsaGrade(userId, 3);

        userService.changeMusinsaGrade(userId, null);

        assertThat(userService.getMe(userId)).isEqualTo(response(null, 300_000, true, true));
    }

    @Test
    @DisplayName("예산 저장이 커밋되기 전에 온 등급 저장은 기다렸다가 예산을 덮어쓰지 않고 저장한다")
    void changeMusinsaGrade_duringChangeBudget_keepsBudget() throws Exception {
        CompletableFuture<UserResponse> gradeChange =
                transactionTemplate.execute(
                        status -> {
                            userService.changeBudget(userId, 300_000);
                            CompletableFuture<UserResponse> started =
                                    CompletableFuture.supplyAsync(
                                            () -> userService.changeMusinsaGrade(userId, 3));
                            assertThat(started)
                                    .as("앞선 저장이 끝날 때까지 기다려야 한다")
                                    .failsWithin(500, TimeUnit.MILLISECONDS);
                            return started;
                        });

        assertThat(gradeChange.get(10, TimeUnit.SECONDS))
                .isEqualTo(response(3, 300_000, true, true));
        assertThat(userService.getMe(userId)).isEqualTo(response(3, 300_000, true, true));
    }

    @RepeatedTest(20)
    @DisplayName("등급과 예산을 동시에 저장해도 둘 다 남는다")
    void change_concurrently_keepsBoth() throws Exception {
        List<Object> results =
                Concurrently.run(
                        () -> userService.changeBudget(userId, 300_000),
                        () -> userService.changeMusinsaGrade(userId, 3));

        assertThat(results).allSatisfy(r -> assertThat(r).isInstanceOf(UserResponse.class));
        assertThat(userService.getMe(userId)).isEqualTo(response(3, 300_000, true, true));
    }

    static Stream<Named<UserRequest>> requests() {
        return Stream.of(
                Named.of("내 정보 조회", UserService::getMe),
                Named.of("동의 내역 조회", UserService::getTermsAgreements),
                Named.of("예산 저장", (service, id) -> service.changeBudget(id, 300_000)),
                Named.of(
                        "예산 끝내기",
                        (service, id) -> {
                            service.endBudget(id);
                            return "done";
                        }),
                Named.of("등급 저장", (service, id) -> service.changeMusinsaGrade(id, 3)),
                Named.of(
                        "알림 설정 저장",
                        (service, id) ->
                                service.changeNotificationSettings(id, false, false, true)));
    }

    @ParameterizedTest
    @MethodSource("requests")
    @DisplayName("탈퇴한 회원이면 A001이다")
    void anyRequest_withdrawnUser_isUnauthorized(UserRequest request) {
        userDeletionService.delete(userId, List.of());

        assertUnauthorized(request);
    }

    @Test
    @DisplayName("내 정보를 조회하는 사이에 탈퇴하면, 제공자가 빠진 정보를 주지 않고 A001로 끝난다")
    void getMe_withdrawnMeanwhile_isUnauthorized() {
        linkSocialAccount(userId, SocialProvider.KAKAO);
        doAnswer(this::withdrawThenCall).when(socialAccountService).findProvider(userId);

        assertUnauthorized(UserService::getMe);
    }

    @Test
    @DisplayName("동의 내역을 조회하는 사이에 탈퇴하면, 빈 내역을 주지 않고 A001로 끝난다")
    void getTermsAgreements_withdrawnMeanwhile_isUnauthorized() {
        doAnswer(this::withdrawThenCall).when(termsService).getAgreements(userId);

        assertUnauthorized(UserService::getTermsAgreements);
    }

    /** 다른 요청의 탈퇴가 먼저 커밋된 뒤에 원래 메서드를 부른다. */
    private Object withdrawThenCall(InvocationOnMock invocation) throws Throwable {
        CompletableFuture.runAsync(() -> userDeletionService.delete(userId, List.of()))
                .get(10, TimeUnit.SECONDS);
        return invocation.callRealMethod();
    }

    private void assertUnauthorized(UserRequest request) {
        assertThatThrownBy(() -> request.send(userService, userId))
                .isInstanceOfSatisfying(
                        BusinessException.class,
                        e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.UNAUTHORIZED));
    }

    private NotificationSettingsResponse changeBenefit(Boolean benefit) {
        return userService
                .changeNotificationSettings(userId, true, true, benefit)
                .notificationSettings();
    }

    private static NotificationSettingsResponse settings(
            boolean benefit, Instant benefitChangedAt) {
        return new NotificationSettingsResponse(true, true, benefit, benefitChangedAt);
    }

    private static UserResponse response(
            Integer musinsaGrade, Integer budget, boolean recombination, boolean couponDeadline) {
        return new UserResponse(
                null,
                null,
                musinsaGrade,
                budget,
                budget == null ? null : NOW,
                new NotificationSettingsResponse(recombination, couponDeadline, false, null));
    }

    private Long insertUser() {
        return jdbc.queryForObject(
                "insert into users (created_at, updated_at) values (now(), now()) returning id",
                Long.class);
    }

    private void linkSocialAccount(Long id, SocialProvider provider) {
        jdbc.update(
                "insert into social_accounts"
                        + " (user_id, provider, provider_user_id, created_at, updated_at)"
                        + " values (?, ?, ?, now(), now())",
                id,
                provider.name(),
                "social-" + id);
    }

    @FunctionalInterface
    interface UserRequest {
        Object send(UserService service, Long userId);
    }
}
