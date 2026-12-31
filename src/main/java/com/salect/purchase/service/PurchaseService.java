package com.salect.purchase.service;

import com.salect.combination.domain.SavedCombinationKind;
import com.salect.combination.dto.CombinationItemResponse;
import com.salect.combination.dto.CombinationPreviewResponse;
import com.salect.combination.service.CombinationPreviewService;
import com.salect.global.error.BusinessException;
import com.salect.global.error.ErrorCode;
import com.salect.purchase.domain.AnsweredTime;
import com.salect.purchase.domain.PlannedItem;
import com.salect.purchase.domain.Purchase;
import com.salect.purchase.domain.PurchaseAnswer;
import com.salect.purchase.dto.PurchaseResponse;
import com.salect.purchase.dto.PurchaseUpdateRequest;
import com.salect.purchase.dto.PurchasesResponse;
import com.salect.purchase.repository.PurchaseRepository;
import com.salect.user.repository.UserRepository;
import com.salect.user.service.UserService;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 구매하러 간 조합을 그때 값으로 남기고, 조합대로 샀는지에 대한 답을 받는다. 샀다고 답하면 그때의 예산을 끝낸다.
 *
 * <p>쓰기는 모두 회원 행부터 잠가 같은 회원의 기록·답·예산 저장·상품 삭제·탈퇴를 차례로 처리한다.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class PurchaseService {

    private static final int MAX_UNANSWERED = 20;

    private final UserRepository userRepository;
    private final PurchaseRepository purchaseRepository;
    private final CombinationPreviewService previewService;
    private final UserService userService;
    private final Clock clock;

    /** 종류와 상품이 모두 같은 답하지 않은 기록이 있으면 새로 만들지 않고 지금 값으로 바꾼다. */
    @Transactional
    public PurchaseResult save(Long userId, SavedCombinationKind kind, List<Long> wishlistItemIds) {
        lockUser(userId);
        CombinationPreviewResponse plan = previewService.preview(userId, wishlistItemIds);
        List<PlannedItem> items = plan.items().stream().map(PurchaseService::toPlanned).toList();
        Optional<Purchase> same = findSameUnanswered(userId, kind, items);
        if (same.isPresent()) {
            same.get()
                    .goAgain(
                            plan.budget(),
                            plan.paymentAmount(),
                            plan.savedAmount(),
                            items,
                            plan.calculatedAt());
            return new PurchaseResult(PurchaseResponse.from(same.get()), false);
        }
        Purchase created =
                purchaseRepository.save(
                        new Purchase(
                                userId,
                                kind,
                                plan.budget(),
                                plan.paymentAmount(),
                                plan.savedAmount(),
                                items,
                                plan.calculatedAt()));
        purchaseRepository.deleteOldUnanswered(userId, MAX_UNANSWERED);
        return new PurchaseResult(PurchaseResponse.from(created), true);
    }

    /** 최근에 간 순으로 준다. */
    public PurchasesResponse getUnanswered(Long userId) {
        List<PurchaseResponse> purchases =
                purchaseRepository.findUnanswered(userId).stream()
                        .map(PurchaseResponse::from)
                        .toList();
        // 회원을 마지막에 확인하면, 읽는 사이 탈퇴해 빠진 목록을 주지 않는다
        if (!userRepository.existsById(userId)) {
            throw new BusinessException(ErrorCode.UNAUTHORIZED);
        }
        return new PurchasesResponse(purchases);
    }

    /** 답하거나 팝업을 숨긴다. 없는 기록과 남의 기록은 구분하지 않는다. */
    @Transactional
    public PurchaseResponse update(Long userId, Long purchaseId, PurchaseUpdateRequest request) {
        lockUser(userId);
        Purchase purchase =
                purchaseRepository
                        .findOwned(purchaseId, userId)
                        .orElseThrow(() -> new BusinessException(ErrorCode.PURCHASE_NOT_FOUND));
        if (request.answer() == null) {
            purchase.hidePrompt();
        } else {
            answer(purchase, request.answer());
        }
        return PurchaseResponse.from(purchase);
    }

    /** 탈퇴하는 회원의 기록을 모두 지운다. */
    @Transactional
    public void deleteAll(Long userId) {
        purchaseRepository.deleteByUser(userId);
    }

    private void answer(Purchase purchase, PurchaseAnswer answer) {
        boolean isEndingBudget = isEndingBudget(purchase);
        Instant now = clock.instant();
        purchase.answer(answer, now);
        if (isEndingBudget) {
            userService.endBudget(purchase.getUserId());
            purchaseRepository.hideUnansweredPrompts(purchase.getUserId(), purchase.getId(), now);
        }
    }

    // 답을 다시 보냈거나 그때의 예산이 다른 답으로 이미 끝났을 때도 예산을 끝내면, 그 사이 새로 정한 예산이 지워진다
    private boolean isEndingBudget(Purchase purchase) {
        return !purchase.isAnswered()
                && !AnsweredTime.isBudgetEndedSince(
                        purchase.getWentAt(),
                        purchaseRepository.findAnsweredTimes(purchase.getUserId()));
    }

    private Optional<Purchase> findSameUnanswered(
            Long userId, SavedCombinationKind kind, List<PlannedItem> items) {
        Set<Long> ids = items.stream().map(PlannedItem::wishlistItemId).collect(Collectors.toSet());
        return purchaseRepository
                .findSameUnansweredId(userId, kind, ids, ids.size())
                .flatMap(id -> purchaseRepository.findOwned(id, userId));
    }

    // 탈퇴한 뒤에도 Access Token은 만료될 때까지 통과한다
    private void lockUser(Long userId) {
        if (userRepository.findByIdForUpdate(userId).isEmpty()) {
            throw new BusinessException(ErrorCode.UNAUTHORIZED);
        }
    }

    private static PlannedItem toPlanned(CombinationItemResponse item) {
        return new PlannedItem(
                item.wishlistItemId(),
                item.brand(),
                item.name(),
                item.category(),
                item.salePrice(),
                item.couponPrice(),
                item.expectedPrice(),
                item.isMustBuy());
    }
}
