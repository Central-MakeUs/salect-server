package com.salect.combination.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.willAnswer;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mockStatic;

import com.salect.auth.service.SocialAccountService;
import com.salect.combination.domain.CouponSource;
import com.salect.combination.domain.Recommendation;
import com.salect.combination.domain.SavedCombinationKind;
import com.salect.combination.dto.CheaperCombinationResponse;
import com.salect.combination.dto.CombinationItemResponse;
import com.salect.combination.dto.SavedCombinationResponse;
import com.salect.combination.dto.SavedCombinationsResponse;
import com.salect.coupon.service.OwnedCouponService;
import com.salect.event.service.CartCouponService;
import com.salect.global.error.BusinessException;
import com.salect.global.error.ErrorCode;
import com.salect.product.service.ProductService;
import com.salect.support.Concurrently;
import com.salect.support.MutableClock;
import com.salect.support.ServiceDbTest;
import com.salect.terms.service.TermsService;
import com.salect.user.service.UserService;
import com.salect.wishlist.service.WishlistService;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.stream.Stream;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.RepeatedTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.MockedStatic;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

/** 저장한 조합의 금액, 개수 제한, 소유권, 겹친 요청을 실제 PostgreSQL에서 확인한다. */
@ServiceDbTest
@Import({
    SavedCombinationService.class,
    CombinationInputReader.class,
    CartCouponService.class,
    OwnedCouponService.class,
    UserService.class,
    SavedCombinationServiceTest.Services.class
})
class SavedCombinationServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-25T13:00:00Z");
    private static final SavedCombinationKind CUSTOM = SavedCombinationKind.CUSTOM;
    private static final SavedCombinationKind VARIETY = SavedCombinationKind.VARIETY;

    @Autowired private SavedCombinationService service;
    @Autowired private UserService userService;
    @Autowired private MutableClock clock;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private TransactionTemplate transactionTemplate;
    // UserService의 다른 기능에만 쓰인다
    @MockitoBean private SocialAccountService socialAccountService;
    @MockitoBean private TermsService termsService;

    @MockitoSpyBean private WishlistService wishlistService;

    private Long userId;
    private Long otherUserId;

    @BeforeEach
    void setUp() {
        jdbc.update("truncate events restart identity cascade");
        clock.set(NOW);
        userId = createUser(100_000);
        otherUserId = createUser(100_000);
    }

    @Test
    @DisplayName("저장하면 지금 예산과 계산한 금액을 주고, 목록에도 같은 값이 나온다")
    void save_new_returnsAmounts() {
        Long top = addItem(userId, 30_000);
        Long shoes = addItem(userId, 20_000);
        addItem(userId, 70_000);

        SavedCombinationResult result = service.save(userId, VARIETY, List.of(top, shoes));

        SavedCombinationResponse saved = result.combination();
        assertThat(result.isCreated()).isTrue();
        assertThat(saved.id()).isNotNull();
        assertThat(saved.kind()).isEqualTo(VARIETY);
        assertThat(saved.savedAt()).isEqualTo(NOW);
        assertThat(saved.budget()).isEqualTo(100_000);
        assertThat(saved.paymentAmount()).isEqualTo(50_000);
        assertThat(saved.savedAmount()).isZero();
        assertThat(saved.remainingBudget()).isEqualTo(50_000);
        assertThat(saved.isItemRemoved()).isFalse();
        assertThat(saved.cartCoupon()).isNull();
        assertThat(service.getCombinations(userId))
                .usingRecursiveComparison()
                .ignoringFields("combinations.cheaperCombination")
                .isEqualTo(new SavedCombinationsResponse(NOW, 10, List.of(saved)));
    }

    @Test
    @DisplayName("등급 할인과 주문 쿠폰을 나눠 주고 둘의 합은 아낀 금액이며, 상품 쿠폰은 세지 않는다")
    void save_allDiscounts_areSeparated() {
        Long item = addItem(userId, 100_000);
        jdbc.update("update wishlist_items set coupon_price = 90000 where id = ?", item);
        // 9등급은 4%다
        jdbc.update("update users set musinsa_grade = 9 where id = ?", userId);
        addOwnedCoupon(5_000);

        SavedCombinationResponse saved = save(CUSTOM, item);

        assertThat(saved.gradeDiscountAmount()).isEqualTo(3_600);
        assertThat(saved.cartCouponDiscountAmount()).isEqualTo(5_000);
        assertThat(saved.savedAmount()).isEqualTo(8_600);
        assertThat(saved.paymentAmount()).isEqualTo(81_400);
        assertThat(saved.cartCoupon().source()).isEqualTo(CouponSource.OWNED);
    }

    @Test
    @DisplayName("저장한 뒤 가격, 쿠폰, 등급이 바뀌면 목록의 금액도 바뀐다")
    void getCombinations_afterChanges_recalculates() {
        Long item = addItem(userId, 50_000);
        save(CUSTOM, item);

        jdbc.update("update wishlist_items set sale_price = 40000 where id = ?", item);
        assertThat(onlyOne().paymentAmount()).isEqualTo(40_000);

        jdbc.update("update users set musinsa_grade = 9 where id = ?", userId);
        assertThat(onlyOne().paymentAmount()).isEqualTo(38_400);

        addOwnedCoupon(5_000);
        assertThat(onlyOne().paymentAmount()).isEqualTo(33_400);
        assertThat(onlyOne().items())
                .extracting(CombinationItemResponse::expectedPrice)
                .containsExactly(33_400);
    }

    @Test
    @DisplayName("저장할 때의 상품별 추가 할인 예상가를 남긴다")
    void save_keepsExpectedPrices() {
        Long first = addItem(userId, 30_000);
        Long second = addItem(userId, 20_000);
        addOwnedCoupon(5_000);

        save(CUSTOM, first, second);

        assertThat(
                        jdbc.queryForList(
                                "select saved_expected_price from saved_combination_items"
                                        + " order by wishlist_item_id",
                                Integer.class))
                .containsExactly(27_000, 18_000);
    }

    @Test
    @DisplayName("예산이 없어도 저장되고, 나중에 예산을 정하거나 바꿔도 저장한 조합의 예산은 그대로다")
    void save_budget_isKept() {
        jdbc.update("update users set budget = null where id = ?", userId);
        Long item = addItem(userId, 50_000);

        SavedCombinationResponse withoutBudget = save(CUSTOM, item);
        userService.changeBudget(userId, 30_000);
        SavedCombinationResponse withBudget = save(VARIETY, item);
        userService.changeBudget(userId, 90_000);

        assertThat(withoutBudget.budget()).isNull();
        assertThat(withoutBudget.remainingBudget()).isNull();
        assertThat(withBudget.remainingBudget()).isEqualTo(-20_000);
        assertThat(service.getCombinations(userId).combinations())
                .containsExactly(withBudget, withoutBudget);
    }

    @Test
    @DisplayName("같은 번호를 여러 번 보내면 하나로 저장하고 상품은 위시리스트 순서로 준다")
    void save_duplicateIds_countOnce() {
        Long older = addItem(userId, 10_000);
        Long newer = addItem(userId, 20_000);

        SavedCombinationResponse saved = save(CUSTOM, older, newer, older);

        assertThat(idsOf(saved)).containsExactly(newer, older);
        assertThat(saved.isItemRemoved()).isFalse();
        assertThat(onlyOne()).isEqualTo(saved);
    }

    @Test
    @DisplayName("종류와 상품이 같은 조합을 다시 저장하면 새로 만들지 않고 예산, 시각, 예상가만 지금 값으로 바꾼다")
    void save_same_refreshes() {
        Long first = addItem(userId, 30_000);
        Long second = addItem(userId, 20_000);
        SavedCombinationResponse before = save(VARIETY, first, second);
        clock.advance(Duration.ofDays(1));
        userService.changeBudget(userId, 200_000);
        jdbc.update("update wishlist_items set sale_price = 25000 where id = ?", first);

        SavedCombinationResult result = service.save(userId, VARIETY, List.of(second, first));

        SavedCombinationResponse after = result.combination();
        assertThat(result.isCreated()).isFalse();
        assertThat(after.id()).isEqualTo(before.id());
        assertThat(after.budget()).isEqualTo(200_000);
        assertThat(after.savedAt()).isEqualTo(NOW.plus(Duration.ofDays(1)));
        assertSameExceptCheaper(onlyOne(), after);
        assertThat(
                        jdbc.queryForList(
                                "select saved_expected_price from saved_combination_items"
                                        + " order by wishlist_item_id",
                                Integer.class))
                .containsExactly(25_000, 20_000);
    }

    @Test
    @DisplayName("종류나 상품이 다르면 따로 저장하고, 최근에 저장한 순으로 준다")
    void save_different_keepsBoth() {
        Long first = addItem(userId, 30_000);
        Long second = addItem(userId, 20_000);
        Long variety = save(VARIETY, first, second).id();
        Long custom = save(CUSTOM, first, second).id();
        clock.advance(Duration.ofMinutes(1));
        Long single = save(VARIETY, first).id();

        assertThat(savedIds()).containsExactly(single, custom, variety);

        clock.advance(Duration.ofMinutes(1));
        save(VARIETY, first, second);
        assertThat(savedIds()).containsExactly(variety, single, custom);
    }

    @Test
    @DisplayName("10개까지 저장되고 11번째는 B002지만, 이미 있는 조합은 다시 저장된다")
    void save_overLimit_isRejected() {
        List<Long> items = addItems(11);
        for (Long item : items.subList(0, 10)) {
            save(CUSTOM, item);
        }

        assertErrorCode(
                () -> save(CUSTOM, items.get(10)), ErrorCode.SAVED_COMBINATION_LIMIT_EXCEEDED);
        assertThat(service.save(userId, CUSTOM, List.of(items.get(0))).isCreated()).isFalse();
        assertThat(service.getCombinations(userId).combinations()).hasSize(10);
    }

    @RepeatedTest(5)
    @DisplayName("9개일 때 서로 다른 조합을 동시에 저장해도 하나만 성공하고 나머지는 B002다")
    void save_concurrentlyAtLimit_neverExceeds() throws Exception {
        List<Long> items = addItems(12);
        for (Long item : items.subList(0, 9)) {
            save(CUSTOM, item);
        }

        List<Object> results =
                Concurrently.run(
                        () -> save(CUSTOM, items.get(9)),
                        () -> save(CUSTOM, items.get(10)),
                        () -> save(CUSTOM, items.get(11)));

        assertThat(results).filteredOn(SavedCombinationResponse.class::isInstance).hasSize(1);
        assertThat(results)
                .filteredOn(BusinessException.class::isInstance)
                .extracting(result -> ((BusinessException) result).getErrorCode())
                .containsExactly(
                        ErrorCode.SAVED_COMBINATION_LIMIT_EXCEEDED,
                        ErrorCode.SAVED_COMBINATION_LIMIT_EXCEEDED);
        assertThat(count("saved_combinations")).isEqualTo(10);
    }

    @RepeatedTest(5)
    @DisplayName("같은 조합을 동시에 두 번 저장해도 하나만 남고, 하나만 새로 만든 것으로 준다")
    void save_sameConcurrently_keepsOne() throws Exception {
        List<Long> items = addItems(2);

        List<Object> results =
                Concurrently.run(
                        () -> service.save(userId, VARIETY, items),
                        () -> service.save(userId, VARIETY, items));

        assertThat(results)
                .extracting(result -> ((SavedCombinationResult) result).isCreated())
                .containsExactlyInAnyOrder(true, false);
        assertThat(count("saved_combinations")).isEqualTo(1);
        assertThat(count("saved_combination_items")).isEqualTo(2);
    }

    @Test
    @DisplayName("상품을 지우는 중에 저장하면 기다렸다가 W001로 끝나고 아무것도 저장하지 않는다")
    void save_duringItemDeletion_isNotFound() throws Exception {
        List<Long> items = addItems(2);

        Object result =
                runBeforeCommitOf(
                        () -> deleteItems(items.get(0)), () -> service.save(userId, CUSTOM, items));

        assertThat(result)
                .isInstanceOfSatisfying(
                        BusinessException.class,
                        e ->
                                assertThat(e.getErrorCode())
                                        .isEqualTo(ErrorCode.WISHLIST_ITEM_NOT_FOUND));
        assertThat(count("saved_combinations")).isZero();
    }

    @Test
    @DisplayName("저장하는 중에 상품을 지우면 저장이 끝난 뒤에 지워지고 조합에서도 빠진다")
    void deleteItem_duringSave_waitsAndRemoves() throws Exception {
        List<Long> items = addItems(2);

        Object result =
                runBeforeCommitOf(
                        () -> service.save(userId, CUSTOM, items), () -> deleteItems(items.get(0)));

        assertThat(result).isEqualTo("done");
        assertThat(idsOf(onlyOne())).containsExactly(items.get(1));
        assertThat(onlyOne().isItemRemoved()).isTrue();
    }

    @Test
    @DisplayName("목록을 읽는 사이 지워진 상품은 빼고, 상품이 하나도 남지 않은 조합도 뺀다")
    void getCombinations_itemDeletedWhileReading_isSkipped() {
        List<Long> items = addItems(2);
        save(CUSTOM, items.get(0));
        save(CUSTOM, items.get(0), items.get(1));
        // 조합을 읽은 뒤 위시리스트를 읽기 직전에, 다른 커넥션에서 상품이 지워진 상황을 만든다
        willAnswer(
                        invocation -> {
                            CompletableFuture.runAsync(
                                            () ->
                                                    jdbc.update(
                                                            "delete from wishlist_items where id = ?",
                                                            items.get(0)))
                                    .get(10, TimeUnit.SECONDS);
                            return invocation.callRealMethod();
                        })
                .given(wishlistService)
                .getItems(userId);

        SavedCombinationResponse remaining = onlyOne();

        assertThat(idsOf(remaining)).containsExactly(items.get(1));
        assertThat(remaining.isItemRemoved()).isTrue();
    }

    @Test
    @DisplayName("상품 일부를 지우면 빠지고 isItemRemoved가 true이며, 같은 조합을 다시 저장하면 false로 돌아간다")
    void getCombinations_itemDeleted_isMarked() {
        List<Long> items = addItems(2);
        save(CUSTOM, items.get(0), items.get(1));

        deleteItems(items.get(0));

        assertThat(idsOf(onlyOne())).containsExactly(items.get(1));
        assertThat(onlyOne().isItemRemoved()).isTrue();
        assertThat(onlyOne().paymentAmount()).isEqualTo(10_000);
        assertThat(save(CUSTOM, items.get(1)).isItemRemoved()).isFalse();
        assertThat(onlyOne().isItemRemoved()).isFalse();
    }

    @Test
    @DisplayName("상품이 모두 지워진 조합은 목록과 개수에서 빠지고 다음 저장 때 지워진다")
    void save_afterAllItemsDeleted_removesEmpty() {
        List<Long> items = addItems(12);
        for (Long item : items.subList(0, 10)) {
            save(CUSTOM, item);
        }
        deleteItems(items.get(0));
        assertThat(service.getCombinations(userId).combinations()).hasSize(9);

        save(CUSTOM, items.get(10));

        assertThat(service.getCombinations(userId).combinations()).hasSize(10);
        assertThat(count("saved_combinations")).isEqualTo(10);
        assertErrorCode(
                () -> save(CUSTOM, items.get(11)), ErrorCode.SAVED_COMBINATION_LIMIT_EXCEEDED);
    }

    @Test
    @DisplayName("다른 상품으로 바꾸면 CUSTOM이 되고 예산, 시각, 금액이 지금 값이 된다")
    void changeItems_differentItems_becomesCustom() {
        List<Long> items = addItems(3);
        Long id = save(VARIETY, items.get(0), items.get(1)).id();
        clock.advance(Duration.ofDays(1));
        userService.changeBudget(userId, 50_000);

        SavedCombinationResponse changed =
                service.changeItems(userId, id, List.of(items.get(1), items.get(2)), false);

        assertThat(changed.id()).isEqualTo(id);
        assertThat(changed.kind()).isEqualTo(CUSTOM);
        assertThat(changed.budget()).isEqualTo(50_000);
        assertThat(changed.savedAt()).isEqualTo(NOW.plus(Duration.ofDays(1)));
        assertThat(changed.remainingBudget()).isEqualTo(30_000);
        assertThat(idsOf(changed)).containsExactlyInAnyOrder(items.get(1), items.get(2));
        assertThat(onlyOne()).isEqualTo(changed);
    }

    @Test
    @DisplayName("같은 상품으로 바꾸면 종류가 그대로고, 지워진 상품이 있던 표시는 사라진다")
    void changeItems_sameItems_keepsKind() {
        List<Long> items = addItems(3);
        Long id = save(VARIETY, items.get(0), items.get(1), items.get(2)).id();
        deleteItems(items.get(0));

        SavedCombinationResponse changed =
                service.changeItems(
                        userId, id, List.of(items.get(2), items.get(1), items.get(2)), false);

        assertThat(changed.kind()).isEqualTo(VARIETY);
        assertThat(changed.isItemRemoved()).isFalse();
        assertSameExceptCheaper(onlyOne(), changed);
    }

    @ParameterizedTest
    @EnumSource(names = {"MAX_DISCOUNT", "MAX_COUNT", "VARIETY"})
    @DisplayName("저장한 뒤 다른 상품이 싸지면 저장할 때의 예산으로 고른 더 싼 조합을 주고, 그 상품으로 바꾸면 종류와 예산이 그대로며 다시 조회하면 없다")
    void getCombinations_cheaper_isGivenUntilChanged(SavedCombinationKind kind) {
        Long saved = addItem(userId, 60_000);
        Long other = addItem(userId, 70_000);
        Long id = save(kind, saved).id();
        assertThat(onlyOne().cheaperCombination()).isNull();
        clock.advance(Duration.ofDays(1));
        jdbc.update("update wishlist_items set sale_price = 61000 where id = ?", saved);
        // 지금 예산으로는 둘 다 담을 수 없다
        userService.changeBudget(userId, 10_000);
        jdbc.update("update wishlist_items set sale_price = 50000 where id = ?", other);

        // 100,000원으로는 하나만 담을 수 있다
        CheaperCombinationResponse cheaper = onlyOne().cheaperCombination();

        assertThat(cheaper.paymentAmount()).isEqualTo(50_000);
        assertThat(cheaper.remainingBudget()).isEqualTo(50_000);
        assertThat(cheaper.items())
                .extracting(CombinationItemResponse::wishlistItemId)
                .containsExactly(other);

        SavedCombinationResponse changed = service.changeItems(userId, id, List.of(other), true);

        assertThat(changed.kind()).isEqualTo(kind);
        assertThat(changed.budget()).isEqualTo(100_000);
        assertThat(changed.remainingBudget()).isEqualTo(50_000);
        assertThat(changed.savedAt()).isEqualTo(NOW.plus(Duration.ofDays(1)));
        assertThat(changed.cheaperCombination()).isNull();
        assertThat(onlyOne()).isEqualTo(changed);
    }

    @ParameterizedTest
    @EnumSource(names = {"MAX_DISCOUNT", "MAX_COUNT", "VARIETY"})
    @DisplayName("저장한 상품의 가격이 그대로면 더 싼 상품을 담아도 주지 않고, 바뀌면 다시 저장할 때까지 준다")
    void getCombinations_cheaper_needsChangedPrice(SavedCombinationKind kind) {
        Long saved = addItem(userId, 60_000);
        Long id = save(kind, saved).id();
        Long cheaper = addItem(userId, 50_000);
        assertThat(onlyOne().cheaperCombination()).isNull();

        jdbc.update("update wishlist_items set sale_price = 59000 where id = ?", saved);
        assertThat(onlyOne().cheaperCombination().items())
                .extracting(CombinationItemResponse::wishlistItemId)
                .containsExactly(cheaper);

        // 지금 값으로 다시 저장하면 그 값이 기준이 된다
        assertThat(save(kind, saved).id()).isEqualTo(id);
        assertThat(onlyOne().cheaperCombination()).isNull();
    }

    @Test
    @DisplayName("쿠폰 할인이 나누어떨어지지 않아도 고정 표시만 바꾼 것은 바뀐 것으로 보지 않는다")
    void getCombinations_onlyMustBuyChanged_isEmpty() {
        Long first = addItem(userId, 50_000);
        Long second = addItem(userId, 50_000);
        jdbc.update("update wishlist_items set category = 'PANTS' where id = ?", second);
        addOwnedCoupon(5_001);
        save(VARIETY, first, second);
        addItem(userId, 30_000);
        Long cheapPants = addItem(userId, 30_000);
        jdbc.update("update wishlist_items set category = 'PANTS' where id = ?", cheapPants);
        assertThat(onlyOne().cheaperCombination()).isNull();

        // 고정한 상품이 앞으로 와서 남는 1원을 빼는 상품이 달라진다
        for (Long pinned : List.of(first, second)) {
            jdbc.update("update wishlist_items set is_must_buy = (id = ?)", pinned);
            assertThat(onlyOne().cheaperCombination()).as("고정 %d", pinned).isNull();
        }
    }

    @Test
    @DisplayName("상품 가격이 그대로여도 등급이나 적용되는 쿠폰이 바뀌면 바뀐 것으로 본다")
    void getCombinations_gradeOrCouponChanged_isGiven() {
        Long item = addItem(userId, 60_000);
        addItem(userId, 50_000);
        save(VARIETY, item);
        assertThat(onlyOne().cheaperCombination()).isNull();

        jdbc.update("update users set musinsa_grade = 5 where id = ?", userId);
        assertThat(onlyOne().cheaperCombination()).isNotNull();

        save(VARIETY, item);
        assertThat(onlyOne().cheaperCombination()).isNull();
        addOwnedCoupon(5_000);
        assertThat(onlyOne().cheaperCombination()).isNotNull();
    }

    @Test
    @DisplayName("더 싼 조합으로 바꾼다고 같은 상품을 보내도 저장할 때의 예산을 그대로 둔다")
    void changeItems_cheaperWithSameItems_keepsBudget() {
        Long item = addItem(userId, 60_000);
        Long id = save(VARIETY, item).id();
        userService.changeBudget(userId, 200_000);

        SavedCombinationResponse changed = service.changeItems(userId, id, List.of(item), true);

        assertThat(changed.kind()).isEqualTo(VARIETY);
        assertThat(changed.budget()).isEqualTo(100_000);
        assertThat(changed.remainingBudget()).isEqualTo(40_000);
    }

    @Test
    @DisplayName("상품이 지워진 조합은 남은 상품의 금액과 수로 비교한다")
    void getCombinations_itemDeleted_comparesRemaining() {
        Long deleted = addItem(userId, 45_000);
        Long remaining = addItem(userId, 50_000);
        SavedCombinationKind maxCount = SavedCombinationKind.MAX_COUNT;
        save(maxCount, deleted, remaining);
        deleteItems(deleted);

        Long moreExpensive = addItem(userId, 60_000);
        assertThat(onlyOne().cheaperCombination()).isNull();

        // 저장한 상품은 둘이었지만 남은 것은 하나라, 하나만 담은 조합도 비교한다
        jdbc.update("update wishlist_items set sale_price = 95000 where id = ?", remaining);
        SavedCombinationResponse combination = onlyOne();
        assertThat(combination.paymentAmount()).isEqualTo(95_000);
        assertThat(combination.cheaperCombination().items())
                .extracting(CombinationItemResponse::wishlistItemId)
                .containsExactly(moreExpensive);
    }

    @Test
    @DisplayName("상품을 지워 남은 상품의 쿠폰 몫이 달라지면, 가격과 쿠폰이 그대로여도 바뀐 것으로 보고 더 싼 조합을 준다")
    void getCombinations_couponShareChangedByDeletion_isGiven() {
        Long deleted = addItem(userId, 30_000);
        Long remaining = addItem(userId, 20_000);
        addOwnedCoupon(5_000);
        SavedCombinationResponse saved = save(VARIETY, deleted, remaining);
        assertThat(saved.items())
                .extracting(CombinationItemResponse::expectedPrice)
                .containsExactlyInAnyOrder(27_000, 18_000);
        Long cheaper = addItem(userId, 10_000);
        assertThat(onlyOne().cheaperCombination()).isNull();

        deleteItems(deleted);

        SavedCombinationResponse combination = onlyOne();
        assertThat(combination.paymentAmount()).isEqualTo(15_000);
        assertThat(combination.cheaperCombination().items())
                .extracting(CombinationItemResponse::wishlistItemId)
                .containsExactly(cheaper);
    }

    @Test
    @DisplayName("쿠폰이 없으면 상품을 지워도 남은 상품의 예상가가 그대로라 더 싼 조합을 주지 않는다")
    void getCombinations_deletedWithoutCoupon_isEmpty() {
        Long deleted = addItem(userId, 30_000);
        Long remaining = addItem(userId, 20_000);
        save(VARIETY, deleted, remaining);
        addItem(userId, 10_000);

        deleteItems(deleted);

        assertThat(onlyOne().cheaperCombination()).isNull();
    }

    @Test
    @DisplayName("다시 저장할 때 더 싼 조합이 있어도 저장한 응답에는 주지 않는다")
    void save_withCheaper_isNull() {
        Long item = addItem(userId, 60_000);
        addItem(userId, 50_000);
        save(VARIETY, item);
        jdbc.update("update wishlist_items set sale_price = 61000 where id = ?", item);
        assertThat(onlyOne().cheaperCombination()).isNotNull();

        assertThat(save(VARIETY, item).cheaperCombination()).isNull();
    }

    @Test
    @DisplayName("더 싼 조합을 계산하는 동안 트랜잭션을 열어 두지 않는다")
    void getCombinations_calculatesOutsideTransaction() {
        Long item = addItem(userId, 60_000);
        addItem(userId, 50_000);
        save(VARIETY, item);
        jdbc.update("update wishlist_items set sale_price = 61000 where id = ?", item);
        List<Boolean> isInTransaction = new ArrayList<>();

        try (MockedStatic<Recommendation> recommendation =
                mockStatic(Recommendation.class, CALLS_REAL_METHODS)) {
            recommendation
                    .when(() -> Recommendation.of(any(), any(), any()))
                    .thenAnswer(
                            invocation -> {
                                isInTransaction.add(
                                        TransactionSynchronizationManager
                                                .isActualTransactionActive());
                                return invocation.callRealMethod();
                            });
            assertThat(onlyOne().cheaperCombination()).isNotNull();
        }

        assertThat(isInTransaction).containsExactly(false);
    }

    @Test
    @DisplayName("없는 조합, 남의 조합, 상품이 모두 빠진 조합의 상품을 바꾸면 B001이다")
    void changeItems_notOwned_isNotFound() {
        List<Long> items = addItems(2);
        Long others =
                service.save(otherUserId, CUSTOM, List.of(addItem(otherUserId, 10_000)))
                        .combination()
                        .id();
        Long empty = save(CUSTOM, items.get(0)).id();
        deleteItems(items.get(0));

        for (Long id : List.of(others, empty, 999L)) {
            assertErrorCode(
                    () -> service.changeItems(userId, id, List.of(items.get(1)), false),
                    ErrorCode.SAVED_COMBINATION_NOT_FOUND);
        }
        assertThat(service.getCombinations(otherUserId).combinations()).hasSize(1);
    }

    @Test
    @DisplayName("남의 상품이나 지운 상품이 섞이면 W001이고 저장한 것도 바뀌지 않는다")
    void saveOrChange_notOwnedItem_changesNothing() {
        List<Long> items = addItems(2);
        Long others = addItem(otherUserId, 10_000);
        SavedCombinationResponse saved = save(CUSTOM, items.get(0));
        deleteItems(items.get(1));

        for (Long id : List.of(others, items.get(1), 999L)) {
            assertErrorCode(
                    () -> save(CUSTOM, items.get(0), id), ErrorCode.WISHLIST_ITEM_NOT_FOUND);
            assertErrorCode(
                    () -> service.changeItems(userId, saved.id(), List.of(items.get(0), id), false),
                    ErrorCode.WISHLIST_ITEM_NOT_FOUND);
        }
        assertThat(service.getCombinations(userId).combinations()).containsExactly(saved);
    }

    @Test
    @DisplayName("내 조합만 지우고, 없는 조합과 남의 조합은 조용히 건너뛴다")
    void delete_ownedOnly() {
        List<Long> items = addItems(2);
        Long mine = save(CUSTOM, items.get(0)).id();
        Long kept = save(CUSTOM, items.get(1)).id();
        Long others =
                service.save(otherUserId, CUSTOM, List.of(addItem(otherUserId, 10_000)))
                        .combination()
                        .id();

        service.delete(userId, mine);
        service.delete(userId, mine);
        service.delete(userId, others);

        assertThat(savedIds()).containsExactly(kept);
        assertThat(service.getCombinations(otherUserId).combinations())
                .extracting(SavedCombinationResponse::id)
                .containsExactly(others);
        assertThat(count("saved_combination_items")).isEqualTo(2);
        assertThat(count("wishlist_items")).isEqualTo(3);
    }

    @Test
    @DisplayName("회원의 조합을 모두 지우면 다른 회원의 조합과 위시리스트 상품은 남는다")
    void deleteAll_ownedOnly() {
        List<Long> items = addItems(2);
        save(CUSTOM, items.get(0));
        save(CUSTOM, items.get(1));
        service.save(otherUserId, CUSTOM, List.of(addItem(otherUserId, 10_000)));

        service.deleteAll(userId);

        assertThat(jdbc.queryForList("select user_id from saved_combinations", Long.class))
                .containsExactly(otherUserId);
        assertThat(count("wishlist_items")).isEqualTo(3);
    }

    @Test
    @DisplayName("탈퇴한 회원의 저장, 목록, 상품 바꾸기는 A001이다")
    void withdrawnUser_isUnauthorized() {
        assertErrorCode(() -> service.save(999L, CUSTOM, List.of(1L)), ErrorCode.UNAUTHORIZED);
        assertErrorCode(() -> service.getCombinations(999L), ErrorCode.UNAUTHORIZED);
        assertErrorCode(
                () -> service.changeItems(999L, 1L, List.of(1L), false), ErrorCode.UNAUTHORIZED);
    }

    private SavedCombinationResponse save(SavedCombinationKind kind, Long... itemIds) {
        return service.save(userId, kind, List.of(itemIds)).combination();
    }

    private SavedCombinationResponse onlyOne() {
        List<SavedCombinationResponse> combinations =
                service.getCombinations(userId).combinations();
        assertThat(combinations).hasSize(1);
        return combinations.getFirst();
    }

    /** 더 싼 조합은 목록에서만 계산하므로 저장하거나 바꾼 응답과 다를 수 있다. */
    private static void assertSameExceptCheaper(
            SavedCombinationResponse actual, SavedCombinationResponse expected) {
        assertThat(actual)
                .usingRecursiveComparison()
                .ignoringFields("cheaperCombination")
                .isEqualTo(expected);
    }

    private List<Long> savedIds() {
        return service.getCombinations(userId).combinations().stream()
                .map(SavedCombinationResponse::id)
                .toList();
    }

    private static List<Long> idsOf(SavedCombinationResponse combination) {
        return combination.items().stream().map(CombinationItemResponse::wishlistItemId).toList();
    }

    private Object deleteItems(Long... itemIds) {
        wishlistService.delete(userId, List.of(itemIds));
        return "done";
    }

    /** first를 처리한 트랜잭션을 열어 둔 채 다른 스레드로 second를 시작하고, 막힌 것을 확인한 뒤 커밋한다. */
    private Object runBeforeCommitOf(Callable<Object> first, Callable<Object> second)
            throws Exception {
        CompletableFuture<Object> other =
                transactionTemplate.execute(
                        status -> {
                            call(first);
                            CompletableFuture<Object> started =
                                    CompletableFuture.supplyAsync(() -> call(second));
                            assertThatThrownBy(() -> started.get(500, TimeUnit.MILLISECONDS))
                                    .as("앞선 트랜잭션이 끝날 때까지 기다려야 한다")
                                    .isInstanceOf(TimeoutException.class);
                            return started;
                        });
        return other.get(10, TimeUnit.SECONDS);
    }

    private static Object call(Callable<Object> request) {
        try {
            return request.call();
        } catch (Exception e) {
            return e;
        }
    }

    private static void assertErrorCode(ThrowingCallable request, ErrorCode expected) {
        assertThatThrownBy(request)
                .isInstanceOfSatisfying(
                        BusinessException.class,
                        e -> assertThat(e.getErrorCode()).isEqualTo(expected));
    }

    private Integer count(String table) {
        return jdbc.queryForObject("select count(*) from " + table, Integer.class);
    }

    private Long createUser(Integer budget) {
        return jdbc.queryForObject(
                "insert into users (budget, created_at, updated_at)"
                        + " values (?, now(), now()) returning id",
                Long.class,
                budget);
    }

    @Test
    @DisplayName("저장한 뒤 다른 회원이 본 가격으로 바뀌면 목록과 상품 변경이 모두 그 가격으로 계산한다")
    void getCombinations_priceChangedByOther_usesLatestPrice() {
        Long item = addItem(userId, 159_000);
        Long combinationId = service.save(userId, CUSTOM, List.of(item)).combination().id();
        jdbc.update(
                "insert into product_prices (product_id, sale_price, priced_at, changed_at)"
                        + " select product_id, 139000, priced_at + interval '1 second',"
                        + " priced_at + interval '1 second' from wishlist_items where id = ?",
                item);

        assertThat(service.getCombinations(userId).combinations())
                .extracting(SavedCombinationResponse::paymentAmount)
                .containsExactly(139_000L);
        assertThat(service.changeItems(userId, combinationId, List.of(item), false).paymentAmount())
                .isEqualTo(139_000);
    }

    private List<Long> addItems(int count) {
        return Stream.generate(() -> addItem(userId, 10_000)).limit(count).toList();
    }

    private Long addItem(Long ownerId, int salePrice) {
        Long productId =
                jdbc.queryForObject(
                        "insert into products (brand, name, created_at, updated_at)"
                                + " values ('브랜드', gen_random_uuid()::text, now(), now()) returning id",
                        Long.class);
        return jdbc.queryForObject(
                "insert into wishlist_items (user_id, product_id, category, sale_price, priced_at,"
                        + " added_at, is_must_buy, created_at, updated_at)"
                        + " values (?, ?, 'TOP', ?, now(), now(), false, now(), now()) returning id",
                Long.class,
                ownerId,
                productId,
                salePrice);
    }

    private void addOwnedCoupon(int discountAmount) {
        jdbc.update(
                "insert into owned_coupons (user_id, name, discount_amount, valid_until,"
                        + " created_at, updated_at)"
                        + " values (?, '생일 할인', ?, '2026-12-31', now(), now())",
                userId,
                discountAmount);
    }

    @ComponentScan(basePackageClasses = {WishlistService.class, ProductService.class})
    static class Services {}
}
