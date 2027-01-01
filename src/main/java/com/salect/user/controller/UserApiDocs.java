package com.salect.user.controller;

import com.salect.global.error.ErrorCode;
import com.salect.global.swagger.ApiErrorCodes;
import com.salect.terms.dto.TermsAgreementsResponse;
import com.salect.user.dto.BudgetUpdateRequest;
import com.salect.user.dto.MusinsaGradeUpdateRequest;
import com.salect.user.dto.NotificationSettingsUpdateRequest;
import com.salect.user.dto.UserResponse;
import com.salect.user.dto.WithdrawalResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.enums.ParameterIn;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;

/** 회원 API 문서. */
@Tag(name = "User", description = "회원")
public interface UserApiDocs {

    String APPLE_AUTHORIZATION_CODE = "Apple-Authorization-Code";

    @Operation(
            summary = "내 정보 조회",
            description =
                    """
                    가입한 소셜 계정의 제공자와 이름, 내 설정을 준다. 필드는 항상 있고, 값이 없으면 null이다.
                    name은 가입할 때 받은 이름이고, 받지 못했거나 데모 회원이면 null이다.
                    provider는 데모 회원만 null이고, musinsaGrade와 budget은 정하지 않았으면 null이다.
                    구매 기록에 답해 예산이 끝나도 budget이 null로 돌아간다.
                    budgetUpdatedAt은 예산을 마지막으로 바꾼 시각이다. budget이 null이면 null이고, 이 값이 생기기 전에 정한
                    예산은 언제 바꿨는지 몰라 budget이 있어도 null이다.
                    notificationSettings는 null이 아니다. recombination과 couponDeadline은 바꾸지 않았으면 true다.
                    benefit은 지금 혜택 알림(광고) 수신에 동의한 상태인지이고, 가입할 때 동의하지 않았으면 false다.
                    benefitChangedAt은 마지막으로 동의하거나 철회한 시각이다. 가입할 때 동의했으면 가입한 시각이고,
                    한 번도 동의하지 않았으면 null이다.
                    알림은 benefit과 그 알림의 값이 모두 true일 때만 보낸다.""")
    UserResponse getMe(Long userId);

    @Operation(
            summary = "예산 저장",
            description =
                    """
                    budget은 필수이고 1~100000000 정수(원)다. 비울 수 없다. 바뀐 내 정보를 준다.
                    지금 예산과 같은 값을 보내면 budgetUpdatedAt은 바뀌지 않는다.""")
    @ApiErrorCodes({ErrorCode.INVALID_INPUT_VALUE})
    UserResponse changeBudget(Long userId, BudgetUpdateRequest request);

    @Operation(
            summary = "무신사 등급 저장",
            description =
                    """
                    musinsaGrade는 1~9 정수다. null이면 선택하지 않은 상태로 되돌린다.
                    musinsaGrade를 빼고 {}만 보내도 null과 같다. 바뀐 내 정보를 준다.""")
    @ApiErrorCodes({ErrorCode.INVALID_INPUT_VALUE})
    UserResponse changeMusinsaGrade(Long userId, MusinsaGradeUpdateRequest request);

    @Operation(
            summary = "알림 설정 저장",
            description =
                    """
                    recombination(재조합 알림)과 couponDeadline(쿠폰 마감 알림)을 모두 true나 false로 보낸다.
                    benefit(혜택 알림(광고) 수신 동의)은 선택 값이다. 없거나 null이면 지금 상태를 그대로 둔다.
                    benefitChangedAt은 benefit이 바뀔 때만 바뀐다. 같은 값을 보내면 그대로다.
                    benefit을 꺼도 recombination과 couponDeadline은 보낸 값 그대로 저장한다. 두 값을 바꾸지 않고
                    보내면 benefit을 다시 켰을 때 전에 고른 대로 돌아온다.
                    회원의 모든 기기에 적용된다. 바뀐 내 정보를 준다.""")
    @ApiErrorCodes({ErrorCode.INVALID_INPUT_VALUE})
    UserResponse changeNotificationSettings(Long userId, NotificationSettingsUpdateRequest request);

    @Operation(
            summary = "내 약관 동의 내역 조회",
            description =
                    """
                    내가 동의한 내역을 모두 준다. 현재 약관 목록과 같은 순서이고, 같은 종류는 최근에 동의한 것부터 준다.
                    title은 그 종류의 현재 약관 제목이고, version은 동의한 버전이다.
                    지금은 동의를 받지 않는 PRIVACY도 예전에 동의한 회원에게는 나온다.

                    BENEFIT_NOTIFICATION은 한 번도 동의하지 않았으면 나오지 않고, 동의했다가 철회한 뒤에는 기록이 남아 계속 나온다.
                    같은 버전에 다시 동의해도 agreedAt은 그 버전에 처음 동의한 시각이다.
                    지금 동의한 상태인지와 최근에 바꾼 시각은 내 정보의 notificationSettings.benefit과 benefitChangedAt으로 본다.""")
    TermsAgreementsResponse getTermsAgreements(Long userId);

    @Operation(
            summary = "회원 탈퇴",
            description =
                    """
                    회원 데이터를 바로 지우고 소셜 연결을 끊는다. 지운 데이터는 복구할 수 없다.
                    이미 탈퇴한 회원이 다시 불러도 200을 준다. 앱은 가지고 있던 토큰을 모두 버린다.
                    애플 회원은 탈퇴 직전에 애플 인증을 다시 받아 authorizationCode를 헤더로 보낸다.
                    코드가 없거나 애플 연결을 끊지 못해도 탈퇴는 끝까지 진행하고 200을 준다.
                    이때 isAppleUnlinkFailed가 true이고, 앱은 iPhone 설정의 'Apple로 로그인' 목록에서 직접 해제하도록 안내한다.""")
    @Parameter(
            name = APPLE_AUTHORIZATION_CODE,
            in = ParameterIn.HEADER,
            schema = @Schema(type = "string"),
            description =
                    "애플 회원만 보낸다. 다시 인증해 받은 authorizationCode를 UTF-8 문자열로 바꾼 값이고,"
                            + " 한 번만 쓸 수 있으며 5분 동안 유효하다.")
    WithdrawalResponse withdraw(Long userId, HttpServletRequest request);
}
