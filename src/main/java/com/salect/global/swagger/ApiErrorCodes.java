package com.salect.global.swagger;

import com.salect.global.error.ErrorCode;
import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 이 API가 낼 수 있는 에러 코드를 적는다. Swagger 문서에 상태코드별 ProblemDetail 예시가 자동으로 붙는다. XxxApiDocs 인터페이스의 메서드에만
 * 단다 (컨벤션 5.5).
 *
 * <pre>
 * &#64;Operation(summary = "내 정보 조회")
 * &#64;ApiErrorCodes({ErrorCode.USER_NOT_FOUND})
 * UserResponse getMe(...);
 * </pre>
 *
 * 인증이 필요한 API의 401(A001·A003)은 자동으로 붙으므로 적지 않는다.
 */
@Documented
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
public @interface ApiErrorCodes {

    ErrorCode[] value();
}
