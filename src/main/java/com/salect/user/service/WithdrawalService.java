package com.salect.user.service;

import com.salect.auth.service.CredentialService;
import com.salect.auth.service.SocialUnlinkResult;
import com.salect.user.dto.WithdrawalResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/**
 * 회원 탈퇴. 소셜 연결을 끊은 뒤 회원 데이터를 지운다.
 *
 * <p>연결 끊기가 외부를 부르므로 이 클래스에는 트랜잭션을 걸지 않는다. 연결 끊기에 실패해도 탈퇴는 끝까지 진행한다.
 */
@Service
@RequiredArgsConstructor
public class WithdrawalService {

    private final CredentialService credentialService;
    private final UserDeletionService userDeletionService;

    /** appleAuthorizationCode는 애플 회원의 연결을 끊는 데만 쓰고, 없을 수 있다(null). */
    public WithdrawalResponse withdraw(Long userId, String appleAuthorizationCode) {
        SocialUnlinkResult unlinkResult =
                credentialService.unlinkSocialAccounts(userId, appleAuthorizationCode);
        userDeletionService.delete(userId, unlinkResult.retryTargets());
        return new WithdrawalResponse(unlinkResult.isAppleUnlinkFailed());
    }
}
