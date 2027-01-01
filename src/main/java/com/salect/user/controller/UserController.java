package com.salect.user.controller;

import com.salect.terms.dto.TermsAgreementsResponse;
import com.salect.user.dto.BudgetUpdateRequest;
import com.salect.user.dto.MusinsaGradeUpdateRequest;
import com.salect.user.dto.NotificationSettingsUpdateRequest;
import com.salect.user.dto.UserResponse;
import com.salect.user.dto.WithdrawalResponse;
import com.salect.user.service.UserService;
import com.salect.user.service.WithdrawalService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.web.firewall.RequestRejectedException;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
public class UserController implements UserApiDocs {

    private final UserService userService;
    private final WithdrawalService withdrawalService;

    @Override
    @GetMapping("/api/v1/users/me")
    public UserResponse getMe(@AuthenticationPrincipal Long userId) {
        return userService.getMe(userId);
    }

    @Override
    @PutMapping("/api/v1/users/me/budget")
    public UserResponse changeBudget(
            @AuthenticationPrincipal Long userId, @RequestBody @Valid BudgetUpdateRequest request) {
        return userService.changeBudget(userId, request.budget());
    }

    @Override
    @PutMapping("/api/v1/users/me/musinsa-grade")
    public UserResponse changeMusinsaGrade(
            @AuthenticationPrincipal Long userId,
            @RequestBody @Valid MusinsaGradeUpdateRequest request) {
        return userService.changeMusinsaGrade(userId, request.musinsaGrade());
    }

    @Override
    @PutMapping("/api/v1/users/me/notification-settings")
    public UserResponse changeNotificationSettings(
            @AuthenticationPrincipal Long userId,
            @RequestBody @Valid NotificationSettingsUpdateRequest request) {
        return userService.changeNotificationSettings(
                userId, request.recombination(), request.couponDeadline(), request.benefit());
    }

    @Override
    @GetMapping("/api/v1/users/me/terms-agreements")
    public TermsAgreementsResponse getTermsAgreements(@AuthenticationPrincipal Long userId) {
        return userService.getTermsAgreements(userId);
    }

    @Override
    @DeleteMapping("/api/v1/users/me")
    public WithdrawalResponse withdraw(
            @AuthenticationPrincipal Long userId, HttpServletRequest request) {
        return withdrawalService.withdraw(userId, appleAuthorizationCode(request));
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
