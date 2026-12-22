package com.salect.global.security;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerExceptionResolver;

/**
 * 필터 체인에서 터진 인증 실패(401)를 {@link com.salect.global.error.GlobalExceptionHandler}로 넘긴다 (컨벤션 6.4). 응답
 * 포맷을 한 곳에서만 만들기 위해 직접 JSON을 쓰지 않고 MVC 예외 처리로 위임한다.
 */
@Component
public class RestAuthEntryPoint implements AuthenticationEntryPoint {

    private final HandlerExceptionResolver resolver;

    // HandlerExceptionResolver 빈이 여러 개라 MVC 것을 지정한다. Lombok은 @Qualifier를 생성자로 옮기지 않아 직접 쓴다.
    public RestAuthEntryPoint(
            @Qualifier("handlerExceptionResolver") HandlerExceptionResolver resolver) {
        this.resolver = resolver;
    }

    @Override
    public void commence(
            HttpServletRequest request,
            HttpServletResponse response,
            AuthenticationException authException) {
        resolver.resolveException(request, response, null, authException);
    }
}
