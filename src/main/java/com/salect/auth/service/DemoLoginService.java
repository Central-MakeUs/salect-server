package com.salect.auth.service;

import com.salect.auth.dto.DemoLoginRequest;
import com.salect.auth.dto.TokenResponse;
import com.salect.global.error.BusinessException;
import com.salect.global.error.ErrorCode;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/**
 * 앱 심사용 데모 로그인. 켜져 있고 아이디가 맞는 요청만 데모 회원 처리로 넘긴다.
 *
 * <p>아이디를 모르는 요청이 DB 커넥션을 쓰거나 심사자를 잠그지 못하도록 이 클래스에는 트랜잭션을 걸지 않는다.
 */
@Service
@RequiredArgsConstructor
public class DemoLoginService {

    private final DemoLoginProperties properties;
    private final DemoAccountService demoAccountService;

    public TokenResponse login(DemoLoginRequest request) {
        if (!properties.enabled()) {
            throw new BusinessException(ErrorCode.ENTITY_NOT_FOUND);
        }
        if (!properties.matchesId(request.loginId())) {
            throw new BusinessException(ErrorCode.INVALID_DEMO_CREDENTIALS);
        }
        return demoAccountService.login(properties.matchesPassword(request.password()));
    }
}
