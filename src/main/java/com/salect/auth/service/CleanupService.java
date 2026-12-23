package com.salect.auth.service;

import com.salect.global.error.BusinessException;
import com.salect.global.error.ErrorCode;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

/** 하루 한 번 도는 정리 작업들을 차례로 실행한다. 하나가 실패해도 나머지는 실행하고 마지막에 실패를 알린다. */
@Slf4j
@Service
@RequiredArgsConstructor
public class CleanupService {

    private final SocialUnlinkRetryService socialUnlinkRetryService;
    private final SignupTicketCleanupService signupTicketCleanupService;
    private final RefreshTokenCleanupService refreshTokenCleanupService;

    public void run() {
        boolean unlinked = succeeds("카카오 연결 끊기 재시도", socialUnlinkRetryService::retry);
        boolean ticketsDeleted = succeeds("가입 대기표 정리", signupTicketCleanupService::deleteExpired);
        boolean tokensDeleted =
                succeeds("Refresh Token 정리", refreshTokenCleanupService::deleteExpired);
        if (!unlinked || !ticketsDeleted || !tokensDeleted) {
            throw new BusinessException(ErrorCode.INTERNAL_SERVER_ERROR);
        }
    }

    private static boolean succeeds(String name, Runnable job) {
        try {
            job.run();
            return true;
        } catch (RuntimeException e) {
            log.error("정리 작업 실패: {}", name, e);
            return false;
        }
    }
}
