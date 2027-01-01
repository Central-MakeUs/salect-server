package com.salect.auth.service;

import com.salect.auth.domain.SignupTicket;
import com.salect.auth.domain.SocialAccount;
import com.salect.auth.dto.SignupRequest;
import com.salect.auth.dto.TokenResponse;
import com.salect.auth.repository.SignupTicketRepository;
import com.salect.auth.repository.SocialAccountRepository;
import com.salect.auth.repository.SocialUnlinkTaskRepository;
import com.salect.global.error.BusinessException;
import com.salect.global.error.ErrorCode;
import com.salect.terms.domain.TermsType;
import com.salect.terms.service.TermsConsent;
import com.salect.user.domain.User;
import com.salect.user.repository.UserRepository;
import java.time.Clock;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 약관 동의를 받아 회원을 만들고 소셜 계정을 연결한다. 하나라도 실패하면 전부 되돌려 signupToken을 다시 쓸 수 있다. */
@Service
@RequiredArgsConstructor
public class SignupService {

    private final SignupTicketRepository signupTicketRepository;
    private final SocialAccountRepository socialAccountRepository;
    private final SocialUnlinkTaskRepository socialUnlinkTaskRepository;
    private final UserRepository userRepository;
    private final TermsConsent termsConsent;
    private final TokenService tokenService;
    private final Clock clock;

    @Transactional
    public TokenResponse signup(SignupRequest request) {
        SignupTicket ticket = findValidTicket(request.signupToken());
        Long userId = userRepository.save(newUser(request)).getId();
        linkSocialAccount(userId, ticket);
        // 남겨 두면 나중에 재시도가 새로 가입한 계정의 연결을 끊는다
        socialUnlinkTaskRepository.deleteAccount(ticket.getProvider(), ticket.getProviderUserId());
        termsConsent.agree(userId, request.agreements());
        signupTicketRepository.delete(ticket);
        return tokenService.issue(userId);
    }

    private User newUser(SignupRequest request) {
        User user = User.named(request.name());
        boolean isBenefitNotificationAgreed =
                request.agreements().stream()
                        .anyMatch(terms -> terms.type() == TermsType.BENEFIT_NOTIFICATION);
        user.changeBenefitNotification(isBenefitNotificationAgreed, clock.instant());
        return user;
    }

    private SignupTicket findValidTicket(String signupToken) {
        return signupTicketRepository
                .findByTokenHash(OpaqueToken.hash(signupToken))
                .filter(ticket -> !ticket.isExpired(clock.instant()))
                .orElseThrow(() -> new BusinessException(ErrorCode.INVALID_SIGNUP_TOKEN));
    }

    // 먼저 조회해 봐야 동시 가입은 막지 못하므로 유니크 제약에 맡긴다
    private void linkSocialAccount(Long userId, SignupTicket ticket) {
        try {
            socialAccountRepository.saveAndFlush(
                    new SocialAccount(userId, ticket.getProvider(), ticket.getProviderUserId()));
        } catch (DataIntegrityViolationException e) {
            throw new BusinessException(ErrorCode.ALREADY_REGISTERED);
        }
    }
}
