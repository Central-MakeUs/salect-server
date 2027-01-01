package com.salect.auth.controller;

import com.salect.auth.dto.DemoLoginRequest;
import com.salect.auth.dto.LogoutRequest;
import com.salect.auth.dto.RefreshTokenRequest;
import com.salect.auth.dto.SignupRequest;
import com.salect.auth.dto.SocialLoginRequest;
import com.salect.auth.dto.SocialLoginResponse;
import com.salect.auth.dto.TokenResponse;
import com.salect.global.error.ErrorCode;
import com.salect.global.swagger.ApiErrorCodes;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import io.swagger.v3.oas.annotations.tags.Tag;

/** 인증 API 문서. */
@Tag(name = "Auth", description = "로그인·가입·토큰")
public interface AuthApiDocs {

    @Operation(
            summary = "소셜 로그인",
            description =
                    """
                    소셜 SDK로 받은 ID 토큰과 그때 쓴 nonce를 보낸다.
                    status가 LOGGED_IN이면 tokens를, SIGNUP_REQUIRED이면 30분 동안 쓸 수 있는 signupToken을 준다.

                    - KAKAO: idToken은 카카오 SDK의 ID 토큰, nonce는 로그인을 요청할 때 넣은 값이다.
                    - APPLE(iOS): idToken은 identityToken을 UTF-8 문자열로 바꾼 값이다.
                      nonce는 request.nonce에 넣은 문자열 그대로다. 해시해서 넣었다면 해시한 값을 보낸다.""")
    @SecurityRequirements
    @ApiErrorCodes({
        ErrorCode.INVALID_INPUT_VALUE,
        ErrorCode.INVALID_SOCIAL_TOKEN,
        ErrorCode.SOCIAL_KEY_UNAVAILABLE
    })
    SocialLoginResponse login(SocialLoginRequest request);

    @Operation(
            summary = "데모 로그인",
            description =
                    """
                    앱 심사용 데모 계정 하나에 아이디와 비밀번호로 로그인한다. 가입과 비밀번호 찾기는 없다.
                    받은 토큰의 재발급·로그아웃·탈퇴는 다른 회원과 같다. 탈퇴한 뒤 다시 로그인하면 데모 계정을 새로 만든다.

                    - A008: 아이디나 비밀번호가 틀렸다. 어느 쪽인지는 알려 주지 않는다.
                    - A009: 비밀번호를 연속으로 10번 틀려 10분 동안 잠겼다. 맞는 비밀번호도 거부한다.
                    - C003: 이 서버에서 데모 로그인이 꺼져 있다.""")
    @SecurityRequirements
    @ApiErrorCodes({
        ErrorCode.INVALID_INPUT_VALUE,
        ErrorCode.INVALID_DEMO_CREDENTIALS,
        ErrorCode.ENTITY_NOT_FOUND,
        ErrorCode.DEMO_LOGIN_LOCKED
    })
    TokenResponse demoLogin(DemoLoginRequest request);

    @Operation(
            summary = "가입",
            description =
                    """
                    동의한 약관만 agreements에 담아 보낸다. 20개까지이고, 넘으면 fieldErrors 없이 C001이다.
                    버전은 약관 목록 조회에서 받은 값을 그대로 보낸다.

                    - SERVICE, AGE_OVER_14: 필수다. 빠지면 U001이다.
                    - BENEFIT_NOTIFICATION: 선택이다. 있으면 혜택 알림(광고) 수신에 동의한 것이고, 없으면 동의하지 않은 것이다.
                    - PRIVACY: 동의를 받지 않는 항목이다. 보내면 U001이다.

                    보낸 약관의 버전이 현재 버전과 다르면 U001이다.
                    C001이나 U001이면 같은 signupToken으로 다시 시도할 수 있다.

                    name은 소셜 계정의 이름이고 선택 값이다. 없거나 null이거나 공백뿐이면 이름 없이 가입한다.
                    앞뒤 공백을 지운 뒤 100자까지 받는다.
                    애플은 처음 승인할 때만 이름을 준다. 앱은 가입이 끝날 때까지 이름을 기기에 보관했다가 보낸다.""")
    @SecurityRequirements
    @ApiErrorCodes({
        ErrorCode.INVALID_INPUT_VALUE,
        ErrorCode.INVALID_SIGNUP_TOKEN,
        ErrorCode.TERMS_NOT_AGREED,
        ErrorCode.ALREADY_REGISTERED
    })
    TokenResponse signup(SignupRequest request);

    @Operation(
            summary = "토큰 재발급",
            description = "Access Token과 Refresh Token을 모두 새로 준다. 앱은 이전 Refresh Token을 버린다.")
    @SecurityRequirements
    @ApiErrorCodes({ErrorCode.INVALID_INPUT_VALUE, ErrorCode.INVALID_REFRESH_TOKEN})
    TokenResponse refresh(RefreshTokenRequest request);

    @Operation(
            summary = "로그아웃",
            description =
                    """
                    이 기기의 로그인만 끝낸다. 이미 없는 토큰이어도 204를 준다.
                    fid를 보내면 이 기기의 알림 등록도 지운다. 등록하지 않은 기기여도 204를 준다.""")
    @ApiErrorCodes({ErrorCode.INVALID_INPUT_VALUE})
    void logout(Long userId, LogoutRequest request);
}
