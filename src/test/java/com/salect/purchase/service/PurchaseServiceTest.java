package com.salect.purchase.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.salect.auth.service.SocialAccountService;
import com.salect.combination.domain.SavedCombinationKind;
import com.salect.combination.dto.CombinationPreviewResponse;
import com.salect.combination.service.CombinationPreviewService;
import com.salect.coupon.service.OwnedCouponService;
import com.salect.event.service.CartCouponService;
import com.salect.global.error.BusinessException;
import com.salect.global.error.ErrorCode;
import com.salect.product.service.ProductService;
import com.salect.purchase.domain.PurchaseAnswer;
import com.salect.purchase.dto.PurchaseItemResponse;
import com.salect.purchase.dto.PurchaseResponse;
import com.salect.purchase.dto.PurchaseUpdateRequest;
import com.salect.support.Concurrently;
import com.salect.support.MutableClock;
import com.salect.support.ServiceDbTest;
import com.salect.terms.service.TermsService;
import com.salect.user.service.UserService;
import com.salect.wishlist.service.WishlistService;
import java.time.Duration;
import java.time.Instant;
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
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.validation.autoconfigure.ValidationAutoConfiguration;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.support.TransactionTemplate;

/** 구매 기록에 남는 값, 답과 예산, 소유권, 개수 제한, 겹친 요청을 실제 PostgreSQL에서 확인한다. */
@ServiceDbTest
@Import({
    CartCouponService.class,
    OwnedCouponService.class,
    UserService.class,
    PurchaseServiceTest.Services.class
})
class PurchaseServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-31T03:00:00Z");
    private static final SavedCombinationKind CUSTOM = SavedCombinationKind.CUSTOM;
    private static final SavedCombinationKind VARIETY = SavedCombinationKind.VARIETY;

    @Autowired private PurchaseService service;
    @Autowired private CombinationPreviewService previewService;
    @Autowired private UserService userService;
    @Autowired private WishlistService wishlistService;
    @Autowired private MutableClock clock;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private TransactionTemplate transactionTemplate;
    // UserService의 다른 기능에만 쓰인다
    @MockitoBean private SocialAccountService socialAccountService;
    @MockitoBean private TermsService termsService;

    private Long userId;
    private Long otherUserId;

    @BeforeEach
    void setUp() {
        clock.set(NOW);
        userId = createUser();
        otherUserId = createUser();
    }

    @Test
    @DisplayName("지금 예산과 가격으로 계산한 금액과 상품을 남기고, 같은 상품의 금액 계산과 값이 같으며, 목록에도 같은 값이 나온다")
    void save_new_keepsCalculatedValues() {
        Long first = addItem(userId, 100_000);
        Long second = addItem(userId, 33_333);
        jdbc.update("update wishlist_items set coupon_price = 90000 where id = ?", first);
        jdbc.update("update wishlist_items set is_must_buy = true where id = ?", second);
        jdbc.update("update users set musinsa_grade = 9 where id = ?", userId);
        addOwnedCoupon(5_000);
        CombinationPreviewResponse expected =
                previewService.preview(userId, List.of(first, second));

        PurchaseResult result = service.save(userId, VARIETY, List.of(first, second, first));

        PurchaseResponse saved = result.purchase();
        assertThat(result.isCreated()).isTrue();
        assertThat(saved.id()).isNotNull();
        assertThat(saved.kind()).isEqualTo(VARIETY);
        assertThat(saved.budget()).isEqualTo(100_000);
        assertThat(saved.paymentAmount()).isEqualTo(expected.paymentAmount()).isPositive();
        assertThat(saved.savedAmount()).isEqualTo(expected.savedAmount()).isPositive();
        assertThat(saved.wentAt()).isEqualTo(NOW);
        assertThat(saved.answer()).isNull();
        assertThat(saved.answeredAt()).isNull();
        assertThat(saved.isPromptHidden()).isFalse();
        assertThat(saved.items()).usingRecursiveComparison().isEqualTo(expected.items());
        assertThat(saved.items()).hasSize(2);
        assertThat(unanswered()).containsExactly(saved);
    }

    @Test
    @DisplayName("예산이 없어도 기록되고, 기록해도 위시리스트와 예산은 바뀌지 않는다")
    void save_withoutBudget_keepsNull() {
        userService.endBudget(userId);
        Long item = addItem(userId, 10_000);

        assertThat(save(CUSTOM, item).budget()).isNull();
        assertThat(userService.getBudget(userId)).isNull();
        assertThat(count("wishlist_items")).isEqualTo(1);
    }

    @Test
    @DisplayName("기록한 뒤 가격, 이름, 등급, 예산이 바뀌거나 위시리스트에서 지워도 값은 그대로고, 지운 상품의 번호만 null이다")
    void getUnanswered_afterChanges_keepsValues() {
        Long first = addItem(userId, 30_000);
        Long second = addItem(userId, 20_000);
        PurchaseResponse saved = save(CUSTOM, first, second);

        jdbc.update("update wishlist_items set sale_price = 1000, custom_name = '바뀐 이름'");
        jdbc.update("update users set musinsa_grade = 9");
        userService.changeBudget(userId, 50_000);
        assertThat(unanswered()).containsExactly(saved);

        wishlistService.delete(userId, List.of(first));
        assertThat(unanswered().getFirst())
                .usingRecursiveComparison()
                .ignoringFields("items.wishlistItemId")
                .isEqualTo(saved);
        assertThat(idsOf(unanswered().getFirst())).containsExactly(second, null);
    }

    @Test
    @DisplayName("같은 종류와 상품으로 다시 가면 새로 만들지 않고 지금 값으로 바꾸며, 다시 묻는다")
    void save_same_refreshesAndAsksAgain() {
        Long first = addItem(userId, 30_000);
        Long second = addItem(userId, 20_000);
        Long id = save(VARIETY, first, second).id();
        hidePrompt(id);
        clock.advance(Duration.ofDays(1));
        userService.changeBudget(userId, 200_000);
        jdbc.update("update wishlist_items set sale_price = 25000 where id = ?", first);
        // 위시리스트의 순서도 바뀐다
        jdbc.update("update wishlist_items set is_must_buy = true where id = ?", first);

        PurchaseResult result = service.save(userId, VARIETY, List.of(second, first));

        PurchaseResponse after = result.purchase();
        assertThat(result.isCreated()).isFalse();
        assertThat(after.id()).isEqualTo(id);
        assertThat(after.budget()).isEqualTo(200_000);
        assertThat(after.paymentAmount()).isEqualTo(45_000);
        assertThat(after.wentAt()).isEqualTo(NOW.plus(Duration.ofDays(1)));
        assertThat(after.isPromptHidden()).isFalse();
        assertThat(idsOf(after)).containsExactly(first, second);
        assertThat(after.items())
                .extracting(PurchaseItemResponse::expectedPrice)
                .containsExactly(25_000, 20_000);
        assertThat(unanswered()).containsExactly(after);
        assertThat(count("purchase_items")).isEqualTo(2);
    }

    @Test
    @DisplayName("종류나 상품이 하나라도 다르거나 이미 답한 기록이면 새로 만든다")
    void save_notSame_createsNew() {
        Long first = addItem(userId, 30_000);
        Long second = addItem(userId, 20_000);
        Long third = addItem(userId, 10_000);
        save(VARIETY, first, second);

        assertThat(service.save(userId, CUSTOM, List.of(first, second)).isCreated()).isTrue();
        assertThat(service.save(userId, VARIETY, List.of(first)).isCreated()).isTrue();
        assertThat(service.save(userId, VARIETY, List.of(first, third)).isCreated()).isTrue();
        assertThat(service.save(userId, VARIETY, List.of(first, second, third)).isCreated())
                .isTrue();

        PurchaseResponse answered = save(VARIETY, first, second);
        answer(answered.id(), PurchaseAnswer.AS_PLANNED);
        assertThat(service.save(userId, VARIETY, List.of(first, second)).isCreated()).isTrue();
    }

    @Test
    @DisplayName("상품이 지워진 기록은 남은 상품만으로 다시 가도 같은 기록으로 보지 않는다")
    void save_remainingItemsOnly_createsNew() {
        List<Long> items = addItems(2);
        service.save(userId, CUSTOM, items);
        wishlistService.delete(userId, List.of(items.get(1)));

        assertThat(service.save(userId, CUSTOM, List.of(items.get(0))).isCreated()).isTrue();
        assertThat(count("purchases")).isEqualTo(2);
    }

    @Test
    @DisplayName("답하지 않은 기록만 최근에 간 순으로 준다")
    void getUnanswered_ordersByWentAt() {
        List<Long> items = addItems(3);
        Long first = save(CUSTOM, items.get(0)).id();
        Long second = save(CUSTOM, items.get(1)).id();
        clock.advance(Duration.ofMinutes(1));
        Long third = save(CUSTOM, items.get(2)).id();
        assertThat(unansweredIds()).containsExactly(third, second, first);

        clock.advance(Duration.ofMinutes(1));
        save(CUSTOM, items.get(0));
        assertThat(unansweredIds()).containsExactly(first, third, second);

        answer(third, PurchaseAnswer.DIFFERENT);
        assertThat(unansweredIds()).containsExactly(first, second);
    }

    @ParameterizedTest
    @EnumSource(PurchaseAnswer.class)
    @DisplayName("처음 답하면 답과 시각을 남기고 예산을 끝내며, 내 다른 미응답 기록만 더 묻지 않는다")
    void answer_first_endsBudgetAndHidesOthers(PurchaseAnswer answer) {
        List<Long> items = addItems(2);
        Long answered = save(CUSTOM, items.get(0)).id();
        Long other = save(CUSTOM, items.get(1)).id();
        service.save(otherUserId, CUSTOM, List.of(addItem(otherUserId, 10_000)));
        clock.advance(Duration.ofHours(1));

        PurchaseResponse response = answer(answered, answer);

        assertThat(response.answer()).isEqualTo(answer);
        assertThat(response.answeredAt()).isEqualTo(NOW.plus(Duration.ofHours(1)));
        assertThat(response.isPromptHidden()).isFalse();
        assertThat(response.budget()).isEqualTo(100_000);
        assertThat(response.items()).hasSize(1);
        assertThat(userService.getMe(userId).budget()).isNull();
        assertThat(userService.getMe(userId).budgetUpdatedAt()).isNull();
        assertThat(unansweredIds()).containsExactly(other);
        assertThat(unanswered().getFirst().isPromptHidden()).isTrue();
        assertThat(unanswered().getFirst().answer()).isNull();

        assertThat(userService.getBudget(otherUserId)).isEqualTo(100_000);
        assertThat(service.getUnanswered(otherUserId).purchases().getFirst().isPromptHidden())
                .isFalse();
        assertThat(count("wishlist_items")).isEqualTo(3);
    }

    @Test
    @DisplayName("답한 기록에 다시 답하면 답만 바뀌고, 새로 정한 예산과 그 뒤에 간 기록은 그대로다")
    void answer_again_changesAnswerOnly() {
        List<Long> items = addItems(2);
        Long id = save(CUSTOM, items.get(0)).id();
        PurchaseResponse first = answer(id, PurchaseAnswer.AS_PLANNED);
        clock.advance(Duration.ofDays(1));
        userService.changeBudget(userId, 70_000);
        save(CUSTOM, items.get(1));

        assertThat(answer(id, PurchaseAnswer.AS_PLANNED)).isEqualTo(first);
        PurchaseResponse changed = answer(id, PurchaseAnswer.DIFFERENT);

        assertThat(changed.answer()).isEqualTo(PurchaseAnswer.DIFFERENT);
        assertThat(changed.answeredAt()).isEqualTo(NOW);
        assertThat(userService.getMe(userId).budget()).isEqualTo(70_000);
        assertThat(userService.getMe(userId).budgetUpdatedAt())
                .isEqualTo(NOW.plus(Duration.ofDays(1)));
        assertThat(unanswered().getFirst().isPromptHidden()).isFalse();
    }

    @Test
    @DisplayName("구매하러 간 뒤 다른 기록에 답해 예산이 끝났으면, 늦게 처음 답해도 답만 남고 새 예산과 그 뒤에 간 기록은 그대로다")
    void answer_lateFirst_keepsNewBudget() {
        List<Long> items = addItems(3);
        Long first = save(CUSTOM, items.get(0)).id();
        Long late = save(CUSTOM, items.get(1)).id();
        clock.advance(Duration.ofHours(1));
        answer(first, PurchaseAnswer.AS_PLANNED);
        clock.advance(Duration.ofHours(1));
        userService.changeBudget(userId, 70_000);
        Long next = save(CUSTOM, items.get(2)).id();
        clock.advance(Duration.ofHours(1));

        PurchaseResponse response = answer(late, PurchaseAnswer.DIFFERENT);

        assertThat(response.answer()).isEqualTo(PurchaseAnswer.DIFFERENT);
        assertThat(response.answeredAt()).isEqualTo(NOW.plus(Duration.ofHours(3)));
        assertThat(userService.getMe(userId).budget()).isEqualTo(70_000);
        assertThat(userService.getMe(userId).budgetUpdatedAt())
                .isEqualTo(NOW.plus(Duration.ofHours(2)));
        assertThat(unansweredIds()).containsExactly(next);
        assertThat(unanswered().getFirst().isPromptHidden()).isFalse();

        // 늦은 답은 예산을 끝내지 않았으므로, 그보다 먼저 간 기록의 답이 새 예산을 끝낸다
        clock.advance(Duration.ofHours(1));
        answer(next, PurchaseAnswer.AS_PLANNED);
        assertThat(userService.getBudget(userId)).isNull();
    }

    @Test
    @DisplayName("구매하러 간 시각과 같은 시각에 다른 기록에 답했어도 그때의 예산은 이미 끝난 것으로 본다")
    void answer_sameInstantAsOther_keepsNewBudget() {
        List<Long> items = addItems(2);
        Long first = save(CUSTOM, items.get(0)).id();
        Long late = save(CUSTOM, items.get(1)).id();
        answer(first, PurchaseAnswer.AS_PLANNED);
        userService.changeBudget(userId, 70_000);

        answer(late, PurchaseAnswer.AS_PLANNED);

        assertThat(userService.getBudget(userId)).isEqualTo(70_000);
    }

    @Test
    @DisplayName("예산이 끝난 뒤 새 예산으로 다시 구매하러 간 기록에 답하면, 새 기록이든 전에 간 기록이든 새 예산이 끝난다")
    void answer_wentAfterBudgetEnded_endsNewBudget() {
        List<Long> items = addItems(3);
        Long first = save(CUSTOM, items.get(0)).id();
        Long again = save(CUSTOM, items.get(1)).id();
        clock.advance(Duration.ofHours(1));
        answer(first, PurchaseAnswer.AS_PLANNED);
        clock.advance(Duration.ofHours(1));

        userService.changeBudget(userId, 70_000);
        Long next = save(CUSTOM, items.get(2)).id();
        answer(next, PurchaseAnswer.AS_PLANNED);
        assertThat(userService.getBudget(userId)).isNull();

        clock.advance(Duration.ofHours(1));
        userService.changeBudget(userId, 60_000);
        assertThat(save(CUSTOM, items.get(1)).id()).isEqualTo(again);
        answer(again, PurchaseAnswer.DIFFERENT);
        assertThat(userService.getBudget(userId)).isNull();
    }

    @Test
    @DisplayName("답한 적이 없으면 구매하러 간 뒤 바꾼 예산도 끝나고, 다른 회원의 답은 보지 않는다")
    void answer_budgetChangedAfterGoing_endsCurrentBudget() {
        Long id = save(CUSTOM, addItem(userId, 10_000)).id();
        clock.advance(Duration.ofHours(1));
        Long others =
                service.save(otherUserId, CUSTOM, List.of(addItem(otherUserId, 10_000)))
                        .purchase()
                        .id();
        service.update(
                otherUserId, others, new PurchaseUpdateRequest(PurchaseAnswer.AS_PLANNED, null));
        userService.changeBudget(userId, 70_000);

        answer(id, PurchaseAnswer.AS_PLANNED);

        assertThat(userService.getBudget(userId)).isNull();
    }

    @Test
    @DisplayName("다시 보지 않기는 그 기록의 팝업만 숨기고, 답과 예산은 그대로 두며 목록에 남는다")
    void hidePrompt_keepsUnanswered() {
        List<Long> items = addItems(2);
        Long hidden = save(CUSTOM, items.get(0)).id();
        save(CUSTOM, items.get(1));

        PurchaseResponse response = hidePrompt(hidden);

        assertThat(response.isPromptHidden()).isTrue();
        assertThat(response.answer()).isNull();
        assertThat(unanswered())
                .extracting(PurchaseResponse::isPromptHidden)
                .containsExactly(false, true);
        assertThat(userService.getBudget(userId)).isEqualTo(100_000);
    }

    @Test
    @DisplayName("없는 기록과 남의 기록은 G001이고 아무것도 바뀌지 않는다")
    void update_notOwned_isNotFound() {
        PurchaseResponse others =
                service.save(otherUserId, CUSTOM, List.of(addItem(otherUserId, 10_000))).purchase();

        for (Long id : List.of(others.id(), 999L)) {
            assertErrorCode(
                    () -> answer(id, PurchaseAnswer.AS_PLANNED), ErrorCode.PURCHASE_NOT_FOUND);
            assertErrorCode(() -> hidePrompt(id), ErrorCode.PURCHASE_NOT_FOUND);
        }
        assertThat(service.getUnanswered(otherUserId).purchases()).containsExactly(others);
        assertThat(userService.getBudget(userId)).isEqualTo(100_000);
        assertThat(userService.getBudget(otherUserId)).isEqualTo(100_000);
    }

    @Test
    @DisplayName("남의 상품이나 지운 상품이 섞이면 W001이고 기록하지 않는다")
    void save_notOwnedItem_isNotFound() {
        List<Long> items = addItems(2);
        Long others = addItem(otherUserId, 10_000);
        wishlistService.delete(userId, List.of(items.get(1)));

        for (Long id : List.of(others, items.get(1), 999L)) {
            assertErrorCode(
                    () -> save(CUSTOM, items.get(0), id), ErrorCode.WISHLIST_ITEM_NOT_FOUND);
        }
        assertThat(count("purchases")).isZero();
    }

    @Test
    @DisplayName("답하지 않은 기록이 20개를 넘으면 가장 오래전에 간 것부터 지우고, 답한 기록과 남의 기록은 세지도 지우지도 않는다")
    void save_overLimit_deletesOldest() {
        Long item = addItem(userId, 10_000);
        Long answered = save(CUSTOM, item).id();
        answer(answered, PurchaseAnswer.AS_PLANNED);
        Long others =
                service.save(otherUserId, CUSTOM, List.of(addItem(otherUserId, 10_000)))
                        .purchase()
                        .id();
        // 가장 먼저 만든 기록이 가장 최근에 다녀온 것이 되게 한다
        jdbc.update(
                "insert into purchases (user_id, kind, payment_amount, saved_amount, went_at,"
                        + " created_at, updated_at)"
                        + " select ?, 'VARIETY', 0, 0, ?::timestamptz - n * interval '1 minute',"
                        + " now(), now() from generate_series(1, 20) n",
                userId,
                NOW.toString());
        Long oldest =
                jdbc.queryForObject(
                        "select id from purchases where kind = 'VARIETY' order by went_at limit 1",
                        Long.class);
        assertThat(unansweredIds()).hasSize(20).endsWith(oldest);

        Long newest = save(CUSTOM, item).id();

        assertThat(unansweredIds()).hasSize(20).startsWith(newest).doesNotContain(oldest);
        assertThat(jdbc.queryForList("select id from purchases", Long.class))
                .hasSize(22)
                .contains(answered, others);
    }

    @Test
    @DisplayName("회원의 기록을 모두 지우면 답한 기록까지 지워지고 다른 회원의 기록과 위시리스트는 남는다")
    void deleteAll_ownedOnly() {
        List<Long> items = addItems(2);
        answer(save(CUSTOM, items.get(0)).id(), PurchaseAnswer.AS_PLANNED);
        save(CUSTOM, items.get(1));
        service.save(otherUserId, CUSTOM, List.of(addItem(otherUserId, 10_000)));

        service.deleteAll(userId);

        assertThat(jdbc.queryForList("select user_id from purchases", Long.class))
                .containsExactly(otherUserId);
        assertThat(count("purchase_items")).isEqualTo(1);
        assertThat(count("wishlist_items")).isEqualTo(3);
    }

    @Test
    @DisplayName("탈퇴한 회원의 기록, 목록, 답은 A001이다")
    void withdrawnUser_isUnauthorized() {
        assertErrorCode(() -> service.save(999L, CUSTOM, List.of(1L)), ErrorCode.UNAUTHORIZED);
        assertErrorCode(() -> service.getUnanswered(999L), ErrorCode.UNAUTHORIZED);
        assertErrorCode(
                () ->
                        service.update(
                                999L,
                                1L,
                                new PurchaseUpdateRequest(PurchaseAnswer.AS_PLANNED, null)),
                ErrorCode.UNAUTHORIZED);
    }

    @RepeatedTest(5)
    @DisplayName("같은 요청이 동시에 와도 기록이 하나고, 하나만 새로 만든 것으로 준다")
    void save_sameConcurrently_keepsOne() throws Exception {
        List<Long> items = addItems(2);

        List<Object> results =
                Concurrently.run(
                        () -> service.save(userId, VARIETY, items),
                        () -> service.save(userId, VARIETY, items));

        assertThat(results)
                .extracting(result -> ((PurchaseResult) result).isCreated())
                .containsExactlyInAnyOrder(true, false);
        assertThat(count("purchases")).isEqualTo(1);
        assertThat(count("purchase_items")).isEqualTo(2);
    }

    @Test
    @DisplayName("답하는 중에 온 예산 저장은 기다렸다가 새 예산으로 남고, 답도 남는다")
    void changeBudget_duringAnswer_keepsBoth() throws Exception {
        Long id = save(CUSTOM, addItem(userId, 10_000)).id();

        runBeforeCommitOf(
                () -> answer(id, PurchaseAnswer.AS_PLANNED),
                () -> userService.changeBudget(userId, 70_000));

        assertThat(userService.getBudget(userId)).isEqualTo(70_000);
        assertThat(answerOf(id)).isEqualTo("AS_PLANNED");
    }

    @Test
    @DisplayName("예산을 저장하는 중에 온 답은 기다렸다가 예산을 끝낸다")
    void answer_duringChangeBudget_endsBudget() throws Exception {
        Long id = save(CUSTOM, addItem(userId, 10_000)).id();

        runBeforeCommitOf(
                () -> userService.changeBudget(userId, 70_000),
                () -> answer(id, PurchaseAnswer.DIFFERENT));

        assertThat(userService.getMe(userId).budget()).isNull();
        assertThat(userService.getMe(userId).budgetUpdatedAt()).isNull();
        assertThat(answerOf(id)).isEqualTo("DIFFERENT");
    }

    @Test
    @DisplayName("상품을 지우는 중에 온 기록은 기다렸다가 W001로 끝난다")
    void save_duringItemDeletion_isNotFound() throws Exception {
        List<Long> items = addItems(2);

        Object result =
                runBeforeCommitOf(
                        () -> deleteItem(items.get(0)), () -> service.save(userId, CUSTOM, items));

        assertThat(result)
                .isInstanceOfSatisfying(
                        BusinessException.class,
                        e ->
                                assertThat(e.getErrorCode())
                                        .isEqualTo(ErrorCode.WISHLIST_ITEM_NOT_FOUND));
        assertThat(count("purchases")).isZero();
    }

    @Test
    @DisplayName("기록하는 중에 상품을 지우면 기다렸다가 지워지고, 기록의 상품은 번호만 비어 남는다")
    void deleteItem_duringSave_keepsPurchase() throws Exception {
        List<Long> items = addItems(1);

        Object result =
                runBeforeCommitOf(
                        () -> service.save(userId, CUSTOM, items), () -> deleteItem(items.get(0)));

        assertThat(result).isEqualTo("done");
        assertThat(idsOf(unanswered().getFirst())).containsExactly((Long) null);
    }

    private PurchaseResponse save(SavedCombinationKind kind, Long... itemIds) {
        return service.save(userId, kind, List.of(itemIds)).purchase();
    }

    private PurchaseResponse answer(Long id, PurchaseAnswer answer) {
        return service.update(userId, id, new PurchaseUpdateRequest(answer, null));
    }

    private PurchaseResponse hidePrompt(Long id) {
        return service.update(userId, id, new PurchaseUpdateRequest(null, true));
    }

    private List<PurchaseResponse> unanswered() {
        return service.getUnanswered(userId).purchases();
    }

    private List<Long> unansweredIds() {
        return unanswered().stream().map(PurchaseResponse::id).toList();
    }

    private static List<Long> idsOf(PurchaseResponse purchase) {
        return purchase.items().stream().map(PurchaseItemResponse::wishlistItemId).toList();
    }

    private String answerOf(Long id) {
        return jdbc.queryForObject("select answer from purchases where id = ?", String.class, id);
    }

    private Object deleteItem(Long itemId) {
        wishlistService.delete(userId, List.of(itemId));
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

    private Long createUser() {
        return jdbc.queryForObject(
                "insert into users (budget, created_at, updated_at)"
                        + " values (100000, now(), now()) returning id",
                Long.class);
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
                        + " values (?, '생일 할인', ?, '2027-01-31', now(), now())",
                userId,
                discountAmount);
    }

    @ImportAutoConfiguration(ValidationAutoConfiguration.class)
    @ComponentScan(
            basePackageClasses = {
                PurchaseService.class,
                CombinationPreviewService.class,
                WishlistService.class,
                ProductService.class
            })
    static class Services {}
}
