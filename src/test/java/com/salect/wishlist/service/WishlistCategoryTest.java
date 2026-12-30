package com.salect.wishlist.service;

import static com.salect.wishlist.domain.ProductCategory.ACCESSORY;
import static com.salect.wishlist.domain.ProductCategory.BAG;
import static com.salect.wishlist.domain.ProductCategory.ETC;
import static com.salect.wishlist.domain.ProductCategory.OUTER;
import static com.salect.wishlist.domain.ProductCategory.PANTS;
import static com.salect.wishlist.domain.ProductCategory.SHOES;
import static com.salect.wishlist.domain.ProductCategory.TOP;
import static org.assertj.core.api.Assertions.assertThat;

import com.salect.support.MutableClock;
import com.salect.support.ServiceDbTest;
import com.salect.wishlist.domain.ProductCategory;
import com.salect.wishlist.domain.RegisteredCategoryRule;
import com.salect.wishlist.dto.WishlistAddItemRequest;
import com.salect.wishlist.dto.WishlistAddRequest;
import com.salect.wishlist.dto.WishlistItemResponse;
import com.salect.wishlist.dto.WishlistUpdateRequest;
import com.salect.wishlist.repository.RegisteredCategoryRuleRepository;
import jakarta.persistence.EntityManagerFactory;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.stream.IntStream;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.NullSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;

/** 앱이 읽지 못한 분류를 채우고, 다시 정하고, 회원이 바꾸는 규칙을 실제 PostgreSQL에서 확인한다. */
@ServiceDbTest
@Import(WishlistServiceTest.Services.class)
class WishlistCategoryTest {

    private static final Instant T1 = Instant.parse("2026-12-20T05:00:00Z");
    private static final Instant T2 = T1.plus(1, ChronoUnit.DAYS);
    private static final Instant T3 = T1.plus(2, ChronoUnit.DAYS);

    @Autowired private WishlistService wishlistService;
    @Autowired private RegisteredCategoryRuleRepository ruleRepository;
    @Autowired private MutableClock clock;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private EntityManagerFactory entityManagerFactory;

    private Long userId;

    @BeforeEach
    void setUp() {
        clock.set(Instant.parse("2026-12-23T03:00:00Z"));
        userId = createUser();
    }

    // ── 새로 담을 때 ──

    @ParameterizedTest
    @NullSource
    @EnumSource(value = ProductCategory.class, names = "ETC")
    @DisplayName("분류를 보내지 않거나 ETC로 보내면 상품명의 단어로 채워 응답과 목록에 준다")
    void add_withoutCategory_isFilledFromName(ProductCategory category) {
        WishlistItemResponse added = add(userId, item("구름 니트", category, T1));

        assertThat(added.category()).isEqualTo(TOP);
        assertThat(added.subCategory()).isNull();
        assertThat(wishlistService.getItems(userId).items()).containsExactly(added);
        assertSource(added, "GUESSED");
    }

    @Test
    @DisplayName("상품명에 아는 단어가 없으면 ETC로 둔다")
    void add_unknownName_isEtc() {
        WishlistItemResponse added = add(userId, item("구름 라인", null, T1));

        assertThat(added.category()).isEqualTo(ETC);
        assertSource(added, "GUESSED");
    }

    @Test
    @DisplayName("앱이 읽은 분류는 상품명과 다른 회원의 분류가 달라도 그대로 둔다")
    void add_withCategory_isKept() {
        add(createUser(), item("구름 니트", SHOES, T1));

        WishlistItemResponse added = add(userId, item("구름 니트", BAG, T1));

        assertThat(added.category()).isEqualTo(BAG);
        assertSource(added, "CAPTURED");
    }

    @Test
    @DisplayName("앱이 분류 없이 보낸 2단계 분류는 그대로 저장한다")
    void add_withoutCategory_keepsSubCategory() {
        WishlistItemResponse added =
                add(
                        userId,
                        new WishlistAddItemRequest(
                                "브랜드", "구름 니트", ETC, "세부", 50_000, null, T1, false, false));

        assertThat(added.category()).isEqualTo(TOP);
        assertThat(added.subCategory()).isEqualTo("세부");
    }

    // ── 연결된 상품의 분류 ──

    @Test
    @DisplayName("같은 상품에서 앱이 가장 많이 읽은 분류를 상품명의 단어보다 먼저 쓴다")
    void add_capturedByOthers_usesMostFrequent() {
        add(createUser(), item("구름 니트", OUTER, T1));
        add(createUser(), item("구름 니트", SHOES, T1));
        add(createUser(), item("구름 니트", SHOES, T1));

        WishlistItemResponse added = add(userId, item("구름 니트", null, T1));

        assertThat(added.category()).isEqualTo(SHOES);
        assertSource(added, "GUESSED");
    }

    @Test
    @DisplayName("읽은 수가 같으면 분류 목록에서 앞인 것을 쓴다")
    void add_capturedCountsTie_usesFirstInOrder() {
        add(createUser(), item("구름 니트", SHOES, T1));
        add(createUser(), item("구름 니트", PANTS, T1));

        assertThat(add(userId, item("구름 니트", null, T1)).category()).isEqualTo(PANTS);
    }

    @Test
    @DisplayName("채운 분류와 회원이 바꾼 분류는 다른 회원의 상품에 쓰지 않는다")
    void add_guessedOrEditedByOthers_isNotUsed() {
        Long editor = createUser();
        WishlistItemResponse edited = add(editor, item("구름 니트", SHOES, T1));
        changeCategory(editor, edited, BAG);
        WishlistItemResponse guessed = add(createUser(), item("구름 니트", null, T1));
        jdbc.update("update wishlist_items set category = 'BAG' where id = ?", guessed.id());

        assertThat(add(userId, item("구름 니트", null, T1)).category()).isEqualTo(TOP);
    }

    @Test
    @DisplayName("다른 브랜드의 같은 이름과, 잘린 이름만 같은 상품의 분류는 쓰지 않는다")
    void add_otherProduct_isNotUsed() {
        add(
                createUser(),
                new WishlistAddItemRequest(
                        "다른 브랜드", "구름 니트", SHOES, null, 50_000, null, T1, false, false));
        add(createUser(), item("구름 니트 라...", SHOES, T1));

        assertThat(add(userId, item("구름 니트", null, T1)).category()).isEqualTo(TOP);
        assertThat(add(createUser(), item("구름 니트 라...", null, T1)).category()).isEqualTo(TOP);
    }

    @Test
    @DisplayName("상품이 몇 개든 분류를 채우는 SQL 수는 같다")
    void add_manyWithoutCategory_hasConstantStatements() {
        Long other = createUser();
        // 위시리스트 상품을 저장하는 SQL은 상품마다 하나씩이라 뺀다
        long one = countStatements(() -> addNumbered(userId, 1)) - 1;
        long hundred = countStatements(() -> addNumbered(other, 100)) - 100;

        assertThat(hundred).isEqualTo(one);
    }

    // ── 운영진이 등록한 규칙 ──

    @Test
    @DisplayName("이름에 분류 단어가 없으면 등록된 모델과 브랜드 규칙으로 채운다")
    void add_registeredRules_fillCategory() {
        registerRule(RegisteredCategoryRule.ofModel("브랜드", "별빛", SHOES, false));
        registerRule(RegisteredCategoryRule.ofBrand("브랜드", BAG, false));

        assertThat(add(userId, item("별빛 라인", null, T1)).category()).isEqualTo(SHOES);
        assertThat(add(userId, item("노을 라인", null, T1)).category()).isEqualTo(BAG);
        assertThat(add(userId, item("구름 라...", null, T1)).category()).isEqualTo(ETC);
        assertThat(
                        add(
                                        userId,
                                        new WishlistAddItemRequest(
                                                null, "별빛 라인", null, null, 50_000, null, T1, false,
                                                false))
                                .category())
                .isEqualTo(ETC);
    }

    @Test
    @DisplayName("같은 상품에서 앱이 읽은 분류를 등록된 규칙보다 먼저 쓴다")
    void add_capturedByOthers_isBeforeRegisteredRules() {
        registerRule(RegisteredCategoryRule.ofModel("브랜드", "별빛", SHOES, true));
        add(createUser(), item("별빛 라인", BAG, T1));

        assertThat(add(userId, item("별빛 라인", null, T1)).category()).isEqualTo(BAG);
    }

    @Test
    @DisplayName("규칙과 상품이 몇 개든 분류를 채우는 SQL 수는 같다")
    void add_manyWithRegisteredRules_hasConstantStatements() {
        registerRule(RegisteredCategoryRule.ofModel("브랜드", "별빛", SHOES, false));
        Long other = createUser();
        long one = countStatements(() -> addNumbered(userId, 1)) - 1;
        IntStream.range(0, 100)
                .forEach(
                        i ->
                                registerRule(
                                        RegisteredCategoryRule.ofModel(
                                                "브랜드", "모델 " + i, SHOES, false)));

        long hundred = countStatements(() -> addNumbered(other, 100)) - 100;

        assertThat(hundred).isEqualTo(one);
    }

    // ── 전체 이름을 알게 됐을 때 ──

    @Test
    @DisplayName("잘린 이름으로 담으며 맞는 상품을 찾으면 전체 이름으로 채운다")
    void add_truncatedWithMatch_usesFullName() {
        add(createUser(), item("구름 니트 머플러", null, T1));

        assertThat(add(userId, item("구름 니트 머...", null, T1)).category()).isEqualTo(ACCESSORY);
    }

    @Test
    @DisplayName("잘린 이름으로 채운 분류는 전체 이름을 캡처하면 전체 이름으로 다시 채운다")
    void add_fullNameAfterTruncated_refills() {
        WishlistItemResponse truncated = add(userId, item("구름 니트 머...", null, T1));
        assertThat(truncated.category()).isEqualTo(TOP);

        WishlistItemResponse linked = add(userId, item("구름 니트 머플러", null, T2));

        assertThat(linked.id()).isEqualTo(truncated.id());
        assertThat(linked.category()).isEqualTo(ACCESSORY);
        assertSource(linked, "GUESSED");
    }

    @Test
    @DisplayName("더 일찍 찍은 전체 이름으로 이어져 가격을 바꾸지 않아도 분류는 다시 채운다")
    void add_olderFullName_refills() {
        add(userId, item("구름 니트 머...", null, T2));

        WishlistItemResponse linked = add(userId, item("구름 니트 머플러", SHOES, T1));

        assertThat(linked.name()).isEqualTo("구름 니트 머플러");
        assertThat(linked.category()).isEqualTo(ACCESSORY);
        assertSource(linked, "GUESSED");
    }

    @Test
    @DisplayName("다시 찍은 잘린 이름이 나중에 생긴 상품에 이어지면 전체 이름으로 다시 채운다")
    void add_matchFoundLater_refills() {
        WishlistItemResponse truncated = add(userId, item("구름 니트 머...", null, T1));
        add(createUser(), item("구름 니트 머플러", null, T1));

        WishlistItemResponse linked = add(userId, item("구름 니트 머...", null, T2));

        assertThat(linked.id()).isEqualTo(truncated.id());
        assertThat(linked.category()).isEqualTo(ACCESSORY);
    }

    @Test
    @DisplayName("앱이 읽었거나 회원이 바꾼 분류는 전체 이름을 알게 돼도 그대로다")
    void add_fullNameAfterReadOrEdited_keepsCategory() {
        add(userId, item("구름 니트 머...", BAG, T1));
        Long editor = createUser();
        changeCategory(editor, add(editor, item("구름 니트 머...", null, T1)), SHOES);

        assertThat(add(userId, item("구름 니트 머플러", null, T2)).category()).isEqualTo(BAG);
        assertThat(add(editor, item("구름 니트 머플러", null, T2)).category()).isEqualTo(SHOES);
    }

    // ── 다시 캡처할 때 ──

    @Test
    @DisplayName("다시 캡처해 읽은 분류는 채운 분류를 덮는다")
    void recapture_withCategory_replacesGuessed() {
        add(userId, item("구름 니트", null, T1));

        WishlistItemResponse recaptured = add(userId, item("구름 니트", SHOES, T2));

        assertThat(recaptured.category()).isEqualTo(SHOES);
        assertSource(recaptured, "CAPTURED");
    }

    @Test
    @DisplayName("다시 캡처해도 분류를 못 읽었으면 채운 분류만 지금 아는 것으로 다시 채운다")
    void recapture_withoutCategory_refillsGuessed() {
        add(userId, item("구름 니트", null, T1));
        add(createUser(), item("구름 니트", SHOES, T1));

        WishlistItemResponse recaptured = add(userId, item("구름 니트", null, T2));

        assertThat(recaptured.category()).isEqualTo(SHOES);
        assertSource(recaptured, "GUESSED");
    }

    @Test
    @DisplayName("다시 캡처해도 회원이 바꾼 분류는 그대로고 가격만 바뀐다")
    void recapture_edited_keepsCategory() {
        changeCategory(userId, add(userId, item("구름 니트", null, T1)), BAG);

        WishlistItemResponse recaptured =
                add(
                        userId,
                        new WishlistAddItemRequest(
                                "브랜드", "구름 니트", SHOES, "운동화", 40_000, null, T2, false, false));

        assertThat(recaptured.salePrice()).isEqualTo(40_000);
        assertThat(recaptured.category()).isEqualTo(BAG);
        assertThat(recaptured.subCategory()).isNull();
        assertSource(recaptured, "EDITED");
    }

    @Test
    @DisplayName("더 일찍 찍은 캡처의 분류는 채운 분류도 덮지 않는다")
    void recapture_older_keepsGuessed() {
        add(userId, item("구름 니트", null, T2));

        WishlistItemResponse recaptured = add(userId, item("구름 니트", SHOES, T1));

        assertThat(recaptured.category()).isEqualTo(TOP);
        assertSource(recaptured, "GUESSED");
    }

    // ── 회원이 바꿀 때 ──

    @ParameterizedTest
    @EnumSource(ProductCategory.class)
    @DisplayName("회원은 8개 분류 중 어느 것으로도 바꿀 수 있고, 다른 분류가 되면 2단계 분류를 비운다")
    void update_category_isEdited(ProductCategory category) {
        ProductCategory before = category == SHOES ? BAG : SHOES;
        WishlistItemResponse added =
                add(
                        userId,
                        new WishlistAddItemRequest(
                                "브랜드", "구름 니트", before, "세부", 50_000, null, T1, false, false));

        WishlistItemResponse updated = changeCategory(userId, added, category);

        assertThat(updated.category()).isEqualTo(category);
        assertThat(updated.subCategory()).isNull();
        assertThat(wishlistService.getItems(userId).items()).containsExactly(updated);
        assertSource(updated, "EDITED");
    }

    @Test
    @DisplayName("지금과 같은 분류를 보내면 2단계 분류를 남기고, 다음 캡처가 덮지 않는다")
    void update_sameCategory_isEditedButKeepsSubCategory() {
        WishlistItemResponse added =
                add(
                        userId,
                        new WishlistAddItemRequest(
                                "브랜드", "구름 니트", TOP, "세부", 50_000, null, T1, false, false));

        WishlistItemResponse updated = changeCategory(userId, added, TOP);

        assertThat(updated.subCategory()).isEqualTo("세부");
        assertThat(add(userId, item("구름 니트", SHOES, T2)).category()).isEqualTo(TOP);
    }

    @Test
    @DisplayName("분류를 보내지 않으면 분류를 바꾸지 않아, 다음 캡처가 다시 정할 수 있다")
    void update_withoutCategory_keepsCategory() {
        WishlistItemResponse added = add(userId, item("구름 니트", null, T1));

        WishlistItemResponse updated =
                wishlistService.update(
                        userId,
                        added.id(),
                        new WishlistUpdateRequest("내 가방", null, null, true, null));

        assertThat(updated.category()).isEqualTo(TOP);
        assertSource(updated, "GUESSED");
        assertThat(add(userId, item("구름 니트", null, T3)).category()).isEqualTo(TOP);
    }

    private void registerRule(RegisteredCategoryRule rule) {
        ruleRepository.save(rule);
    }

    private WishlistItemResponse add(Long owner, WishlistAddItemRequest item) {
        return wishlistService
                .add(owner, new WishlistAddRequest(List.of(item)))
                .results()
                .getFirst()
                .item();
    }

    private void addNumbered(Long owner, int size) {
        wishlistService.add(
                owner,
                new WishlistAddRequest(
                        IntStream.range(0, size)
                                .mapToObj(i -> item("니트 " + owner + "번 " + i, null, T1))
                                .toList()));
    }

    private WishlistItemResponse changeCategory(
            Long owner, WishlistItemResponse item, ProductCategory category) {
        return wishlistService.update(
                owner, item.id(), new WishlistUpdateRequest(null, null, null, null, category));
    }

    private static WishlistAddItemRequest item(
            String name, ProductCategory category, Instant capturedAt) {
        return new WishlistAddItemRequest(
                "브랜드", name, category, null, 50_000, null, capturedAt, false, false);
    }

    private void assertSource(WishlistItemResponse item, String expected) {
        assertThat(
                        jdbc.queryForObject(
                                "select category_source from wishlist_items where id = ?",
                                String.class,
                                item.id()))
                .isEqualTo(expected);
    }

    private Long createUser() {
        return jdbc.queryForObject(
                "insert into users (created_at, updated_at) values (now(), now()) returning id",
                Long.class);
    }

    private long countStatements(Runnable request) {
        Statistics statistics = entityManagerFactory.unwrap(SessionFactory.class).getStatistics();
        statistics.setStatisticsEnabled(true);
        statistics.clear();
        try {
            request.run();
            return statistics.getPrepareStatementCount();
        } finally {
            statistics.setStatisticsEnabled(false);
        }
    }
}
