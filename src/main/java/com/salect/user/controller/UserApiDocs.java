package com.salect.user.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;

/** 회원 API 문서. */
@Tag(name = "User", description = "회원")
public interface UserApiDocs {

    @Operation(
            summary = "회원 탈퇴",
            description =
                    """
                    회원 데이터를 바로 지우고 소셜 연결을 끊는다. 지운 데이터는 복구할 수 없다.
                    이미 탈퇴한 회원이 다시 불러도 204를 준다. 앱은 가지고 있던 토큰을 모두 버린다.""")
    void withdraw(Long userId);
}
