package com.salect.wishlist.service;

import com.salect.global.error.BusinessException;
import com.salect.global.error.ErrorCode;
import com.salect.pricing.service.GradeDiscountProperties;
import com.salect.product.service.CapturedPrice;
import com.salect.product.service.PriceComparison;
import com.salect.product.service.PriceHistoryService;
import com.salect.product.service.PriceRecordService;
import com.salect.user.domain.User;
import com.salect.user.repository.UserRepository;
import com.salect.wishlist.domain.WishlistItem;
import com.salect.wishlist.dto.PriceCheckResponse;
import com.salect.wishlist.dto.WishlistAddRequest;
import com.salect.wishlist.dto.WishlistAddResponse;
import com.salect.wishlist.dto.WishlistAddResult;
import com.salect.wishlist.repository.WishlistItemRepository;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 캡처한 상품들을 위시리스트에 담고, 믿을 수 있는 가격을 공용 기록에 넣는다.
 *
 * <p>데모 회원이 담은 가격과, 이름이 잘렸거나 오래됐거나 찍은 날짜를 모르거나 편집한 캡처의 가격은 공용 기록에 넣지 않는다.
 */
@Service
@RequiredArgsConstructor
class WishlistAdder {

    private final UserRepository userRepository;
    private final WishlistItemRepository wishlistItemRepository;
    private final WishlistItemFinder wishlistItemFinder;
    private final CapturedProductFinder capturedProductFinder;
    private final PriceRecordService priceRecordService;
    private final PriceHistoryService priceHistoryService;
    private final WaitingPriceChecks waitingPriceChecks;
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
        Instant now = clock.instant();
        List<Capture> captures =
                request.items().stream().map(item -> Capture.of(item, now)).toList();
        List<Screen> screens = Screen.of(captures);
        WishlistItems items = new WishlistItems(wishlistItemFinder.findAll(userId));
        CapturedProducts products = capturedProductFinder.find(captures, screens, items);
        List<CapturedPrice> recordedPrices =
                user.isDemo() ? List.of() : findRecordable(captures, products, items);
        priceRecordService.record(recordedPrices);
        WishlistAddition addition =
                new WishlistAddition(
                        user,
                        items,
                        products,
                        gradeDiscountProperties.unitPricingOf(user.getMusinsaGrade()),
                        wishlistItemRepository,
                        now);
        WishlistAddResponse response =
                new WishlistAddResponse(toResults(addition.addAll(captures, screens)));
        // 최근 가격의 행 잠금을 커밋 직전에만 잡도록, 미뤄 둔 저장까지 끝낸 뒤에 쓴다. 인기 상품을 함께 담는 회원끼리 오래 기다리지 않는다
        wishlistItemRepository.flush();
        priceRecordService.updateLatestPrices(recordedPrices);
        return response;
    }

    // 회원이 직접 입력한 값은 확인된 가격이 아니라서 모두가 쓰는 기록에 남기지 않는다. 다시 보낸 캡처는 이미 기록했거나 확인을 기다리는
    // 가격이라 건너뛴다. 그 사이 보통 가격이 바뀌었다고 여기서 넣으면 회원의 확인을 건너뛰거나 확인한 기록과 겹친다
    private static List<CapturedPrice> findRecordable(
            List<Capture> captures, CapturedProducts products, WishlistItems items) {
        return captures.stream()
                .filter(capture -> !capture.isTruncated())
                .filter(
                        capture ->
                                capture.isRecordable(
                                        products.check(capture, products.fullName(capture))))
                .filter(
                        capture ->
                                items.findByProduct(products.fullName(capture))
                                        .filter(capture::isResentFor)
                                        .isEmpty())
                .map(
                        capture ->
                                new CapturedPrice(
                                        products.fullName(capture).getId(),
                                        capture.salePrice(),
                                        capture.couponPrice(),
                                        capture.capturedAt()))
                .toList();
    }

    private List<WishlistAddResult> toResults(List<AddedItem> added) {
        List<PriceComparison> comparisons =
                priceHistoryService.compareAll(
                        added.stream().map(AddedItem::currentPrice).toList());
        Map<WishlistItem, PriceCheckResponse> priceChecks =
                waitingPriceChecks.find(
                        added.stream().map(AddedItem::savedItem).distinct().toList());
        return IntStream.range(0, added.size())
                .mapToObj(
                        i -> {
                            AddedItem item = added.get(i);
                            return item.toResult(
                                    comparisons.get(i), priceChecks.get(item.savedItem()));
                        })
                .toList();
    }
}
