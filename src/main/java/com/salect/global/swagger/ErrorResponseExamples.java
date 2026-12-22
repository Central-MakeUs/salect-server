package com.salect.global.swagger;

import com.salect.global.error.ErrorCode;
import com.salect.global.error.FieldErrorDetail;
import com.salect.global.error.ProblemDetailFactory;
import io.swagger.v3.oas.models.examples.Example;
import io.swagger.v3.oas.models.media.Content;
import io.swagger.v3.oas.models.media.MediaType;
import io.swagger.v3.oas.models.responses.ApiResponse;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;

/**
 * 같은 HTTP 상태의 에러 코드들을 Swagger 응답 하나(예시 여러 개)로 만든다. 예시 본문은 {@link ProblemDetailFactory}로 만들어 실제 에러
 * 응답과 같은 모양을 유지한다.
 */
final class ErrorResponseExamples {

    private static final String PROBLEM_JSON =
            org.springframework.http.MediaType.APPLICATION_PROBLEM_JSON_VALUE;

    private ErrorResponseExamples() {}

    static ApiResponse of(HttpStatus status, List<ErrorCode> codes) {
        MediaType mediaType = new MediaType();
        codes.forEach(
                code ->
                        mediaType.addExamples(
                                code.getCode(),
                                new Example()
                                        .summary(code.getCode() + " " + code.getMessage())
                                        .value(body(code))));
        return new ApiResponse()
                .description(status.getReasonPhrase())
                .content(new Content().addMediaType(PROBLEM_JSON, mediaType));
    }

    // Swagger는 별도 직렬화기(Jackson 2)를 써서 ProblemDetail을 그대로 넣으면 모양이 달라진다. 응답과 같은 키의 Map으로 옮긴다.
    private static Map<String, Object> body(ErrorCode code) {
        ProblemDetail problem = ProblemDetailFactory.of(code, null);
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("title", code.getStatus().getReasonPhrase());
        body.put("status", problem.getStatus());
        body.put("detail", problem.getDetail());
        body.put("instance", "/api/v1/...");
        if (problem.getProperties() != null) {
            body.putAll(problem.getProperties());
        }
        // 검증 실패만 fieldErrors가 붙으므로 예시도 그 모양을 보여 준다
        if (code == ErrorCode.INVALID_INPUT_VALUE) {
            body.put(
                    ProblemDetailFactory.FIELD_ERRORS,
                    List.of(new FieldErrorDetail("email", "not-an-email", "올바른 형식의 이메일 주소여야 합니다")));
        }
        return body;
    }
}
