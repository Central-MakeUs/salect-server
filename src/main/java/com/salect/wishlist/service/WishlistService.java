package com.salect.wishlist.service;

import com.salect.global.error.BusinessException;
import com.salect.global.error.ErrorCode;
import com.salect.pricing.domain.UnitPricing;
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
import com.salect.wishlist.dto.WishlistItemResponse;
import com.salect.wishlist.dto.WishlistResponse;
import com.salect.wishlist.dto.WishlistUpdateRequest;
import com.salect.wishlist.repository.WishlistItemRepository;
import java.time.Clock;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 회원의 위시리스트를 보여 주고, 고치고, 지우며, 이상한 가격은 회원이 확인한 뒤에 공용 기록에 넣는다. 담기는 {@link WishlistAdder}가 맡는다.
 *
 * <p>쓰기는 모두 회원 행부터 잠가 같은 회원의 담기·수정·가격 확인·삭제·탈퇴를 차례로 처리한다. 데모 회원이 확인한 가격은 공용 기록에 넣지 않는다.
 */
@Service
@RequiredArgsConstructor
@EnableConfigurationProperties(GradeDiscountProperties.class)
@Transactional(readOnly = true)
public class WishlistService {

    private static final int MAX_DELETE_COUNT = 500;

    private final UserRepository userRepository;
    private final WishlistItemRepository wishlistItemRepository;
    private final WishlistAdder wishlistAdder;
    private final WaitingPriceChecks waitingPriceChecks;
    private final PriceRecordService priceRecordService;
    private final PriceHistoryService priceHistoryService;
    private final GradeDiscountProperties gradeDiscountProperties;
    private final Clock clock;

    @Transactional
    public WishlistAddResponse add(Long userId, WishlistAddRequest request) {
        return wishlistAdder.add(userId, request);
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
        if (request.category() != null) {
            item.changeCategory(request.category());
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
            // 잘린 이름을 알아보기 전에 담은 상품은 isRecordableOnConfirm이 true일 수 있다
            boolean isRecordable =
                    item.isRecordableOnConfirm()
                            && !item.getProduct().isNameTruncated()
                            && !user.isDemo();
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

    private List<WishlistItemResponse> toResponses(List<WishlistItem> items, Integer grade) {
        UnitPricing unitPricing = gradeDiscountProperties.unitPricingOf(grade);
        List<WishlistItemResponse> responses =
                items.stream().map(item -> WishlistItemResponse.from(item, unitPricing)).toList();
        List<PriceComparison> comparisons =
                priceHistoryService.compareAll(
                        IntStream.range(0, items.size())
                                .mapToObj(
                                        i ->
                                                WaitingPriceChecks.currentPriceOf(
                                                        items.get(i), responses.get(i)))
                                .toList());
        Map<WishlistItem, PriceCheckResponse> priceChecks = waitingPriceChecks.find(items);
        return IntStream.range(0, items.size())
                .mapToObj(
                        i ->
                                responses
                                        .get(i)
                                        .withPriceRecords(
                                                comparisons.get(i), priceChecks.get(items.get(i))))
                .toList();
    }
}
