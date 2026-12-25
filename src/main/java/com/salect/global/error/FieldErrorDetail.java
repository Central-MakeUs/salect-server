package com.salect.global.error;

import java.util.Set;

/**
 * 검증 실패 응답의 fieldErrors 항목 (컨벤션 5.3). Spring의 {@link org.springframework.validation.FieldError}와
 * 이름이 겹치지 않게 Detail을 붙였다. 거절한 값을 그대로 돌려주지만 비밀번호와 기기 번호(fid), 회원 이름은 가린다.
 */
public record FieldErrorDetail(String field, String value, String reason) {

    private static final Set<String> SECRET_FIELDS = Set.of("password", "fid");
    // name은 상품명과 행사 이름에도 쓰므로 가입 요청에서만 가린다
    private static final String USER_NAME = "signupRequest.name";
    private static final String MASKED = "***";

    public static FieldErrorDetail from(org.springframework.validation.FieldError error) {
        return new FieldErrorDetail(
                error.getField(),
                isSecret(error) ? MASKED : String.valueOf(error.getRejectedValue()),
                error.getDefaultMessage());
    }

    private static boolean isSecret(org.springframework.validation.FieldError error) {
        return SECRET_FIELDS.contains(error.getField())
                || USER_NAME.equals(error.getObjectName() + "." + error.getField());
    }
}
