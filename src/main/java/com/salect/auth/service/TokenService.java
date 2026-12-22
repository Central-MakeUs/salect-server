package com.salect.auth.service;

import com.salect.auth.domain.RefreshToken;
import com.salect.auth.dto.TokenResponse;
import com.salect.auth.repository.RefreshTokenRepository;
import com.salect.global.error.BusinessException;
import com.salect.global.error.ErrorCode;
import com.salect.user.repository.UserRepository;
import java.time.Clock;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 토큰 한 쌍을 발급하고, Refresh Token을 회전·폐기한다. */
@Slf4j
@Service
@RequiredArgsConstructor
public class TokenService {

    private final RefreshTokenRepository refreshTokenRepository;
    private final UserRepository userRepository;
    private final AccessTokenIssuer accessTokenIssuer;
    private final Clock clock;

    /** 새 기기 로그인. 새 family를 시작한다. */
    @Transactional
    public TokenResponse issue(Long userId) {
        return issue(userId, UUID.randomUUID());
    }

    /** 기존 회원의 로그인. 그사이 탈퇴했으면 발급하지 않고 빈 값을 준다. */
    @Transactional
    public Optional<TokenResponse> issueIfExists(Long userId) {
        return userRepository.findByIdForShare(userId).map(user -> issue(userId));
    }

    /** 쓴 토큰은 버리고 같은 family의 새 토큰을 준다. 쓴 토큰이 뒤늦게 다시 오면 탈취로 보고 family를 폐기한다. */
    // 401을 던져도 폐기는 커밋돼야 하므로 BusinessException에는 롤백하지 않는다
    @Transactional(noRollbackFor = BusinessException.class)
    public TokenResponse refresh(String refreshToken) {
        String tokenHash = OpaqueToken.hash(refreshToken);
        RefreshToken current =
                lockFamily(tokenHash)
                        .flatMap(familyId -> refreshTokenRepository.findByTokenHash(tokenHash))
                        .orElseThrow(TokenService::invalidToken);
        Instant now = clock.instant();
        if (current.isStolen(now)) {
            log.warn("Refresh Token 재사용 감지, 기기 로그인 폐기: userId={}", current.getUserId());
            refreshTokenRepository.deleteFamily(current.getFamilyId(), current.getUserId());
            throw invalidToken();
        }
        if (current.isExpired(now)) {
            throw invalidToken();
        }
        current.markUsed(now);
        return issue(current.getUserId(), current.getFamilyId());
    }

    /** 이 토큰이 속한 기기 로그인을 끝낸다. 남의 토큰이거나 이미 없으면 아무 일도 하지 않는다. */
    @Transactional
    public void logout(Long userId, String refreshToken) {
        lockFamily(OpaqueToken.hash(refreshToken))
                .ifPresent(familyId -> refreshTokenRepository.deleteFamily(familyId, userId));
    }

    // family를 잠그지 않으면 폐기와 동시에 커밋된 새 토큰이 삭제 대상에서 빠져 살아남는다.
    // 탈퇴는 회원을 잠근 뒤 토큰을 지우므로, 여기서도 회원부터 잠가야 서로 기다리지 않는다
    private Optional<UUID> lockFamily(String tokenHash) {
        return refreshTokenRepository
                .findUserId(tokenHash)
                .flatMap(userRepository::findByIdForShare)
                .flatMap(user -> refreshTokenRepository.findFamilyId(tokenHash))
                .flatMap(refreshTokenRepository::findFirstByFamilyIdOrderByIdAsc)
                .map(RefreshToken::getFamilyId);
    }

    private TokenResponse issue(Long userId, UUID familyId) {
        String value = OpaqueToken.generate();
        RefreshToken refreshToken =
                refreshTokenRepository.save(
                        new RefreshToken(
                                userId, familyId, OpaqueToken.hash(value), clock.instant()));
        AccessToken accessToken = accessTokenIssuer.issue(userId);
        return new TokenResponse(
                accessToken.value(), accessToken.expiresAt(), value, refreshToken.getExpiresAt());
    }

    private static BusinessException invalidToken() {
        return new BusinessException(ErrorCode.INVALID_REFRESH_TOKEN);
    }
}
