package com.salect.global.common.validation;

import tools.jackson.core.JsonParser;
import tools.jackson.core.JsonToken;
import tools.jackson.databind.DeserializationContext;
import tools.jackson.databind.deser.std.StdDeserializer;

/** JSON 문자열만 받는다. Jackson 기본 동작은 숫자나 true도 문자열로 바꿔, 앱이 잘못 보낸 값이 저장된다. */
class StrictStringDeserializer extends StdDeserializer<String> {

    StrictStringDeserializer() {
        super(String.class);
    }

    @Override
    public String deserialize(JsonParser parser, DeserializationContext context) {
        if (!parser.hasToken(JsonToken.VALUE_STRING)) {
            return context.reportInputMismatch(this, "문자열이 아닙니다.");
        }
        return parser.getString();
    }
}
