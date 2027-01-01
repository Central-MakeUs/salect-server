package com.salect.combination.service;

import com.salect.combination.dto.SampleCombinationItemRequest;
import com.salect.combination.dto.SampleCombinationRequest;
import com.salect.global.common.json.JsonArraySetting;
import com.salect.product.service.ProductIdentity;
import jakarta.validation.Validator;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.stereotype.Component;

/** 보낸 상품이 적을 때 예시 상품으로 채운다. SAMPLE_COMBINATION_ITEMS가 비어 있으면 없고, 틀리면 서버가 뜨지 않는다. */
@Component
@EnableConfigurationProperties(SampleCombinationProperties.class)
class SampleProducts {

    private static final JsonArraySetting SETTING =
            new JsonArraySetting("예시 상품(SAMPLE_COMBINATION_ITEMS)");

    private static final int TARGET_COUNT = 10;

    private final List<SampleCombinationItemRequest> items;

    SampleProducts(SampleCombinationProperties properties, Validator validator) {
        this.items = properties.items().isEmpty() ? List.of() : read(properties.items(), validator);
    }

    /** 설정에 적은 순서와 같다. */
    List<SampleCombinationItemRequest> items() {
        return items;
    }

    /** 보낸 상품이 TARGET_COUNT개보다 적으면 예시 상품을 앞에서부터 더한다. 같은 상품은 하나로 합친 뒤에 센다. 보낸 상품이 먼저, 보낸 순서대로다. */
    List<SampleItem> fill(List<SampleCombinationItemRequest> requested) {
        Map<ProductIdentity, SampleItem> filled = new LinkedHashMap<>();
        for (int i = 0; i < requested.size(); i++) {
            SampleItem item = new SampleItem(i, requested.get(i));
            filled.merge(item.candidate().identity(), item, SampleItem::replacedBy);
        }
        for (SampleCombinationItemRequest sample : items) {
            if (filled.size() >= TARGET_COUNT) {
                break;
            }
            SampleItem item = new SampleItem(null, sample);
            filled.putIfAbsent(item.candidate().identity(), item);
        }
        return List.copyOf(filled.values());
    }

    // 요청으로 받는 상품과 같은 규칙으로 검사한다
    private static List<SampleCombinationItemRequest> read(String json, Validator validator) {
        SampleCombinationItemRequest[] parsed =
                SETTING.parse(json, SampleCombinationItemRequest[].class);
        List<SampleCombinationItemRequest> items = parsed == null ? null : Arrays.asList(parsed);
        SETTING.validate(validator, new SampleCombinationRequest(items));
        return List.copyOf(items);
    }
}
