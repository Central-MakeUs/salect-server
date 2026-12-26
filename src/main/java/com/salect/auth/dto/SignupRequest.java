package com.salect.auth.dto;

import com.salect.global.common.json.MaxItems;
import com.salect.global.common.validation.StorableText;
import com.salect.terms.dto.TermsAgreementRequest;
import com.salect.user.domain.User;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;

/** 소셜 로그인에서 받은 signupToken과 사용자가 동의한 약관, 소셜 계정의 이름. 이름은 없을 수 있다. */
public record SignupRequest(
        @NotBlank String signupToken,
        @NotNull @Size(max = MAX_AGREEMENTS) @MaxItems(MAX_AGREEMENTS)
                List<@NotNull @Valid TermsAgreementRequest> agreements,
        @Schema(nullable = true, description = "소셜 계정의 이름. 앞뒤 공백은 지운다. 없거나 공백뿐이면 이름 없이 가입한다.")
                @Size(max = User.MAX_NAME_LENGTH)
                @StorableText
                String name) {

    private static final int MAX_AGREEMENTS = 20;

    // 검증과 저장이 모두 정리된 값을 보도록 여기서 정리한다
    public SignupRequest {
        name = name == null || name.isBlank() ? null : name.strip();
    }

    // record 기본 toString은 토큰과 이름을 그대로 보여 준다
    @Override
    public String toString() {
        return "SignupRequest[signupToken=***, agreements=%s, name=***]".formatted(agreements);
    }
}
