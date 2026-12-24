package com.salect.auth.service;

import com.salect.wishlist.domain.ProductCategory;
import com.salect.wishlist.dto.WishlistAddItemRequest;
import com.salect.wishlist.dto.WishlistAddRequest;
import com.salect.wishlist.service.WishlistService;
import jakarta.validation.Validator;
import java.time.Clock;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.json.JsonMapper;

/** 데모 회원에게 담아 줄 예시 상품. 데모 로그인을 켰는데 DEMO_LOGIN_ITEMS가 틀리면 서버가 뜨지 않는다. */
@Component
@EnableConfigurationProperties(DemoLoginProperties.class)
public class DemoWishlist {

    private static final int MAX_ITEMS = 20;

    // 필드 이름의 오타와 소수점 가격을 조용히 넘기지 않게 한다
    private static final JsonMapper STRICT_MAPPER =
            JsonMapper.builder()
                    .enable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
                    .disable(DeserializationFeature.ACCEPT_FLOAT_AS_INT)
                    .build();

    private final List<SampleItem> items;
    private final WishlistService wishlistService;
    private final Clock clock;

    public DemoWishlist(
            DemoLoginProperties properties,
            Validator validator,
            WishlistService wishlistService,
            Clock clock) {
        this.items = properties.enabled() ? parse(properties.items()) : List.of();
        this.wishlistService = wishlistService;
        this.clock = clock;
        if (properties.enabled()) {
            validate(validator);
        }
    }

    /** 위시리스트가 비어 있을 때만 담는다. 회원 행을 잠근 트랜잭션 안에서 부른다. */
    public void fillIfEmpty(Long userId) {
        if (wishlistService.isEmpty(userId)) {
            wishlistService.add(userId, toRequest());
        }
    }

    // 값을 로그에 남기지 않도록 원인 예외 대신 틀린 자리만 알린다
    private static List<SampleItem> parse(String json) {
        SampleItem[] parsed;
        try {
            parsed = STRICT_MAPPER.readValue(json, SampleItem[].class);
        } catch (JacksonException e) {
            throw invalid(
                    e.getLocation() == null
                            ? "JSON 형식이 틀렸습니다"
                            : "JSON의 %d번째 줄 %d번째 글자 근처가 틀렸습니다"
                                    .formatted(
                                            e.getLocation().getLineNr(),
                                            e.getLocation().getColumnNr()));
        }
        if (parsed == null || parsed.length == 0 || parsed.length > MAX_ITEMS) {
            throw invalid("상품은 1개 이상 %d개 이하여야 합니다".formatted(MAX_ITEMS));
        }
        if (Arrays.asList(parsed).contains(null)) {
            throw invalid("null인 상품이 있습니다");
        }
        return List.of(parsed);
    }

    /** 담을 때와 같은 규칙으로 미리 검사해, 로그인할 때 실패하지 않게 한다. */
    private void validate(Validator validator) {
        String violations =
                validator.validate(toRequest()).stream()
                        .map(
                                violation ->
                                        violation.getPropertyPath() + " " + violation.getMessage())
                        .sorted()
                        .collect(Collectors.joining(", "));
        if (!violations.isEmpty()) {
            throw invalid(violations);
        }
    }

    private WishlistAddRequest toRequest() {
        return new WishlistAddRequest(
                items.stream()
                        .map(
                                item ->
                                        new WishlistAddItemRequest(
                                                item.brand(),
                                                item.name(),
                                                item.category(),
                                                item.subCategory(),
                                                item.salePrice(),
                                                null,
                                                clock.instant(),
                                                false,
                                                false))
                        .toList());
    }

    private static IllegalStateException invalid(String reason) {
        return new IllegalStateException("예시 상품(DEMO_LOGIN_ITEMS)이 올바르지 않습니다: " + reason);
    }

    private record SampleItem(
            String brand,
            String name,
            ProductCategory category,
            String subCategory,
            Integer salePrice) {}
}
