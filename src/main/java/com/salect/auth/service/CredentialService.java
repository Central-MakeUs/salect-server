package com.salect.auth.service;

import com.salect.auth.domain.SocialAccount;
import com.salect.auth.domain.SocialProvider;
import com.salect.auth.domain.SocialUnlinkTask;
import com.salect.auth.repository.RefreshTokenRepository;
import com.salect.auth.repository.SignupTicketRepository;
import com.salect.auth.repository.SocialAccountRepository;
import com.salect.auth.repository.SocialUnlinkTaskRepository;
import com.salect.global.security.SocialAuthorizationRevoker;
import com.salect.global.security.SocialUnlinker;
import java.time.Clock;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 탈퇴하는 회원의 로그인 수단(소셜 계정, 토큰)을 정리한다. */
@Service
@RequiredArgsConstructor
public class CredentialService {

    private final SocialUnlinker kakaoUnlinker;
    private final SocialAuthorizationRevoker appleRevoker;
    private final SocialAccountRepository socialAccountRepository;
    private final SignupTicketRepository signupTicketRepository;
    private final RefreshTokenRepository refreshTokenRepository;
    private final SocialUnlinkTaskRepository socialUnlinkTaskRepository;
    private final Clock clock;

    /** 제공자에게 연결 끊기를 요청한다. 인가 코드는 애플 계정에만 쓰고 없을 수 있다(null). 외부를 부르므로 트랜잭션 밖에서 부른다. */
    public SocialUnlinkResult unlinkSocialAccounts(Long userId, String appleAuthorizationCode) {
        Map<Boolean, List<SocialIdentity>> failuresByApple =
                findIdentities(userId).stream()
                        .filter(identity -> !unlink(identity, appleAuthorizationCode))
                        .collect(
                                Collectors.partitioningBy(
                                        identity -> identity.provider() == SocialProvider.APPLE));
        // 애플은 1회용 인가 코드가 있어야 해서 실패해도 나중에 다시 시도할 수 없다
        return new SocialUnlinkResult(
                failuresByApple.get(false), !failuresByApple.get(true).isEmpty());
    }

    /** 로그인 수단을 모두 지우고, 연결을 끊지 못한 계정은 재시도 대상으로 남긴다. */
    @Transactional
    public void deleteAll(Long userId, List<SocialIdentity> unlinkFailures) {
        // 가입은 대기표를 잠근 뒤 소셜 계정을 넣는다. 같은 순서로 지워야 서로 기다리지 않는다
        findIdentities(userId)
                .forEach(
                        identity ->
                                signupTicketRepository.deleteAccount(
                                        identity.provider(), identity.providerUserId()));
        refreshTokenRepository.deleteByUser(userId);
        socialAccountRepository.deleteByUser(userId);
        unlinkFailures.forEach(
                identity ->
                        socialUnlinkTaskRepository.save(
                                new SocialUnlinkTask(
                                        identity.provider(),
                                        identity.providerUserId(),
                                        clock.instant())));
    }

    private List<SocialIdentity> findIdentities(Long userId) {
        return socialAccountRepository.findByUserId(userId).stream()
                .map(CredentialService::toIdentity)
                .toList();
    }

    private static SocialIdentity toIdentity(SocialAccount account) {
        return new SocialIdentity(account.getProvider(), account.getProviderUserId());
    }

    // default를 두지 않아, 제공자를 추가하면 연결 끊는 방법을 정하기 전까지 컴파일되지 않는다
    private boolean unlink(SocialIdentity identity, String appleAuthorizationCode) {
        return switch (identity.provider()) {
            case KAKAO -> kakaoUnlinker.unlink(identity.providerUserId());
            case APPLE -> appleRevoker.revoke(identity.providerUserId(), appleAuthorizationCode);
        };
    }
}
