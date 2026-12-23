package com.salect.user.controller;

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
