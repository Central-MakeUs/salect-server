package com.salect.global.swagger;

import com.salect.global.error.ErrorCode;
import io.swagger.v3.oas.models.Operation;
import io.swagger.v3.oas.models.responses.ApiResponses;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.springdoc.core.customizers.OperationCustomizer;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.method.HandlerMethod;

/**
 * API마다 문서에 붙일 에러 코드를 정한다. {@link ApiErrorCodes}에 적은 코드에, 인증이 필요한 API라면 401(A001·A003)을 더한다. 응답 모양은
 * {@link ErrorResponseExamples}가 만든다.
 */
@Component
public class ErrorExampleCustomizer implements OperationCustomizer {

    @Override
    public Operation customize(Operation operation, HandlerMethod handlerMethod) {
        List<ErrorCode> codes = collectErrorCodes(operation, handlerMethod);
        if (codes.isEmpty()) {
            return operation;
        }

        ApiResponses responses =
                operation.getResponses() != null ? operation.getResponses() : new ApiResponses();
        groupByStatus(codes)
                .forEach(
                        (status, sameStatusCodes) ->
                                responses.addApiResponse(
                                        String.valueOf(status.value()),
                                        ErrorResponseExamples.of(status, sameStatusCodes)));
        operation.setResponses(responses);
        return operation;
    }

    private static List<ErrorCode> collectErrorCodes(
            Operation operation, HandlerMethod handlerMethod) {
        List<ErrorCode> codes = new ArrayList<>();
        // getMethodAnnotation은 구현한 인터페이스(XxxApiDocs)의 어노테이션까지 찾는다
        ApiErrorCodes annotation = handlerMethod.getMethodAnnotation(ApiErrorCodes.class);
        if (annotation != null) {
            codes.addAll(List.of(annotation.value()));
        }
        if (requiresAuthentication(operation)) {
            codes.add(ErrorCode.UNAUTHORIZED);
            codes.add(ErrorCode.ACCESS_TOKEN_EXPIRED);
        }
        return codes.stream().distinct().toList();
    }

    // @SecurityRequirements()(빈 값)를 단 API만 security가 빈 목록이 된다. 그 외는 전역 Bearer 요구를 따른다.
    private static boolean requiresAuthentication(Operation operation) {
        return operation.getSecurity() == null || !operation.getSecurity().isEmpty();
    }

    private static Map<HttpStatus, List<ErrorCode>> groupByStatus(List<ErrorCode> codes) {
        Map<HttpStatus, List<ErrorCode>> grouped =
                new TreeMap<>(Comparator.comparingInt(HttpStatus::value));
        codes.stream()
                .sorted(Comparator.comparing(ErrorCode::getCode))
                .forEach(
                        code ->
                                grouped.computeIfAbsent(
                                                code.getStatus(), status -> new ArrayList<>())
                                        .add(code));
        return grouped;
    }
}
