package com.salect.global.error;

import lombok.Getter;

/**
 * 비즈니스 예외는 이 클래스 하나로 운반한다 (컨벤션 6.2).
 * 의미는 {@link ErrorCode}가 담고, 도메인마다 예외 클래스를 새로 만들지 않는다.
 */
@Getter
public class BusinessException extends RuntimeException {

    private final ErrorCode errorCode;

    public BusinessException(ErrorCode errorCode) {
        super(errorCode.getMessage());
        this.errorCode = errorCode;
    }
}
