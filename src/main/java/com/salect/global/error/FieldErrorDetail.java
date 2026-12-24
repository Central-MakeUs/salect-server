package com.salect.global.error;

/**
 * 검증 실패 응답의 fieldErrors 항목 (컨벤션 5.3). Spring의 {@link org.springframework.validation.FieldError}와
 * 이름이 겹치지 않게 Detail을 붙였다. 거절한 값을 그대로 돌려주지만 비밀번호는 가린다.
 */
public record FieldErrorDetail(String field, String value, String reason) {

    private static final String PASSWORD_FIELD = "password";
    private static final String MASKED = "***";

    public static FieldErrorDetail from(org.springframework.validation.FieldError error) {
        return new FieldErrorDetail(
                error.getField(),
                PASSWORD_FIELD.equals(error.getField())
                        ? MASKED
                        : String.valueOf(error.getRejectedValue()),
                error.getDefaultMessage());
    }
}
