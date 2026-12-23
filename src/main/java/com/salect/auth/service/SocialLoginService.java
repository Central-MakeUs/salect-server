package com.salect.auth.service;

import com.salect.auth.domain.SignupTicket;
import com.salect.auth.domain.SocialProvider;
import com.salect.auth.dto.SocialLoginRequest;
import com.salect.auth.dto.SocialLoginResponse;
import com.salect.auth.repository.SignupTicketRepository;
import com.salect.auth.repository.SocialAccountRepository;
import com.salect.global.security.SocialIdTokenVerifier;
import java.time.Clock;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/**
 * 소셜 ID 토큰으로 기존 회원은 로그인시키고, 신규는 가입용 토큰을 준다.
 *
 * <p>ID 토큰 검증이 외부를 부를 수 있어 이 클래스에는 트랜잭션을 걸지 않는다. DB 작업은 각각 짧은 트랜잭션으로 끝난다.
 */
@Service
@RequiredArgsConstructor
public class SocialLoginService {

    private final SocialIdTokenVerifier kakaoIdTokenVerifier;
    private final SocialIdTokenVerifier appleIdTokenVerifier;
    private final SocialAccountRepository socialAccountRepository;
    private final SignupTicketRepository signupTicketRepository;
    private final TokenService tokenService;
    private final Clock clock;

    public SocialLoginResponse login(SocialLoginRequest request) {
        SocialProvider provider = request.provider();
        String providerUserId = verifierOf(provider).verify(request.idToken(), request.nonce());
        return socialAccountRepository
                .findByProviderAndProviderUserId(provider, providerUserId)
                .flatMap(account -> tokenService.issueIfExists(account.getUserId()))
                .map(SocialLoginResponse::loggedIn)
                .orElseGet(
                        () ->
                                SocialLoginResponse.signupRequired(
                                        issueSignupToken(provider, providerUserId)));
    }

    // default를 두지 않아, 제공자를 추가하면 검증기를 정하기 전까지 컴파일되지 않는다
    private SocialIdTokenVerifier verifierOf(SocialProvider provider) {
        return switch (provider) {
            case KAKAO -> kakaoIdTokenVerifier;
            case APPLE -> appleIdTokenVerifier;
        };
    }

    private String issueSignupToken(SocialProvider provider, String providerUserId) {
        String signupToken = OpaqueToken.generate();
        signupTicketRepository.save(
                new SignupTicket(
                        OpaqueToken.hash(signupToken), provider, providerUserId, clock.instant()));
        return signupToken;
    }
}
