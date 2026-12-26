package com.salect.global.common.json;

import java.util.ArrayList;
import java.util.List;
import tools.jackson.core.JsonParser;
import tools.jackson.core.JsonToken;
import tools.jackson.databind.BeanProperty;
import tools.jackson.databind.DeserializationContext;
import tools.jackson.databind.JavaType;
import tools.jackson.databind.ValueDeserializer;
import tools.jackson.databind.deser.std.StdDeserializer;

/** {@link MaxItems}를 단 목록을 읽는다. 최대 개수를 넘는 원소를 만나면 만들기 전에 멈춘다. */
class MaxItemsDeserializer extends StdDeserializer<List<?>> {

    private final int maxItems;
    private final ValueDeserializer<Object> itemDeserializer;

    /** 필드를 만나기 전의 상태. 실제로 읽는 것은 {@link #createContextual}이 만든다. */
    MaxItemsDeserializer() {
        this(0, null);
    }

    private MaxItemsDeserializer(int maxItems, ValueDeserializer<Object> itemDeserializer) {
        super(List.class);
        this.maxItems = maxItems;
        this.itemDeserializer = itemDeserializer;
    }

    @Override
    public ValueDeserializer<?> createContextual(
            DeserializationContext context, BeanProperty property) {
        JavaType itemType = property.getType().getContentType();
        return new MaxItemsDeserializer(
                property.getAnnotation(MaxItems.class).value(),
                context.findContextualValueDeserializer(itemType, property));
    }

    @Override
    public List<?> deserialize(JsonParser parser, DeserializationContext context) {
        if (!parser.isExpectedStartArrayToken()) {
            return context.reportInputMismatch(this, "배열이 아닙니다.");
        }
        List<Object> items = new ArrayList<>();
        while (parser.nextToken() != JsonToken.END_ARRAY) {
            if (items.size() == maxItems) {
                return context.reportInputMismatch(this, "목록은 %d개까지 보낼 수 있습니다.", maxItems);
            }
            items.add(
                    parser.hasToken(JsonToken.VALUE_NULL)
                            ? itemDeserializer.getNullValue(context)
                            : itemDeserializer.deserialize(parser, context));
        }
        return items;
    }
}
