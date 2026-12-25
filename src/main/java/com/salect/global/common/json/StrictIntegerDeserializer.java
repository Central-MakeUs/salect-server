package com.salect.global.common.json;

import tools.jackson.core.JsonParser;
import tools.jackson.core.JsonToken;
import tools.jackson.databind.DeserializationContext;
import tools.jackson.databind.deser.std.StdDeserializer;

/** JSON 정수만 받는다. Jackson 기본 동작은 3.5를 3으로 자르고 문자열 "3"도 숫자로 바꿔, 회원이 정하지 않은 값이 저장된다. */
public class StrictIntegerDeserializer extends StdDeserializer<Integer> {

    StrictIntegerDeserializer() {
        super(Integer.class);
    }

    @Override
    public Integer deserialize(JsonParser parser, DeserializationContext context) {
        if (!parser.hasToken(JsonToken.VALUE_NUMBER_INT)) {
            return context.reportInputMismatch(this, "정수가 아닙니다.");
        }
        return parser.getIntValue();
    }
}
