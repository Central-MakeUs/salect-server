package com.salect.auth.service;

import com.salect.auth.domain.SocialProvider;
import com.salect.auth.repository.SignupTicketRepository;
import com.salect.auth.repository.SocialAccountRepository;
import com.salect.auth.repository.SocialUnlinkTaskRepository;
import com.salect.global.security.SocialUnlinker;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * 탈퇴할 때 끊지 못한 카카오 연결을 다시 끊고, 보관 기간이 지난 재시도 대상을 지운다.
 *
 * <p>카카오를 부르는 동안 DB 커넥션을 잡지 않도록, 트랜잭션은 행을 지울 때만 짧게 연다.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SocialUnlinkRetryService {

    private static final Duration TIME_LIMIT = Duration.ofSeconds(40);
    private static final Duration RETENTION = Duration.ofDays(30);

    private final SocialUnlinker kakaoUnlinker;
    private final SocialUnlinkTaskRepository socialUnlinkTaskRepository;
    private final SocialAccountRepository socialAccountRepository;
    private final SignupTicketRepository signupTicketRepository;
    private final BatchDeleter batchDeleter;
    private final TransactionTemplate transactionTemplate;
    private final Clock clock;

    public void retry() {
        unlinkKakaoAccounts();
        // 마지막으로 한 번 더 시도한 뒤에 지운다
        deleteOverdueTasks();
    }

    private void unlinkKakaoAccounts() {
        Instant deadline = clock.instant().plus(TIME_LIMIT);
        List<String> targets =
                new ArrayList<>(
                        socialUnlinkTaskRepository.findProviderUserIds(SocialProvider.KAKAO));
        // 시간이 모자랄 때 늘 같은 대상이 앞을 막지 않게 한다
        Collections.shuffle(targets);
        int succeeded = 0;
        int failed = 0;
        int skipped = 0;
        for (String kakaoUserId : targets) {
            if (!clock.instant().isBefore(deadline)) {
                break;
            }
            if (isConnectedAgain(kakaoUserId)) {
                skipped++;
            } else if (kakaoUnlinker.unlink(kakaoUserId)) {
                deleteTask(kakaoUserId);
                succeeded++;
            } else {
                failed++;
            }
        }
        log.info(
                "카카오 연결 끊기 재시도: 대상 {}건, 성공 {}건, 실패 {}건, 건너뜀 {}건",
                targets.size(),
                succeeded,
                failed,
                skipped);
    }

    // 가입은 대기표를 지우면서 소셜 계정을 만든다. 대기표를 먼저 봐야 그 사이에 끝난 가입을 놓치지 않는다
    private boolean isConnectedAgain(String kakaoUserId) {
        return signupTicketRepository.existsByProviderAndProviderUserIdAndExpiresAtAfter(
                        SocialProvider.KAKAO, kakaoUserId, clock.instant())
                || socialAccountRepository.existsByProviderAndProviderUserId(
                        SocialProvider.KAKAO, kakaoUserId);
    }

    private void deleteTask(String kakaoUserId) {
        transactionTemplate.executeWithoutResult(
                status ->
                        socialUnlinkTaskRepository.deleteAccount(
                                SocialProvider.KAKAO, kakaoUserId));
    }

    private void deleteOverdueTasks() {
        Instant cutoff = clock.instant().minus(RETENTION);
        int deleted =
                batchDeleter.deleteAll(
                        limit -> socialUnlinkTaskRepository.deleteCreatedUntil(cutoff, limit));
        if (deleted > 0) {
            log.warn("보관 기간 {}일이 지나 카카오 연결을 끊지 못한 채 지운 재시도 대상: {}건", RETENTION.toDays(), deleted);
        }
    }
}
