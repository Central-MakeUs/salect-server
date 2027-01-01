package com.salect.user.service;

import com.salect.auth.domain.SocialProvider;
import com.salect.auth.service.SocialAccountService;
import com.salect.global.error.BusinessException;
import com.salect.global.error.ErrorCode;
import com.salect.terms.dto.TermsAgreementsResponse;
import com.salect.terms.service.TermsService;
import com.salect.user.domain.User;
import com.salect.user.dto.UserResponse;
import com.salect.user.repository.UserRepository;
import java.time.Clock;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 회원 본인의 정보를 보여 주고 설정(예산, 무신사 등급, 알림)을 고친다. 고칠 때는 회원 행을 잠가 서로 덮어쓰지 않게 한다. */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class UserService {

    private final UserRepository userRepository;
    private final SocialAccountService socialAccountService;
    private final TermsService termsService;
    private final Clock clock;

    // 탈퇴는 한 번에 커밋되므로, 회원을 마지막에 확인하면 먼저 읽은 값이 탈퇴로 빠진 값이 아님을 잠그지 않고도 알 수 있다
    public UserResponse getMe(Long userId) {
        SocialProvider provider = findProvider(userId);
        return UserResponse.of(orUnauthorized(userRepository.findById(userId)), provider);
    }

    // getMe와 같은 이유로 회원을 마지막에 확인한다
    public TermsAgreementsResponse getTermsAgreements(Long userId) {
        TermsAgreementsResponse agreements = termsService.getAgreements(userId);
        orUnauthorized(userRepository.findById(userId));
        return agreements;
    }

    /** 정하지 않았으면 null이다. */
    public Integer getBudget(Long userId) {
        return orUnauthorized(userRepository.findById(userId)).getBudget();
    }

    /** 정하지 않았으면 null이다. */
    public Integer getMusinsaGrade(Long userId) {
        return orUnauthorized(userRepository.findById(userId)).getMusinsaGrade();
    }

    @Transactional
    public UserResponse changeBudget(Long userId, int budget) {
        User user = orUnauthorized(userRepository.findByIdForUpdate(userId));
        user.changeBudget(budget, clock.instant());
        return UserResponse.of(user, findProvider(userId));
    }

    /** 정한 예산을 비운다. 정하지 않았으면 그대로다. */
    @Transactional
    public void endBudget(Long userId) {
        orUnauthorized(userRepository.findByIdForUpdate(userId)).endBudget();
    }

    /** musinsaGrade가 null이면 선택하지 않은 상태로 되돌린다. */
    @Transactional
    public UserResponse changeMusinsaGrade(Long userId, Integer musinsaGrade) {
        User user = orUnauthorized(userRepository.findByIdForUpdate(userId));
        user.changeMusinsaGrade(musinsaGrade);
        return UserResponse.of(user, findProvider(userId));
    }

    /** 회원의 모든 기기에 적용된다. benefit이 null이면 혜택 알림 동의는 그대로 둔다. */
    @Transactional
    public UserResponse changeNotificationSettings(
            Long userId, boolean recombination, boolean couponDeadline, Boolean benefit) {
        User user = orUnauthorized(userRepository.findByIdForUpdate(userId));
        user.changeNotificationSettings(recombination, couponDeadline);
        if (benefit != null) {
            if (benefit && !user.isBenefitNotificationAgreed()) {
                termsService.agreeToBenefitNotification(userId);
            }
            user.changeBenefitNotification(benefit, clock.instant());
        }
        return UserResponse.of(user, findProvider(userId));
    }

    private SocialProvider findProvider(Long userId) {
        return socialAccountService.findProvider(userId).orElse(null);
    }

    // 탈퇴한 뒤에도 Access Token은 만료될 때까지 통과한다
    private static User orUnauthorized(Optional<User> user) {
        return user.orElseThrow(() -> new BusinessException(ErrorCode.UNAUTHORIZED));
    }
}
