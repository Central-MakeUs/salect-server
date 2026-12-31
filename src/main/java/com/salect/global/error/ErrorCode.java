package com.salect.global.error;

import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;

/** 에러 코드는 이 enum 한 곳에서 관리한다 (컨벤션 7장). 형식은 도메인 접두어 1자 + 3자리 숫자. 한 번 배포된 코드값의 의미는 바꾸지 않는다. */
@Getter
@RequiredArgsConstructor
public enum ErrorCode {

    // ===== 공통 (C) =====
    INVALID_INPUT_VALUE(HttpStatus.BAD_REQUEST, "C001", "입력값이 올바르지 않습니다."),
    METHOD_NOT_ALLOWED(HttpStatus.METHOD_NOT_ALLOWED, "C002", "허용되지 않은 요청입니다."),
    ENTITY_NOT_FOUND(HttpStatus.NOT_FOUND, "C003", "요청한 리소스를 찾을 수 없습니다."),
    UNSUPPORTED_MEDIA_TYPE(HttpStatus.UNSUPPORTED_MEDIA_TYPE, "C004", "지원하지 않는 요청 형식입니다."),
    INTERNAL_SERVER_ERROR(HttpStatus.INTERNAL_SERVER_ERROR, "C999", "서버 오류가 발생했습니다."),

    // ===== 인증/인가 (A) =====
    UNAUTHORIZED(HttpStatus.UNAUTHORIZED, "A001", "인증이 필요합니다."),
    ACCESS_DENIED(HttpStatus.FORBIDDEN, "A002", "접근 권한이 없습니다."),
    ACCESS_TOKEN_EXPIRED(HttpStatus.UNAUTHORIZED, "A003", "인증이 만료되었습니다."),
    INVALID_REFRESH_TOKEN(HttpStatus.UNAUTHORIZED, "A004", "다시 로그인해 주세요."),
    INVALID_SOCIAL_TOKEN(HttpStatus.UNAUTHORIZED, "A005", "소셜 로그인 정보를 확인할 수 없습니다."),
    INVALID_SIGNUP_TOKEN(HttpStatus.UNAUTHORIZED, "A006", "가입 시간이 지났습니다. 다시 로그인해 주세요."),
    SOCIAL_KEY_UNAVAILABLE(
            HttpStatus.SERVICE_UNAVAILABLE, "A007", "소셜 로그인 서버에 연결할 수 없습니다. 잠시 후 다시 시도해 주세요."),
    INVALID_DEMO_CREDENTIALS(HttpStatus.UNAUTHORIZED, "A008", "아이디 또는 비밀번호가 올바르지 않습니다."),
    DEMO_LOGIN_LOCKED(HttpStatus.TOO_MANY_REQUESTS, "A009", "여러 번 틀려 로그인이 잠겼습니다. 잠시 후 다시 시도해 주세요."),

    // ===== 사용자 (U) =====
    TERMS_NOT_AGREED(HttpStatus.BAD_REQUEST, "U001", "필수 약관에 모두 동의해 주세요."),
    ALREADY_REGISTERED(HttpStatus.CONFLICT, "U002", "이미 가입된 계정입니다."),

    // ===== 위시리스트 (W) =====
    WISHLIST_ITEM_NOT_FOUND(HttpStatus.NOT_FOUND, "W001", "위시리스트 상품을 찾을 수 없습니다."),
    WISHLIST_LIMIT_EXCEEDED(HttpStatus.CONFLICT, "W002", "위시리스트에는 500개까지 담을 수 있습니다."),

    // ===== 보유 쿠폰 (P) =====
    OWNED_COUPON_NOT_FOUND(HttpStatus.NOT_FOUND, "P001", "쿠폰을 찾을 수 없습니다."),
    OWNED_COUPON_LIMIT_EXCEEDED(HttpStatus.CONFLICT, "P002", "쿠폰은 100개까지 추가할 수 있습니다."),

    // ===== 저장한 조합 (B) =====
    SAVED_COMBINATION_NOT_FOUND(HttpStatus.NOT_FOUND, "B001", "저장한 조합을 찾을 수 없습니다."),
    SAVED_COMBINATION_LIMIT_EXCEEDED(HttpStatus.CONFLICT, "B002", "조합은 10개까지 저장할 수 있습니다."),

    // ===== 구매 기록 (G) =====
    PURCHASE_NOT_FOUND(HttpStatus.NOT_FOUND, "G001", "구매 기록을 찾을 수 없습니다."),
    ;

    private final HttpStatus status;
    private final String code;
    private final String message;

    /** 프레임워크 예외(405·415 등)의 HTTP 상태에 대응하는 공통 코드를 고른다. 딱 맞는 코드가 없으면 4xx는 C001, 5xx는 C999로 보낸다. */
    public static ErrorCode fromFrameworkStatus(HttpStatusCode status) {
        return switch (status.value()) {
            case 400 -> INVALID_INPUT_VALUE;
            case 404 -> ENTITY_NOT_FOUND;
            case 405 -> METHOD_NOT_ALLOWED;
            case 415 -> UNSUPPORTED_MEDIA_TYPE;
            default -> status.is5xxServerError() ? INTERNAL_SERVER_ERROR : INVALID_INPUT_VALUE;
        };
    }

    /** 이 코드의 HTTP 상태가 주어진 상태와 같은지. 대체 코드로 매핑된 경우를 가려낼 때 쓴다. */
    public boolean matches(HttpStatusCode other) {
        return status.value() == other.value();
    }
}
