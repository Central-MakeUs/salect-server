package com.salect.auth.service;

import com.salect.auth.repository.SignupTicketRepository;
import java.time.Clock;
import java.time.Instant;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

/** 만료된 가입 대기표를 지운다. */
@Slf4j
@Service
@RequiredArgsConstructor
public class SignupTicketCleanupService {

    private final SignupTicketRepository signupTicketRepository;
    private final BatchDeleter batchDeleter;
    private final Clock clock;

    public void deleteExpired() {
        Instant now = clock.instant();
        int deleted =
                batchDeleter.deleteAll(limit -> signupTicketRepository.deleteExpired(now, limit));
        log.info("만료된 가입 대기표 정리: {}건", deleted);
    }
}
