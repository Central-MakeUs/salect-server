package com.salect.global.common.json;

import jakarta.validation.Validator;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.json.JsonMapper;

/** JSON 배열로 받는 설정을 엄격하게 읽고 검사한다. 오류에는 설정 이름과 틀린 자리만 적고 값은 남기지 않는다. */
@RequiredArgsConstructor
public final class JsonArraySetting {

    // 필드 이름의 오타와 소수점 가격을 조용히 넘기지 않게 한다
    private static final JsonMapper STRICT_MAPPER =
            JsonMapper.builder()
                    .enable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
                    .disable(DeserializationFeature.ACCEPT_FLOAT_AS_INT)
                    .build();

    private final String name;

    /** JSON이 null이면 null을 돌려준다. */
    public <T> T[] parse(String json, Class<T[]> type) {
        try {
            return STRICT_MAPPER.readValue(json, type);
        } catch (JacksonException e) {
            // 원인 예외의 메시지에는 값이 들어 있어 넘기지 않는다
            throw invalid(
                    e.getLocation() == null
                            ? "JSON 형식이 틀렸습니다"
                            : "JSON의 %d번째 줄 %d번째 글자 근처가 틀렸습니다"
                                    .formatted(
                                            e.getLocation().getLineNr(),
                                            e.getLocation().getColumnNr()));
        }
    }

    /** 요청을 받을 때와 같은 검증 어노테이션으로 검사한다. */
    public void validate(Validator validator, Object request) {
        String violations =
                validator.validate(request).stream()
                        .map(
                                violation ->
                                        violation.getPropertyPath() + " " + violation.getMessage())
                        .sorted()
                        .collect(Collectors.joining(", "));
        if (!violations.isEmpty()) {
            throw invalid(violations);
        }
    }

    public IllegalStateException invalid(String reason) {
        return new IllegalStateException(name + "이 올바르지 않습니다: " + reason);
    }
}
