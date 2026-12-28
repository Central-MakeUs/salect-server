package com.salect.global.swagger;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.media.Schema;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springdoc.core.customizers.OpenApiCustomizer;
import org.springframework.stereotype.Component;

/**
 * {@code @Schema(nullable = true)}를 단 객체 필드를 "그 객체 또는 null"로 표시한다.
 *
 * <p>springdoc은 {@code $ref} 옆에 {@code type: null}을 붙이는데, OpenAPI 3.1에서는 둘을 모두 만족해야 한다는 뜻이라 맞는 값이
 * 없다.
 */
@Component
public class NullableRefCustomizer implements OpenApiCustomizer {

    private static final String NULL_TYPE = "null";

    @Override
    public void customise(OpenAPI openApi) {
        openApi.getComponents().getSchemas().values().stream()
                .map(NullableRefCustomizer::properties)
                .forEach(properties -> properties.replaceAll((name, property) -> fix(property)));
    }

    @SuppressWarnings("rawtypes") // swagger 모델이 제네릭 없는 Schema를 돌려준다
    private static Map<String, Schema> properties(Schema<?> schema) {
        return schema.getProperties() != null ? schema.getProperties() : Map.of();
    }

    private static Schema<?> fix(Schema<?> property) {
        if (property.get$ref() == null
                || property.getTypes() == null
                || !property.getTypes().contains(NULL_TYPE)) {
            return property;
        }
        Schema<?> reference = new Schema<>().$ref(property.get$ref());
        Schema<?> nullType = new Schema<>().types(Set.of(NULL_TYPE));
        return new Schema<>()
                .oneOf(List.of(reference, nullType))
                .description(property.getDescription());
    }
}
