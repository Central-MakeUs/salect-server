package com.salect.global.error;

import java.net.URI;
import org.springframework.http.ProblemDetail;

/**
 * 에러 응답(ProblemDetail + code)의 모양을 만드는 유일한 곳 (컨벤션 5.3). 전역 핸들러와 Swagger 에러 예시가 같은 모양을 쓰도록 여기서만 만든다.
 */
public final class ProblemDetailFactory {

    public static final String CODE = "code";
    public static final String FIELD_ERRORS = "fieldErrors";

    private ProblemDetailFactory() {}

    /** ErrorCode의 상태·메시지·코드로 새 ProblemDetail을 만든다. path가 null이면 instance를 비운다. */
    public static ProblemDetail of(ErrorCode code, String path) {
        ProblemDetail problem =
                ProblemDetail.forStatusAndDetail(code.getStatus(), code.getMessage());
        return withCode(problem, code, path);
    }

    /** 이미 만들어진 ProblemDetail(프레임워크 예외 등)에 code와 instance를 채운다. */
    public static ProblemDetail withCode(ProblemDetail problem, ErrorCode code, String path) {
        problem.setProperty(CODE, code.getCode());
        if (problem.getInstance() == null && path != null) {
            problem.setInstance(URI.create(path));
        }
        return problem;
    }
}
