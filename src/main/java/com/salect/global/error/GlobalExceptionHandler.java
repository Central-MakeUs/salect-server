package com.salect.global.error;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.ConstraintViolationException;
import java.util.List;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.web.firewall.RequestRejectedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.ServletWebRequest;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

/**
 * 모든 에러를 ProblemDetail(RFC 9457) + code 확장 필드로 내려준다 (컨벤션 5.3, 6장).
 *
 * <p>{@link ResponseEntityExceptionHandler}를 상속한다 (컨벤션 6.3). 상속하지 않으면 405·415·404 같은 프레임워크 예외가 맨 아래
 * Exception 안전망에 걸려 500으로 샌다.
 */
@Slf4j
@RestControllerAdvice
public class GlobalExceptionHandler extends ResponseEntityExceptionHandler {

    // 1) 의도적으로 던진 비즈니스 예외
    @ExceptionHandler(BusinessException.class)
    public ProblemDetail handleBusiness(BusinessException e, HttpServletRequest request) {
        ErrorCode code = e.getErrorCode();
        log.warn("[Business] {} - {}", code.getCode(), e.getMessage());
        return ProblemDetailFactory.of(code, request.getRequestURI());
    }

    // 2) @Validated 파라미터 검증 실패 (base 핸들러가 다루지 않는 예외)
    @ExceptionHandler(ConstraintViolationException.class)
    public ProblemDetail handleConstraintViolation(
            ConstraintViolationException e, HttpServletRequest request) {
        log.warn("[BadRequest] {}", e.getClass().getSimpleName());
        return ProblemDetailFactory.of(ErrorCode.INVALID_INPUT_VALUE, request.getRequestURI());
    }

    // 3) 인증/인가 예외. 컨트롤러 안(@PreAuthorize 등)에서 터진 것과,
    //    필터 체인에서 RestAuthEntryPoint·RestAccessDeniedHandler가 넘긴 것을 함께 처리한다.
    @ExceptionHandler(AuthenticationException.class)
    public ProblemDetail handleAuthentication(
            AuthenticationException e, HttpServletRequest request) {
        return ProblemDetailFactory.of(ErrorCode.UNAUTHORIZED, request.getRequestURI());
    }

    @ExceptionHandler(AccessDeniedException.class)
    public ProblemDetail handleAccessDenied(AccessDeniedException e, HttpServletRequest request) {
        return ProblemDetailFactory.of(ErrorCode.ACCESS_DENIED, request.getRequestURI());
    }

    // 4) 보안 필터가 거부한 헤더·파라미터. 읽는 순간 터져서 여기로 오고, 예외 메시지에 값이 그대로 들어 있어 남기지 않는다
    @ExceptionHandler(RequestRejectedException.class)
    public ProblemDetail handleRejectedRequest(
            RequestRejectedException e, HttpServletRequest request) {
        log.warn("[BadRequest] {}", e.getClass().getSimpleName());
        return ProblemDetailFactory.of(ErrorCode.INVALID_INPUT_VALUE, request.getRequestURI());
    }

    // 5) 마지막 안전망 (예상 못 한 예외만)
    @ExceptionHandler(Exception.class)
    public ProblemDetail handleUnexpected(Exception e, HttpServletRequest request) {
        log.error("[Unexpected]", e); // 스택트레이스는 서버 로그에만
        return ProblemDetailFactory.of(ErrorCode.INTERNAL_SERVER_ERROR, request.getRequestURI());
    }

    // @Valid 본문 검증 실패 → fieldErrors 포함
    @Override
    protected ResponseEntity<Object> handleMethodArgumentNotValid(
            MethodArgumentNotValidException ex,
            HttpHeaders headers,
            HttpStatusCode status,
            WebRequest request) {
        List<FieldErrorDetail> fieldErrors =
                ex.getBindingResult().getFieldErrors().stream()
                        .map(FieldErrorDetail::from)
                        .toList();
        ProblemDetail body = ex.getBody();
        body.setProperty(ProblemDetailFactory.FIELD_ERRORS, fieldErrors);
        return handleExceptionInternal(ex, body, headers, status, request);
    }

    // base 핸들러가 만든 프레임워크 예외 응답(400·404·405·415 …)에 공통 code를 붙인다
    @Override
    protected ResponseEntity<Object> handleExceptionInternal(
            Exception ex,
            Object body,
            HttpHeaders headers,
            HttpStatusCode statusCode,
            WebRequest request) {
        ErrorCode code = ErrorCode.fromFrameworkStatus(statusCode);
        ProblemDetail problem =
                body instanceof ProblemDetail pd ? pd : ProblemDetail.forStatus(statusCode);
        // 딱 맞는 코드일 때만 우리 메시지로 바꾸고, 대체 코드(C001·C999)면 프레임워크 설명을 그대로 둔다
        if (code.matches(statusCode)) {
            problem.setDetail(code.getMessage());
        }
        ProblemDetailFactory.withCode(problem, code, requestPath(request));
        logFrameworkException(ex, code, statusCode);
        return super.handleExceptionInternal(ex, problem, headers, statusCode, request);
    }

    // 사용자 입력이 섞일 수 있어 메시지 대신 예외 클래스명만 남긴다 (컨벤션 11.2)
    private static void logFrameworkException(
            Exception ex, ErrorCode code, HttpStatusCode statusCode) {
        if (statusCode.is5xxServerError()) {
            log.error("[Framework] {} - {}", code.getCode(), ex.getClass().getSimpleName(), ex);
        } else {
            log.warn("[Framework] {} - {}", code.getCode(), ex.getClass().getSimpleName());
        }
    }

    private static String requestPath(WebRequest request) {
        return request instanceof ServletWebRequest servletRequest
                ? servletRequest.getRequest().getRequestURI()
                : null;
    }
}
