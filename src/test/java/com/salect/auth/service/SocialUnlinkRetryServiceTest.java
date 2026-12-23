package com.salect.auth.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.then;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;

import com.salect.auth.domain.SignupTicket;
import com.salect.auth.domain.SocialAccount;
import com.salect.auth.domain.SocialProvider;
import com.salect.auth.domain.SocialUnlinkTask;
import com.salect.auth.repository.SignupTicketRepository;
import com.salect.auth.repository.SocialAccountRepository;
import com.salect.auth.repository.SocialUnlinkTaskRepository;
import com.salect.global.security.SocialUnlinker;
import com.salect.support.Concurrently;
import com.salect.support.MutableClock;
import com.salect.support.ServiceDbTest;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

/** 어떤 계정의 연결 끊기를 다시 요청하고, 재시도 대상 중 무엇이 지워지고 남는지 확인한다. 카카오 호출만 대신한다. */
@ServiceDbTest
@Import({SocialUnlinkRetryService.class, BatchDeleter.class})
@ExtendWith(OutputCaptureExtension.class)
class SocialUnlinkRetryServiceTest {

    private static final String KAKAO_USER_ID = "5550001234";

    @Autowired private SocialUnlinkRetryService retryService;
    @Autowired private SocialUnlinkTaskRepository taskRepository;
    @Autowired private SocialAccountRepository socialAccountRepository;
    @Autowired private SignupTicketRepository signupTicketRepository;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private MutableClock clock;
    @Autowired private TransactionTemplate transactionTemplate;
    @MockitoBean private SocialUnlinker unlinker;

    @Test
    @DisplayName("연결을 끊은 대상은 지우고, 실패한 대상은 남긴다")
    void retry_mixedResults_removesOnlySucceeded() {
        saveTask("1001");
        saveTask("1002");
        given(unlinker.unlink("1001")).willReturn(true);
        given(unlinker.unlink("1002")).willReturn(false);

        retryService.retry();

        assertThat(remaining()).containsExactly("1002");
    }

    @Test
    @DisplayName("애플 대상은 카카오에 요청하지 않는다")
    void retry_appleTask_isNotRequested() {
        taskRepository.save(
                new SocialUnlinkTask(SocialProvider.APPLE, "001234.ab", clock.instant()));

        retryService.retry();

        then(unlinker).should(never()).unlink(any());
        assertThat(remaining()).containsExactly("001234.ab");
    }

    @Test
    @DisplayName("같은 계정으로 다시 가입했으면 카카오를 부르지 않고 건너뛴다")
    void retry_registeredAgain_isSkipped() {
        saveTask(KAKAO_USER_ID);
        saveAccount(KAKAO_USER_ID);

        retryService.retry();

        then(unlinker).should(never()).unlink(any());
        assertThat(remaining()).containsExactly(KAKAO_USER_ID);
    }

    @Test
    @DisplayName("가입 대기표가 만료되기 전에는 건너뛰고, 만료되면 다시 시도한다")
    void retry_signupInProgress_isSkippedUntilTicketExpires() {
        saveTask(KAKAO_USER_ID);
        signupTicketRepository.save(
                new SignupTicket("hash", SocialProvider.KAKAO, KAKAO_USER_ID, clock.instant()));
        given(unlinker.unlink(KAKAO_USER_ID)).willReturn(true);
        clock.advance(Duration.ofMinutes(30).minusSeconds(1));

        retryService.retry();

        then(unlinker).should(never()).unlink(any());

        clock.advance(Duration.ofSeconds(1));
        retryService.retry();

        then(unlinker).should().unlink(KAKAO_USER_ID);
        assertThat(remaining()).isEmpty();
    }

    @Test
    @DisplayName("작업을 시작한 뒤에 다시 가입한 계정도 건너뛴다")
    void retry_registeredWhileRunning_isSkipped() {
        saveTask("1001");
        saveTask("1002");
        given(unlinker.unlink(anyString()))
                .willAnswer(
                        invocation -> {
                            String other =
                                    invocation.getArgument(0).equals("1001") ? "1002" : "1001";
                            saveAccount(other);
                            return true;
                        });

        retryService.retry();

        then(unlinker).should(times(1)).unlink(anyString());
    }

    @Test
    @DisplayName("카카오를 부르는 동안 트랜잭션을 열어 두지 않는다")
    void retry_whileCallingKakao_hasNoTransaction() {
        saveTask(KAKAO_USER_ID);
        List<Boolean> inTransaction = new ArrayList<>();
        given(unlinker.unlink(KAKAO_USER_ID))
                .willAnswer(
                        invocation ->
                                inTransaction.add(
                                        TransactionSynchronizationManager
                                                .isActualTransactionActive()));

        retryService.retry();

        assertThat(inTransaction).containsExactly(false);
    }

    @Test
    @DisplayName("시작한 지 40초가 되면 새 요청을 시작하지 않고 나머지를 남긴다")
    void retry_timeLimitReached_leavesRest() {
        for (int i = 0; i < 10; i++) {
            saveTask("100" + i);
        }
        unlinkTaking(Duration.ofSeconds(5));

        retryService.retry();

        then(unlinker).should(times(8)).unlink(anyString());
        assertThat(remaining()).hasSize(2);
    }

    @Test
    @DisplayName("한 건만 시도할 수 있어도 늘 같은 대상이 앞을 막지 않는다")
    void retry_repeatedRuns_startFromDifferentTargets() {
        for (int i = 0; i < 10; i++) {
            saveTask("100" + i);
        }
        Set<String> attempted = new HashSet<>();
        given(unlinker.unlink(anyString()))
                .willAnswer(
                        invocation -> {
                            attempted.add(invocation.getArgument(0));
                            clock.advance(Duration.ofSeconds(40));
                            return false;
                        });

        for (int i = 0; i < 20; i++) {
            retryService.retry();
        }

        assertThat(attempted).hasSizeGreaterThan(1);
    }

    @Test
    @DisplayName("30일이 된 대상은 실패해도 지우고 건수를 경고로 남기며, 그 전 대상은 남긴다")
    void retry_retentionPassed_removesEvenIfFailed(CapturedOutput output) {
        saveTask(KAKAO_USER_ID);
        clock.advance(Duration.ofSeconds(1));
        saveTask("5550005678");
        clock.advance(Duration.ofDays(30).minusSeconds(1));

        retryService.retry();

        assertThat(remaining()).containsExactly("5550005678");
        assertThat(output.getAll())
                .containsPattern("WARN.*30일.*1건")
                .doesNotContain(KAKAO_USER_ID)
                .doesNotContain("5550005678");
    }

    @Test
    @DisplayName("30일이 지난 대상도 지우기 전에 마지막으로 한 번 더 시도한다")
    void retry_retentionPassed_isAttemptedBeforeRemoval(CapturedOutput output) {
        saveTask(KAKAO_USER_ID);
        clock.advance(Duration.ofDays(31));
        given(unlinker.unlink(KAKAO_USER_ID)).willReturn(true);

        retryService.retry();

        then(unlinker).should().unlink(KAKAO_USER_ID);
        assertThat(remaining()).isEmpty();
        assertThat(output.getAll()).doesNotContain("30일");
    }

    @Test
    @DisplayName("30일이 지난 대상을 다른 요청이 잠그고 있으면 기다리지 않고 남긴다")
    void retry_expiredTaskLocked_doesNotWait() {
        saveTask(KAKAO_USER_ID);
        clock.advance(Duration.ofDays(31));

        transactionTemplate.executeWithoutResult(
                status -> {
                    jdbc.queryForList("select id from social_unlink_tasks for update");
                    assertThat(CompletableFuture.runAsync(retryService::retry))
                            .succeedsWithin(5, TimeUnit.SECONDS);
                });

        assertThat(remaining()).containsExactly(KAKAO_USER_ID);
    }

    @Test
    @DisplayName("재시도하는 사이에 대상이 이미 지워졌어도 오류가 아니다")
    void retry_taskAlreadyDeleted_succeeds() {
        saveTask(KAKAO_USER_ID);
        given(unlinker.unlink(KAKAO_USER_ID))
                .willAnswer(
                        invocation -> {
                            jdbc.update("delete from social_unlink_tasks");
                            return true;
                        });

        retryService.retry();

        assertThat(remaining()).isEmpty();
    }

    @Test
    @DisplayName("두 번 겹쳐 실행해도 오류 없이 모두 지운다")
    void retry_twiceAtOnce_succeeds() throws Exception {
        for (int i = 0; i < 30; i++) {
            saveTask("10" + i);
        }
        given(unlinker.unlink(anyString())).willReturn(true);

        List<Object> results = Concurrently.run(this::retry, this::retry);

        assertThat(results).containsOnly("done");
        assertThat(remaining()).isEmpty();
    }

    private Object retry() {
        retryService.retry();
        return "done";
    }

    private void unlinkTaking(Duration duration) {
        given(unlinker.unlink(anyString()))
                .willAnswer(
                        invocation -> {
                            clock.advance(duration);
                            return true;
                        });
    }

    private void saveTask(String kakaoUserId) {
        taskRepository.save(
                new SocialUnlinkTask(SocialProvider.KAKAO, kakaoUserId, clock.instant()));
    }

    private void saveAccount(String kakaoUserId) {
        Long userId =
                jdbc.queryForObject(
                        "insert into users (created_at, updated_at) values (now(), now())"
                                + " returning id",
                        Long.class);
        socialAccountRepository.save(new SocialAccount(userId, SocialProvider.KAKAO, kakaoUserId));
    }

    private List<String> remaining() {
        return jdbc.queryForList(
                "select provider_user_id from social_unlink_tasks order by id", String.class);
    }
}
