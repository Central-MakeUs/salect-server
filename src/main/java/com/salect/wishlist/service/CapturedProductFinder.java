package com.salect.wishlist.service;

import com.salect.product.domain.Product;
import com.salect.product.service.LatestPriceService;
import com.salect.product.service.PriceCheckService;
import com.salect.product.service.ProductCandidate;
import com.salect.product.service.ProductService;
import com.salect.product.service.TruncatedProduct;
import com.salect.product.service.TruncatedProductService;
import com.salect.wishlist.domain.WishlistItem;
import java.time.Instant;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** 담기 전에, 캡처한 상품들의 공용 상품과 보통 가격, 최근 가격, 채울 분류를 한꺼번에 찾는다. 캡처가 몇 개든 SQL 수는 같다. */
@Component
@RequiredArgsConstructor
class CapturedProductFinder {

    private final ProductService productService;
    private final TruncatedProductService truncatedProductService;
    private final PriceCheckService priceCheckService;
    private final LatestPriceService latestPriceService;
    private final CategoryGuessFinder categoryGuessFinder;

    /** 없는 상품은 만든다. 같은 요청의 전체 이름 상품도 잘린 이름에 맞는 상품이 되도록 전체 이름부터 찾는다. */
    CapturedProducts find(List<Capture> captures, List<Screen> screens, WishlistItems items) {
        Map<ProductCandidate, Product> fullNames = findFullNames(captures);
        Set<ProductCandidate> names = new LinkedHashSet<>();
        screens.forEach(screen -> names.add(screen.name()));
        Map<ProductCandidate, TruncatedProduct> truncatedNames =
                truncatedProductService.findOrCreate(
                        names,
                        (name, isMatched) ->
                                isTruncatedNeeded(
                                        name, isMatched, captures, screens, fullNames, items));
        Set<Long> productIds = productIds(fullNames.values(), truncatedNames, items);
        return new CapturedProducts(
                fullNames,
                truncatedNames,
                priceCheckService.findUsualPrices(productIds),
                latestPriceService.findAll(productIds),
                categoryGuessFinder.find(productIds));
    }

    private Map<ProductCandidate, Product> findFullNames(List<Capture> captures) {
        List<ProductCandidate> candidates =
                captures.stream()
                        .filter(capture -> !capture.isTruncated())
                        .map(Capture::candidate)
                        .distinct()
                        .toList();
        Set<ProductCandidate> renamable =
                captures.stream()
                        .filter(capture -> !capture.isColorGuessed())
                        .map(Capture::candidate)
                        .collect(Collectors.toSet());
        List<Product> products = productService.findOrCreate(candidates, renamable).products();
        Map<ProductCandidate, Product> fullNames = new HashMap<>();
        for (int i = 0; i < candidates.size(); i++) {
            fullNames.put(candidates.get(i), products.get(i));
        }
        return fullNames;
    }

    // 잘린 이름 그대로 담는 상품은 한 화면의 수가 이미 담긴 수보다 많거나, 이어서 찍은 상품이 있을 때만 생긴다.
    // 비슷하게 잘린 이름으로 담긴 상품은 이번 요청에서 전체 이름으로 이어지면 이 이름으로도 보이므로 함께 본다.
    // 하나뿐이고 맞는 상품도 하나면 그 상품으로 담는다. 전체 이름을 먼저 담으므로, 이번에 담을 전체 이름의 수도 담긴 것으로 센다
    private static boolean isTruncatedNeeded(
            ProductCandidate name,
            boolean isMatched,
            List<Capture> captures,
            List<Screen> screens,
            Map<ProductCandidate, Product> fullNames,
            WishlistItems items) {
        // 띄어쓰기만 다른 이름들은 상품이 하나다
        long adding = fullNames.values().stream().distinct().filter(name::isCutFrom).count();
        List<WishlistItem> saved = items.findAllShownAs(name);
        long minSaved = Math.max(saved.size(), adding);
        List<Instant> otherTimes =
                Stream.of(
                                saved.stream().map(WishlistItem::getSeenAt),
                                items.findUnlinkedSimilar(name).stream()
                                        .map(WishlistItem::getSeenAt),
                                captures.stream()
                                        .filter(capture -> !capture.isTruncated())
                                        .filter(
                                                capture ->
                                                        name.isCutFrom(
                                                                fullNames.get(capture.candidate())))
                                        .map(Capture::capturedAt),
                                screens.stream()
                                        .filter(screen -> !screen.name().isSameAs(name))
                                        .filter(screen -> screen.name().isSimilar(name))
                                        .map(Screen::capturedAt))
                        .flatMap(Function.identity())
                        .toList();
        List<Screen> ownScreens =
                screens.stream().filter(screen -> screen.name().isSameAs(name)).toList();
        return ownScreens.stream()
                .anyMatch(
                        screen ->
                                (screen.size() > minSaved && (screen.size() > 1 || !isMatched))
                                        || otherTimes.stream()
                                                .anyMatch(
                                                        time ->
                                                                SameVisit.includes(
                                                                        time, screen.capturedAt()))
                                        || ownScreens.stream()
                                                .filter(other -> other != screen)
                                                .map(Screen::capturedAt)
                                                .anyMatch(
                                                        time ->
                                                                SameVisit.includes(
                                                                        time,
                                                                        screen.capturedAt())));
    }

    /** 캡처한 가격을 견주거나 분류를 채우게 될 수 있는 상품을 모두 모은다. */
    private static Set<Long> productIds(
            Collection<Product> fullNames,
            Map<ProductCandidate, TruncatedProduct> truncatedNames,
            WishlistItems items) {
        Set<Long> ids = new HashSet<>();
        fullNames.forEach(product -> ids.add(product.getId()));
        truncatedNames.forEach(
                (name, found) -> {
                    Stream.of(found.matched(), found.truncated())
                            .filter(Objects::nonNull)
                            .forEach(product -> ids.add(product.getId()));
                    items.findAllShownAs(name).forEach(item -> ids.add(item.getProduct().getId()));
                });
        return ids;
    }
}
