package com.salect.auth.controller;

import com.salect.auth.dto.DemoLoginRequest;
import com.salect.auth.dto.LogoutRequest;
import com.salect.auth.dto.RefreshTokenRequest;
import com.salect.auth.dto.SignupRequest;
import com.salect.auth.dto.SocialLoginRequest;
import com.salect.auth.dto.SocialLoginResponse;
import com.salect.auth.dto.TokenResponse;
import com.salect.auth.service.DemoLoginService;
import com.salect.auth.service.LogoutService;
import com.salect.auth.service.SignupService;
import com.salect.auth.service.SocialLoginService;
import com.salect.auth.service.TokenService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
public class AuthController implements AuthApiDocs {

    private final SocialLoginService socialLoginService;
    private final SignupService signupService;
    private final TokenService tokenService;
    private final LogoutService logoutService;
    private final DemoLoginService demoLoginService;

    @Override
    @PostMapping("/api/v1/auth/social/login")
    public SocialLoginResponse login(@RequestBody @Valid SocialLoginRequest request) {
        return socialLoginService.login(request);
    }

    @Override
    @PostMapping("/api/v1/auth/demo/login")
    public TokenResponse demoLogin(@RequestBody @Valid DemoLoginRequest request) {
        return demoLoginService.login(request);
    }

    @Override
    @PostMapping("/api/v1/auth/signup")
    @ResponseStatus(HttpStatus.CREATED)
    public TokenResponse signup(@RequestBody @Valid SignupRequest request) {
        return signupService.signup(request);
    }

    @Override
    @PostMapping("/api/v1/auth/refresh")
    public TokenResponse refresh(@RequestBody @Valid RefreshTokenRequest request) {
        return tokenService.refresh(request.refreshToken());
    }

    @Override
    @PostMapping("/api/v1/auth/logout")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void logout(
            @AuthenticationPrincipal Long userId, @RequestBody @Valid LogoutRequest request) {
        logoutService.logout(userId, request.refreshToken(), request.fid());
    }
}
