package com.salect.auth.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.BDDMockito.then;
import static org.mockito.BDDMockito.willThrow;
import static org.mockito.Mockito.mock;

import com.salect.global.error.BusinessException;
import com.salect.global.error.ErrorCode;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class CleanupServiceTest {

    private final SocialUnlinkRetryService unlinkRetry = mock();
    private final SignupTicketCleanupService ticketCleanup = mock();
    private final RefreshTokenCleanupService tokenCleanup = mock();
    private final CleanupService cleanupService =
            new CleanupService(unlinkRetry, ticketCleanup, tokenCleanup);

    @Test
    @DisplayName("세 작업을 모두 실행한다")
    void run_allSucceed_completes() {
        assertThatCode(cleanupService::run).doesNotThrowAnyException();

        assertAllExecuted();
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 1, 2})
    @DisplayName("한 작업이 실패해도 나머지를 실행하고, 마지막에 C999로 실패한다")
    void run_oneFails_runsOthersThenFails(int failing) {
        RuntimeException failure = new IllegalStateException("DB 오류");
        switch (failing) {
            case 0 -> willThrow(failure).given(unlinkRetry).retry();
            case 1 -> willThrow(failure).given(ticketCleanup).deleteExpired();
            default -> willThrow(failure).given(tokenCleanup).deleteExpired();
        }

        assertThatThrownBy(cleanupService::run)
                .isInstanceOfSatisfying(
                        BusinessException.class,
                        e ->
                                assertThat(e.getErrorCode())
                                        .isEqualTo(ErrorCode.INTERNAL_SERVER_ERROR));

        assertAllExecuted();
    }

    private void assertAllExecuted() {
        then(unlinkRetry).should().retry();
        then(ticketCleanup).should().deleteExpired();
        then(tokenCleanup).should().deleteExpired();
    }
}
