package com.salect.wishlist.dto;

import com.salect.wishlist.domain.ProductCategory;
import tools.jackson.core.JsonParser;
import tools.jackson.core.JsonToken;
import tools.jackson.databind.DeserializationContext;
import tools.jackson.databind.deser.std.StdDeserializer;

/** 분류의 이름만 받는다. Jackson 기본 동작은 4와 "4"를 목록에서의 자리로 보고 바꿔, 잘못 보낸 값이 저장된다. */
class StrictCategoryDeserializer extends StdDeserializer<ProductCategory> {

    StrictCategoryDeserializer() {
        super(ProductCategory.class);
    }

    @Override
    public ProductCategory deserialize(JsonParser parser, DeserializationContext context) {
        if (parser.hasToken(JsonToken.VALUE_STRING)) {
            String name = parser.getString();
            for (ProductCategory category : ProductCategory.values()) {
                if (category.name().equals(name)) {
                    return category;
                }
            }
        }
        return (ProductCategory) context.reportInputMismatch(this, "분류 이름이 아닙니다.");
    }
}
