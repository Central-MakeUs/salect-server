package com.salect.auth.service;

import com.salect.auth.domain.DemoLoginLock;
import com.salect.auth.dto.TokenResponse;
import com.salect.auth.repository.DemoLoginLockRepository;
import com.salect.global.error.BusinessException;
import com.salect.global.error.ErrorCode;
import com.salect.terms.service.TermsConsent;
import com.salect.user.domain.User;
import com.salect.user.repository.UserRepository;
import java.time.Clock;
import java.time.Instant;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 하나뿐인 데모 회원에게 토큰을 준다. 없으면 만들고, 비밀번호를 여러 번 틀리면 잠근다.
 *
 * <p>로그인 잠금 행, 회원 행 순서로 잠근다. 담기와 탈퇴는 회원 행부터 잠그고 로그인 잠금 행은 건드리지 않아 서로 기다리지 않는다.
 */
@Service
@RequiredArgsConstructor
public class DemoAccountService {

    private final DemoLoginLockRepository demoLoginLockRepository;
    private final UserRepository userRepository;
    private final TermsConsent termsConsent;
    private final DemoWishlist demoWishlist;
    private final TokenService tokenService;
    private final Clock clock;

    // 401을 던져도 틀린 횟수는 커밋돼야 하므로 BusinessException에는 롤백하지 않는다
    @Transactional(noRollbackFor = BusinessException.class)
    public TokenResponse login(boolean isPasswordCorrect) {
        DemoLoginLock loginLock = demoLoginLockRepository.lock();
        Instant now = clock.instant();
        if (loginLock.isLocked(now)) {
            throw new BusinessException(ErrorCode.DEMO_LOGIN_LOCKED);
        }
        if (!isPasswordCorrect) {
            loginLock.recordFailure(now);
            throw new BusinessException(ErrorCode.INVALID_DEMO_CREDENTIALS);
        }
        loginLock.reset();
        Long userId = userRepository.findDemoForUpdate().map(User::getId).orElseGet(this::create);
        demoWishlist.fillIfEmpty(userId);
        return tokenService.issue(userId);
    }

    private Long create() {
        Long userId = userRepository.save(User.demo()).getId();
        termsConsent.agreeToRequired(userId);
        return userId;
    }
}
