package com.salect.combination.service;

import com.salect.combination.domain.CartDiscount;
import com.salect.combination.domain.CartPrice;
import com.salect.combination.domain.CheaperCombinations;
import com.salect.combination.domain.Combination;
import com.salect.combination.domain.DiscountBreakdown;
import com.salect.combination.domain.SavedCombination;
import com.salect.combination.domain.SavedCombinationKind;
import com.salect.combination.dto.AppliedCartCouponResponse;
import com.salect.combination.dto.CheaperCombinationResponse;
import com.salect.combination.dto.SavedCombinationResponse;
import com.salect.combination.dto.SavedCombinationsResponse;
import com.salect.combination.repository.SavedCombinationRepository;
import com.salect.global.error.BusinessException;
import com.salect.global.error.ErrorCode;
import com.salect.user.repository.UserRepository;
import java.time.Clock;
import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 회원의 조합을 저장하고, 보여 주고, 상품을 바꾸고, 지운다. 금액은 볼 때마다 지금 가격·쿠폰·등급으로 다시 계산한다.
 *
 * <p>쓰기는 모두 회원 행부터 잠가 같은 회원의 저장·상품 삭제·탈퇴를 차례로 처리한다.
 */
@Service
@RequiredArgsConstructor
public class SavedCombinationService {

    private static final int MAX_COMBINATIONS = 10;

    private final UserRepository userRepository;
    private final SavedCombinationRepository savedCombinationRepository;
    private final CombinationInputReader inputReader;
    private final Clock clock;

    /** 종류와 상품이 모두 같은 조합이 있으면 새로 만들지 않고 지금 값으로 바꾼다. */
    @Transactional
    public SavedCombinationResult save(
            Long userId, SavedCombinationKind kind, List<Long> wishlistItemIds) {
        lockUser(userId);
        Instant now = clock.instant();
        CombinationInput input = inputReader.read(userId, now);
        Combination selected = combineSelected(input, wishlistItemIds);
        Map<Long, Integer> expectedPrices = expectedPricesById(selected);
        List<SavedCombination> existing =
                deleteEmpty(savedCombinationRepository.findAllByUser(userId));

        Optional<SavedCombination> same =
                existing.stream()
                        .filter(saved -> saved.isSame(kind, expectedPrices.keySet()))
                        .findFirst();
        if (same.isPresent()) {
            same.get().changeItems(input.budget(), expectedPrices, now);
            return new SavedCombinationResult(toResponse(same.get(), selected, input), false);
        }
        if (existing.size() >= MAX_COMBINATIONS) {
            throw new BusinessException(ErrorCode.SAVED_COMBINATION_LIMIT_EXCEEDED);
        }
        SavedCombination created =
                savedCombinationRepository.save(
                        new SavedCombination(userId, kind, input.budget(), expectedPrices, now));
        return new SavedCombinationResult(toResponse(created, selected, input), true);
    }

    /** 최근에 저장한 순으로 준다. 상품이 하나도 남지 않은 조합은 뺀다. 계산하는 동안 커넥션을 붙잡지 않도록 트랜잭션을 걸지 않는다. */
    public SavedCombinationsResponse getCombinations(Long userId) {
        Instant now = clock.instant();
        // 상품보다 먼저 읽는다. 나중에 읽으면 그 사이 담아 저장한 상품이 지워진 것으로 보인다
        List<SavedCombination> existing = savedCombinationRepository.findAllByUser(userId);
        CombinationInput input = inputReader.read(userId, now);
        CartDiscount discount = input.toCartDiscount();
        CheaperCombinations cheaperCombinations =
                new CheaperCombinations(input.toCombinationItems(input.items()), discount);
        return new SavedCombinationsResponse(
                now,
                MAX_COMBINATIONS,
                existing.stream()
                        .map(
                                saved -> {
                                    Combination current = combineRemaining(saved, input, discount);
                                    return toResponse(
                                            saved,
                                            current,
                                            cheaperCombinations.find(saved, current),
                                            input);
                                })
                        .filter(response -> !response.items().isEmpty())
                        .toList());
    }

    /**
     * 보낸 상품으로 전체를 바꾼다. 더 싼 추천 조합으로 바꾸는 것이면 종류와 저장할 때의 예산을 그대로 둔다. 없는 조합, 남의 조합, 상품이 모두 지워진 조합은 구분하지
     * 않는다.
     */
    @Transactional
    public SavedCombinationResponse changeItems(
            Long userId,
            Long combinationId,
            List<Long> wishlistItemIds,
            boolean isCheaperCombination) {
        lockUser(userId);
        SavedCombination saved =
                savedCombinationRepository
                        .findOwned(combinationId, userId)
                        .orElseThrow(
                                () -> new BusinessException(ErrorCode.SAVED_COMBINATION_NOT_FOUND));
        Instant now = clock.instant();
        CombinationInput input = inputReader.read(userId, now);
        Combination selected = combineSelected(input, wishlistItemIds);
        Map<Long, Integer> expectedPrices = expectedPricesById(selected);
        if (isCheaperCombination) {
            saved.changeToCheaper(expectedPrices, now);
        } else {
            saved.changeItems(input.budget(), expectedPrices, now);
        }
        return toResponse(saved, selected, input);
    }

    /** 없는 조합과 남의 조합은 조용히 건너뛴다. */
    @Transactional
    public void delete(Long userId, Long combinationId) {
        userRepository.findByIdForUpdate(userId);
        savedCombinationRepository.deleteOwned(userId, combinationId);
    }

    /** 탈퇴하는 회원의 조합을 모두 지운다. */
    @Transactional
    public void deleteAll(Long userId) {
        savedCombinationRepository.deleteByUser(userId);
    }

    // 탈퇴한 뒤에도 Access Token은 만료될 때까지 통과한다
    private void lockUser(Long userId) {
        if (userRepository.findByIdForUpdate(userId).isEmpty()) {
            throw new BusinessException(ErrorCode.UNAUTHORIZED);
        }
    }

    // 위시리스트에서 상품을 지우면 DB가 조합의 상품만 지우므로 빈 조합이 남는다
    private List<SavedCombination> deleteEmpty(List<SavedCombination> combinations) {
        Map<Boolean, List<SavedCombination>> byEmpty =
                combinations.stream()
                        .collect(Collectors.partitioningBy(saved -> saved.getItems().isEmpty()));
        savedCombinationRepository.deleteAll(byEmpty.get(true));
        return byEmpty.get(false);
    }

    private static Combination combineSelected(CombinationInput input, List<Long> wishlistItemIds) {
        return Combination.of(
                input.toCombinationItems(input.select(new HashSet<>(wishlistItemIds))),
                input.toCartDiscount());
    }

    private static Combination combineRemaining(
            SavedCombination saved, CombinationInput input, CartDiscount discount) {
        return Combination.of(
                input.toCombinationItems(input.findRemaining(saved.getWishlistItemIds())),
                discount);
    }

    private static Map<Long, Integer> expectedPricesById(Combination combination) {
        List<Integer> expectedPrices = combination.expectedPrices();
        return IntStream.range(0, expectedPrices.size())
                .boxed()
                .collect(
                        Collectors.toMap(
                                i -> combination.items().get(i).id(), expectedPrices::get));
    }

    // 저장하거나 바꿀 때는 회원 행을 잠그고 있어, 오래 걸리는 더 싼 조합은 계산하지 않는다
    private static SavedCombinationResponse toResponse(
            SavedCombination saved, Combination combination, CombinationInput input) {
        return toResponse(saved, combination, Optional.empty(), input);
    }

    private static SavedCombinationResponse toResponse(
            SavedCombination saved,
            Combination combination,
            Optional<Combination> cheaper,
            CombinationInput input) {
        CartPrice price = combination.price();
        DiscountBreakdown discounts = combination.discounts();
        Integer budget = saved.getBudget();
        return new SavedCombinationResponse(
                saved.getId(),
                saved.getKind(),
                saved.getSavedAt(),
                budget,
                price.paymentAmount(),
                price.savedAmount(),
                budget == null ? null : budget - price.paymentAmount(),
                discounts.gradeDiscountAmount(),
                discounts.cartCouponDiscountAmount(),
                saved.getItemCount() > combination.items().size(),
                AppliedCartCouponResponse.from(price.coupon()),
                input.toItemResponses(combination),
                cheaper.map(
                                found ->
                                        CheaperCombinationResponse.of(
                                                found, budget, input.toItemResponses(found)))
                        .orElse(null));
    }
}
