package com.salect.event.dto;

import java.time.DateTimeException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.temporal.ChronoUnit;
import tools.jackson.core.JsonParser;
import tools.jackson.core.JsonToken;
import tools.jackson.databind.DeserializationContext;
import tools.jackson.databind.deser.std.StdDeserializer;

/**
 * 시간대가 있는 ISO 8601 문자열만 받는다. Jackson 기본 동작은 숫자도 시각으로 바꿔, 잘못 보낸 값이 저장된다.
 *
 * <p>응답이 초 단위라 저장한 값과 같도록 초 아래는 버린다.
 */
class StrictInstantDeserializer extends StdDeserializer<Instant> {

    StrictInstantDeserializer() {
        super(Instant.class);
    }

    @Override
    public Instant deserialize(JsonParser parser, DeserializationContext context) {
        if (parser.hasToken(JsonToken.VALUE_STRING)) {
            try {
                return OffsetDateTime.parse(parser.getString())
                        .toInstant()
                        .truncatedTo(ChronoUnit.SECONDS);
            } catch (DateTimeException e) {
                // 아래에서 형식이 틀렸다고 알린다
            }
        }
        return context.reportInputMismatch(this, "시간대가 있는 ISO 8601 시각이 아닙니다.");
    }
}
