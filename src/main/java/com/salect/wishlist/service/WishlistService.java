package com.salect.wishlist.service;

import com.salect.global.error.BusinessException;
import com.salect.global.error.ErrorCode;
import com.salect.pricing.domain.UnitPricing;
import com.salect.pricing.service.GradeDiscountProperties;
import com.salect.product.domain.Product;
import com.salect.product.service.CapturedPrice;
import com.salect.product.service.CurrentPrice;
import com.salect.product.service.PriceCheck;
import com.salect.product.service.PriceCheckService;
import com.salect.product.service.PriceComparison;
import com.salect.product.service.PriceHistoryService;
import com.salect.product.service.PriceRecordService;
import com.salect.product.service.ProductCandidate;
import com.salect.product.service.ProductPrice;
import com.salect.product.service.ProductService;
import com.salect.user.domain.User;
import com.salect.user.repository.UserRepository;
import com.salect.wishlist.domain.ProductCategory;
import com.salect.wishlist.domain.WishlistItem;
import com.salect.wishlist.dto.PriceCheckResponse;
import com.salect.wishlist.dto.WishlistAddItemRequest;
import com.salect.wishlist.dto.WishlistAddRequest;
import com.salect.wishlist.dto.WishlistAddResponse;
import com.salect.wishlist.dto.WishlistAddResult;
import com.salect.wishlist.dto.WishlistAddStatus;
import com.salect.wishlist.dto.WishlistItemResponse;
import com.salect.wishlist.dto.WishlistResponse;
import com.salect.wishlist.dto.WishlistUpdateRequest;
import com.salect.wishlist.repository.WishlistItemRepository;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 회원의 위시리스트를 담고, 보여 주고, 고치고, 지우며, 이상한 가격은 회원이 확인한 뒤에 공용 기록에 넣는다.
 *
 * <p>쓰기는 모두 회원 행부터 잠가 같은 회원의 담기·수정·가격 확인·삭제·탈퇴를 차례로 처리한다. 데모 회원이 담거나 확인한 가격과, 오래됐거나 찍은 날짜를 모르거나 편집한
 * 캡처의 가격은 공용 기록에 넣지 않는다.
 */
@Service
@RequiredArgsConstructor
@EnableConfigurationProperties(GradeDiscountProperties.class)
@Transactional(readOnly = true)
public class WishlistService {

    private static final int MAX_ITEMS = 500;
    private static final int MAX_DELETE_COUNT = 500;

    /** 찍은 지 이보다 오래된 캡처의 가격은 지금 가격으로 보지 않아 공용 기록에 넣지 않는다. */
    private static final Duration MAX_RECORDABLE_AGE = Duration.ofDays(7);

    private final UserRepository userRepository;
    private final WishlistItemRepository wishlistItemRepository;
    private final ProductService productService;
    private final PriceCheckService priceCheckService;
    private final PriceRecordService priceRecordService;
    private final PriceHistoryService priceHistoryService;
    private final GradeDiscountProperties gradeDiscountProperties;
    private final Clock clock;

    /** 하나라도 담을 수 없으면 전부 되돌린다. */
    @Transactional
    public WishlistAddResponse add(Long userId, WishlistAddRequest request) {
        // 탈퇴한 뒤에도 Access Token은 만료될 때까지 통과한다
        User user =
                userRepository
                        .findByIdForUpdate(userId)
                        .orElseThrow(() -> new BusinessException(ErrorCode.UNAUTHORIZED));
        List<Capture> captures = toCaptures(request.items());
        Map<Long, WishlistItem> itemsByProduct =
                wishlistItemRepository.findAllByUser(userId).stream()
                        .collect(
                                Collectors.toMap(
                                        item -> item.getProduct().getId(), Function.identity()));
        if (!user.isDemo()) {
            recordPrices(captures, itemsByProduct);
        }

        UnitPricing unitPricing = gradeDiscountProperties.unitPricingOf(user.getMusinsaGrade());
        List<AddedItem> added = new ArrayList<>();
        for (Capture capture : captures) {
            WishlistItem existing = itemsByProduct.get(capture.product().getId());
            if (existing != null) {
                added.add(recapture(existing, capture, unitPricing));
                continue;
            }
            if (itemsByProduct.size() >= MAX_ITEMS) {
                throw new BusinessException(ErrorCode.WISHLIST_LIMIT_EXCEEDED);
            }
            WishlistItem newItem = wishlistItemRepository.save(capture.toItem(user));
            itemsByProduct.put(capture.product().getId(), newItem);
            added.add(AddedItem.of(WishlistAddStatus.ADDED, null, newItem, capture, unitPricing));
        }
        return new WishlistAddResponse(toResults(added));
    }

    public WishlistResponse getItems(Long userId) {
        // 등급을 먼저 읽으면, 읽는 사이 탈퇴해도 상품이 등급 할인 없는 금액으로 나가지 않는다
        Integer grade = userRepository.findMusinsaGradeById(userId).orElse(null);
        return new WishlistResponse(
                toResponses(wishlistItemRepository.findAllByUser(userId), grade));
    }

    public boolean isEmpty(Long userId) {
        return !wishlistItemRepository.existsByUserId(userId);
    }

    /** 보낸 값만 바꾼다. 없는 상품과 남의 상품은 구분하지 않는다. */
    @Transactional
    public WishlistItemResponse update(Long userId, Long itemId, WishlistUpdateRequest request) {
        Integer grade =
                userRepository.findByIdForUpdate(userId).map(User::getMusinsaGrade).orElse(null);
        WishlistItem item = findOwned(userId, itemId);
        if (request.name() != null) {
            item.rename(request.name());
        }
        if (request.salePrice() != null) {
            item.changeSalePrice(request.salePrice(), clock.instant());
        }
        if (request.optionText() != null) {
            item.changeOptionText(request.optionText());
        }
        if (request.isMustBuy() != null) {
            item.changeMustBuy(request.isMustBuy());
        }
        return toResponses(List.of(item), grade).getFirst();
    }

    /**
     * 확인을 기다리던 가격을 공용 기록에 넣는다. 담을 때 기록하지 않기로 한 캡처면 기다리는 상태만 푼다. 기다리는 가격이 없으면 아무것도 바꾸지 않아 여러 번 불러도
     * 된다. salePrice는 회원이 화면에서 본 가격이다. 그 사이 다른 가격으로 바뀌었으면 회원이 보지 않은 가격이므로 기록하지 않고 계속 기다린다.
     */
    @Transactional
    public WishlistItemResponse confirmPrice(Long userId, Long itemId, int salePrice) {
        User user =
                userRepository
                        .findByIdForUpdate(userId)
                        .orElseThrow(
                                () -> new BusinessException(ErrorCode.WISHLIST_ITEM_NOT_FOUND));
        WishlistItem item = findOwned(userId, itemId);
        if (item.isPriceCheckNeeded() && item.getSalePrice() == salePrice) {
            boolean isRecordable = item.isRecordableOnConfirm() && !user.isDemo();
            if (isRecordable) {
                priceRecordService.recordConfirmed(
                        new CapturedPrice(
                                item.getProduct().getId(),
                                item.getSalePrice(),
                                item.getCouponPrice(),
                                item.getPricedAt()));
            }
            item.confirmPrice(isRecordable);
        }
        return toResponses(List.of(item), user.getMusinsaGrade()).getFirst();
    }

    /** 없는 상품과 남의 상품은 조용히 건너뛴다. */
    @Transactional
    public void delete(Long userId, List<Long> itemIds) {
        if (itemIds.size() > MAX_DELETE_COUNT) {
            throw new BusinessException(ErrorCode.INVALID_INPUT_VALUE);
        }
        userRepository.findByIdForUpdate(userId);
        wishlistItemRepository.deleteOwned(userId, itemIds);
    }

    /** 탈퇴하는 회원의 위시리스트를 모두 지운다. */
    @Transactional
    public void deleteAll(Long userId) {
        wishlistItemRepository.deleteByUser(userId);
    }

    private WishlistItem findOwned(Long userId, Long itemId) {
        return wishlistItemRepository
                .findOwned(itemId, userId)
                .orElseThrow(() -> new BusinessException(ErrorCode.WISHLIST_ITEM_NOT_FOUND));
    }

    private List<Capture> toCaptures(List<WishlistAddItemRequest> requests) {
        Instant now = clock.instant();
        List<Product> products =
                productService
                        .findOrCreate(
                                requests.stream()
                                        .map(
                                                request ->
                                                        new ProductCandidate(
                                                                request.brand(), request.name()))
                                        .toList())
                        .products();
        List<PriceCheck> checks =
                priceCheckService.checkAll(
                        IntStream.range(0, requests.size())
                                .mapToObj(
                                        i ->
                                                new ProductPrice(
                                                        products.get(i).getId(),
                                                        requests.get(i).salePrice()))
                                .toList());
        return IntStream.range(0, requests.size())
                .mapToObj(i -> Capture.of(products.get(i), requests.get(i), checks.get(i), now))
                .toList();
    }

    // 회원이 직접 입력한 값은 확인된 가격이 아니라서 모두가 쓰는 기록에 남기지 않는다. 다시 보낸 캡처는 이미 기록했거나 확인을 기다리는
    // 가격이라 건너뛴다. 그 사이 보통 가격이 바뀌었다고 여기서 넣으면 회원의 확인을 건너뛰거나 확인한 기록과 겹친다
    private void recordPrices(List<Capture> captures, Map<Long, WishlistItem> itemsByProduct) {
        priceRecordService.record(
                captures.stream()
                        .filter(Capture::isRecordable)
                        .filter(
                                capture ->
                                        !capture.isPriceOf(
                                                itemsByProduct.get(capture.product().getId())))
                        .map(
                                capture ->
                                        new CapturedPrice(
                                                capture.product().getId(),
                                                capture.salePrice(),
                                                capture.couponPrice(),
                                                capture.capturedAt()))
                        .toList());
    }

    private static AddedItem recapture(
            WishlistItem item, Capture capture, UnitPricing unitPricing) {
        int before = item.getSalePrice();
        item.recapture(
                capture.category(),
                capture.subCategory(),
                capture.salePrice(),
                capture.couponPrice(),
                capture.capturedAt(),
                capture.isPriceCheckNeeded(),
                capture.isTrusted());
        Integer previousSalePrice = item.getSalePrice() == before ? null : before;
        return AddedItem.of(
                WishlistAddStatus.ALREADY_IN, previousSalePrice, item, capture, unitPricing);
    }

    private List<WishlistAddResult> toResults(List<AddedItem> added) {
        List<PriceComparison> comparisons =
                priceHistoryService.compareAll(
                        added.stream().map(AddedItem::currentPrice).toList());
        Map<WishlistItem, PriceCheckResponse> priceChecks =
                findPriceChecks(added.stream().map(AddedItem::savedItem).distinct().toList());
        return IntStream.range(0, added.size())
                .mapToObj(
                        i -> {
                            AddedItem item = added.get(i);
                            return item.toResult(
                                    comparisons.get(i), priceChecks.get(item.savedItem()));
                        })
                .toList();
    }

    private List<WishlistItemResponse> toResponses(List<WishlistItem> items, Integer grade) {
        UnitPricing unitPricing = gradeDiscountProperties.unitPricingOf(grade);
        List<PriceComparison> comparisons =
                priceHistoryService.compareAll(
                        items.stream().map(WishlistService::currentPriceOf).toList());
        Map<WishlistItem, PriceCheckResponse> priceChecks = findPriceChecks(items);
        return IntStream.range(0, items.size())
                .mapToObj(
                        i ->
                                WishlistItemResponse.from(items.get(i), unitPricing)
                                        .withPriceRecords(
                                                comparisons.get(i), priceChecks.get(items.get(i))))
                .toList();
    }

    /** 확인을 기다리고 견줄 기록이 있는 상품의 보통 가격만 담는다. 몇 개든 조회는 한 번이고, 기다리는 상품이 없으면 조회하지 않는다. */
    private Map<WishlistItem, PriceCheckResponse> findPriceChecks(List<WishlistItem> items) {
        List<WishlistItem> waiting =
                items.stream().filter(WishlistItem::isPriceCheckNeeded).toList();
        if (waiting.isEmpty()) {
            return Map.of();
        }
        List<PriceCheck> checks =
                priceCheckService.checkAll(
                        waiting.stream()
                                .map(
                                        item ->
                                                new ProductPrice(
                                                        item.getProduct().getId(),
                                                        item.getSalePrice()))
                                .toList());
        Map<WishlistItem, PriceCheckResponse> priceChecks = new HashMap<>();
        for (int i = 0; i < waiting.size(); i++) {
            Integer usualPrice = checks.get(i).usualPrice();
            if (usualPrice != null) {
                priceChecks.put(waiting.get(i), new PriceCheckResponse(usualPrice));
            }
        }
        return priceChecks;
    }

    private static CurrentPrice currentPriceOf(WishlistItem item) {
        return new CurrentPrice(item.getProduct().getId(), item.getSalePrice(), item.getPricedAt());
    }

    /** 담은 직후의 상품. 같은 상품이 한 요청에 또 있으면 값이 다시 바뀌므로 그때의 값을 따로 남긴다. */
    private record AddedItem(
            WishlistAddStatus status,
            Integer previousSalePrice,
            CurrentPrice currentPrice,
            WishlistItemResponse item,
            WishlistItem savedItem,
            Capture capture) {

        static AddedItem of(
                WishlistAddStatus status,
                Integer previousSalePrice,
                WishlistItem item,
                Capture capture,
                UnitPricing unitPricing) {
            return new AddedItem(
                    status,
                    previousSalePrice,
                    currentPriceOf(item),
                    WishlistItemResponse.from(item, unitPricing),
                    item,
                    capture);
        }

        /** savedPriceCheck는 요청을 모두 반영한 뒤의 상품이 확인을 기다리면 그 보통 가격, 아니면 null이다. */
        WishlistAddResult toResult(PriceComparison comparison, PriceCheckResponse savedPriceCheck) {
            return new WishlistAddResult(
                    status,
                    previousSalePrice,
                    item.withPriceRecords(comparison, isPriceKept() ? savedPriceCheck : null),
                    priceCheck());
        }

        /** 이 결과의 가격이 같은 요청의 뒤 상품으로 바뀌지 않았는지. */
        private boolean isPriceKept() {
            return savedItem.isPricedBy(
                    item.salePrice(), item.couponPrice(), currentPrice.pricedAt());
        }

        // 같은 상품이 뒤에 또 있어 가격이 바뀌었으면, 이 결과의 가격은 확인해도 기록되지 않으므로 묻지 않는다
        private PriceCheckResponse priceCheck() {
            boolean isWaiting = savedItem.isPriceCheckNeeded() && capture.isPriceOf(savedItem);
            return isWaiting && !capture.isManualInput() && capture.usualPrice() != null
                    ? new PriceCheckResponse(capture.usualPrice())
                    : null;
        }
    }

    /**
     * 담을 상품과 캡처한 분류·가격, 견줄 보통 가격. 견줄 기록이 없으면 usualPrice는 null이다. isTrusted는 캡처한 가격을 찍은 날의 가격으로 믿고
     * 공용 기록에 넣어도 되는지다.
     */
    private record Capture(
            Product product,
            ProductCategory category,
            String subCategory,
            int salePrice,
            Integer couponPrice,
            Instant capturedAt,
            boolean isManualInput,
            Integer usualPrice,
            boolean isPriceCheckNeeded,
            boolean isTrusted) {

        // 찍은 날짜를 모르면 지금 찍은 것으로 본다. 기기 시계가 빨라 미래 시각이 와도, 그 시각이 될 때까지 새 가격을 반영하지 못하므로 지금으로 본다.
        // 다시 보낸 캡처를 저장된 시각과 비교해 알아보도록 DB가 저장하는 마이크로초까지만 쓴다
        static Capture of(
                Product product, WishlistAddItemRequest request, PriceCheck check, Instant now) {
            boolean isDateUnknown = request.capturedAt() == null;
            Instant capturedAt =
                    isDateUnknown || request.capturedAt().isAfter(now) ? now : request.capturedAt();
            boolean isTooOld = capturedAt.isBefore(now.minus(MAX_RECORDABLE_AGE));
            return new Capture(
                    product,
                    request.category(),
                    request.subCategory(),
                    request.salePrice(),
                    request.couponPrice(),
                    capturedAt.truncatedTo(ChronoUnit.MICROS),
                    request.isManualInput(),
                    check.usualPrice(),
                    check.isOutlier() && !request.isManualInput(),
                    !isDateUnknown && !isTooOld && !request.isEdited());
        }

        /** 회원의 확인 없이 바로 기록하는 가격인지. */
        boolean isRecordable() {
            return isTrusted && !isManualInput && !isPriceCheckNeeded;
        }

        /** 아직 담지 않은 상품이면 item은 null이다. */
        boolean isPriceOf(WishlistItem item) {
            return item != null && item.isPricedBy(salePrice, couponPrice, capturedAt);
        }

        WishlistItem toItem(User user) {
            return new WishlistItem(
                    user.getId(),
                    product,
                    category,
                    subCategory,
                    salePrice,
                    couponPrice,
                    capturedAt,
                    isPriceCheckNeeded,
                    isTrusted,
                    isRecordable() && !user.isDemo());
        }
    }
}
