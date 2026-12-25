package com.salect.global.common.json;

import tools.jackson.core.JsonParser;
import tools.jackson.core.JsonToken;
import tools.jackson.databind.DeserializationContext;
import tools.jackson.databind.deser.std.StdDeserializer;

/** JSON true와 false만 받는다. Jackson 기본 동작은 숫자와 문자열 "true"도 바꿔, 회원이 정하지 않은 값이 저장된다. */
public class StrictBooleanDeserializer extends StdDeserializer<Boolean> {

    StrictBooleanDeserializer() {
        super(Boolean.class);
    }

    @Override
    public Boolean deserialize(JsonParser parser, DeserializationContext context) {
        if (parser.hasToken(JsonToken.VALUE_TRUE)) {
            return true;
        }
        if (parser.hasToken(JsonToken.VALUE_FALSE)) {
            return false;
        }
        return context.reportInputMismatch(this, "true나 false가 아닙니다.");
    }
}
