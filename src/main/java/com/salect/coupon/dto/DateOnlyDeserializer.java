package com.salect.coupon.dto;

import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import tools.jackson.core.JsonParser;
import tools.jackson.core.JsonToken;
import tools.jackson.databind.DeserializationContext;
import tools.jackson.databind.deser.std.StdDeserializer;

/**
 * yyyy-MM-dd 문자열만 받는다. Jackson 기본 동작은 "2027-01-15T23:00:00Z"도 UTC 날짜로 잘라 받아, 한국 날짜와 다른 날이 저장될 수 있다.
 */
class DateOnlyDeserializer extends StdDeserializer<LocalDate> {

    DateOnlyDeserializer() {
        super(LocalDate.class);
    }

    @Override
    public LocalDate deserialize(JsonParser parser, DeserializationContext context) {
        if (parser.hasToken(JsonToken.VALUE_STRING)) {
            try {
                return LocalDate.parse(parser.getString());
            } catch (DateTimeParseException e) {
                // 아래에서 다른 형식과 같은 오류로 알린다
            }
        }
        return context.reportInputMismatch(this, "yyyy-MM-dd 날짜가 아닙니다.");
    }
}
