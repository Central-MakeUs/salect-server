package com.salect.auth.service;

import com.salect.global.common.json.JsonArraySetting;
import com.salect.wishlist.domain.ProductCategory;
import com.salect.wishlist.dto.WishlistAddItemRequest;
import com.salect.wishlist.dto.WishlistAddRequest;
import com.salect.wishlist.service.WishlistService;
import jakarta.validation.Validator;
import java.time.Clock;
import java.util.Arrays;
import java.util.List;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.stereotype.Component;

/** 데모 회원에게 담아 줄 예시 상품. 데모 로그인을 켰는데 DEMO_LOGIN_ITEMS가 틀리면 서버가 뜨지 않는다. */
@Component
@EnableConfigurationProperties(DemoLoginProperties.class)
public class DemoWishlist {

    private static final int MAX_ITEMS = 20;

    private static final JsonArraySetting SETTING = new JsonArraySetting("예시 상품(DEMO_LOGIN_ITEMS)");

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
            // 담을 때와 같은 규칙으로 미리 검사해, 로그인할 때 실패하지 않게 한다
            SETTING.validate(validator, toRequest());
        }
    }

    /** 위시리스트가 비어 있을 때만 담는다. 회원 행을 잠근 트랜잭션 안에서 부른다. */
    public void fillIfEmpty(Long userId) {
        if (wishlistService.isEmpty(userId)) {
            wishlistService.add(userId, toRequest());
        }
    }

    private static List<SampleItem> parse(String json) {
        SampleItem[] parsed = SETTING.parse(json, SampleItem[].class);
        if (parsed == null || parsed.length == 0 || parsed.length > MAX_ITEMS) {
            throw SETTING.invalid("상품은 1개 이상 %d개 이하여야 합니다".formatted(MAX_ITEMS));
        }
        if (Arrays.asList(parsed).contains(null)) {
            throw SETTING.invalid("null인 상품이 있습니다");
        }
        return List.of(parsed);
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

    private record SampleItem(
            String brand,
            String name,
            ProductCategory category,
            String subCategory,
            Integer salePrice) {}
}
