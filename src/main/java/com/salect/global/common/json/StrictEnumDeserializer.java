package com.salect.global.common.json;

import tools.jackson.core.JsonParser;
import tools.jackson.core.JsonToken;
import tools.jackson.databind.DeserializationContext;
import tools.jackson.databind.deser.std.StdDeserializer;

/** enum의 이름만 받는다. Jackson 기본 동작은 0과 "0"을 목록에서의 자리로 보고 바꿔, 잘못 보낸 값이 저장된다. enum마다 상속해서 쓴다. */
public abstract class StrictEnumDeserializer<E extends Enum<E>> extends StdDeserializer<E> {

    private final Class<E> type;

    protected StrictEnumDeserializer(Class<E> type) {
        super(type);
        this.type = type;
    }

    @Override
    public E deserialize(JsonParser parser, DeserializationContext context) {
        if (parser.hasToken(JsonToken.VALUE_STRING)) {
            String name = parser.getString();
            for (E value : type.getEnumConstants()) {
                if (value.name().equals(name)) {
                    return value;
                }
            }
        }
        return type.cast(context.reportInputMismatch(this, "정해진 이름이 아닙니다."));
    }
}
