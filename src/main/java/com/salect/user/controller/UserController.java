package com.salect.user.controller;

import com.salect.user.service.WithdrawalService;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.web.firewall.RequestRejectedException;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
public class UserController implements UserApiDocs {

    private final WithdrawalService withdrawalService;

    @Override
    @DeleteMapping("/api/v1/users/me")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void withdraw(@AuthenticationPrincipal Long userId, HttpServletRequest request) {
        withdrawalService.withdraw(userId, appleAuthorizationCode(request));
    }

    // @RequestHeader로 받으면 허용되지 않는 문자가 있을 때 컨트롤러에 오기 전에 실패해 탈퇴가 막힌다
    private static String appleAuthorizationCode(HttpServletRequest request) {
        try {
            return request.getHeader(APPLE_AUTHORIZATION_CODE);
        } catch (RequestRejectedException e) {
            return null;
        }
    }
}
