package com.salect.global.error;

/**
 * 검증 실패 응답의 fieldErrors 항목 (컨벤션 5.3). Spring의 {@link org.springframework.validation.FieldError}와
 * 이름이 겹치지 않게 Detail을 붙였다.
 */
public record FieldErrorDetail(String field, String value, String reason) {

    public static FieldErrorDetail from(org.springframework.validation.FieldError error) {
        return new FieldErrorDetail(
                error.getField(),
                String.valueOf(error.getRejectedValue()),
                error.getDefaultMessage());
    }
}
