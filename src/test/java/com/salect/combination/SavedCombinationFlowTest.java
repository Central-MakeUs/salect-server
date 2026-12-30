package com.salect.combination;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.salect.TestcontainersConfiguration;
import com.salect.auth.service.AccessTokenIssuer;
import com.salect.wishlist.domain.ProductCategory;
import jakarta.persistence.EntityManagerFactory;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/** 조합 저장부터 조회, 상품 바꾸기, 삭제, 탈퇴까지 HTTP 요청부터 실제 PostgreSQL까지 이어서 확인한다. */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@Sql(statements = "truncate users, products, events restart identity cascade")
class SavedCombinationFlowTest {

    private static final String PATH = "/api/v1/combinations";
    private static final List<String> CATEGORIES =
            Stream.of(ProductCategory.values()).map(ProductCategory::name).toList();

    @Autowired private MockMvc mockMvc;
    @Autowired private AccessTokenIssuer accessTokenIssuer;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private EntityManagerFactory entityManagerFactory;

    private Long userId;

    @BeforeEach
    void setUp() {
        userId = createUser();
        jdbc.update(
                "insert into events (code, name, starts_at, ends_at, created_at, updated_at)"
                        + " values ('sample', '예시 행사', now() - interval '1 day',"
                        + " now() + interval '1 day', now(), now())");
    }

    @Test
    @DisplayName("추천 조합을 그대로 저장하면 금액, 할인 2개, 쿠폰, 상품별 예상가가 추천과 같고, 할인 2개의 합은 아낀 금액이다")
    void save_recommendedItems_matchesRecommendation() throws Exception {
        addItem(userId, "BAG", 40_000, true);
        addItem(userId, "TOP", 50_000, false);
        // 쿠폰 적용가 43,210원인 TOP보다 등급 할인액이 작아, 조합에는 TOP이 들어간다
        addItem(userId, "SHOES", 43_000, false);
        addItem(userId, "ACCESSORY", 15_000, false);
        jdbc.update("update wishlist_items set coupon_price = 43210 where category = 'TOP'");
        jdbc.update("update users set musinsa_grade = 5 where id = ?", userId);
        jdbc.update(
                "insert into cart_coupons (event_id, code, discount_amount, is_stackable,"
                        + " valid_from, valid_until, collected_at, created_at, updated_at)"
                        + " select id, 'small', 3000, true, starts_at, ends_at, now(), now(), now()"
                        + " from events");
        List<Map<String, Object>> recommended =
                JsonPath.read(read(send(get(PATH + "/recommendations"))), "$.combinations");
        assertThat(recommended).hasSize(3);

        for (Map<String, Object> combination : recommended) {
            List<Integer> ids = JsonPath.read(combination, "$.items[*].wishlistItemId");
            Map<String, Object> saved =
                    JsonPath.read(
                            read(
                                    save(userId, (String) combination.get("kind"), ids)
                                            .andExpect(status().isCreated())),
                            "$");
            assertThat(combination).containsKeys("gradeDiscountAmount", "cartCouponDiscountAmount");
            // 추천 조합에만 있는 값은 저장한 조합에 없다
            List<String> recommendationOnly =
                    List.of(
                            "belowLowestPriceCount",
                            "itemCountAfterCouponEnds",
                            "categoryCountAfterCouponEnds");
            Map<String, Object> shared = new HashMap<>(combination);
            shared.keySet().removeAll(recommendationOnly);
            assertThat(saved)
                    .containsAllEntriesOf(shared)
                    .doesNotContainKey("productCouponDiscountAmount")
                    .doesNotContainKeys(recommendationOnly.toArray(String[]::new));
            assertThat(saved.get("cartCoupon")).isNotNull();
        }

        List<Map<String, Object>> listed = JsonPath.read(read(send(get(PATH))), "$.combinations");
        assertThat(listed)
                .hasSize(3)
                // 추천을 그대로 저장했으므로 더 싼 조합이 없다
                .allSatisfy(saved -> assertThat(saved).containsEntry("cheaperCombination", null))
                .allSatisfy(
                        saved ->
                                assertThat(
                                                (int) saved.get("gradeDiscountAmount")
                                                        + (int)
                                                                saved.get(
                                                                        "cartCouponDiscountAmount"))
                                        .isEqualTo(saved.get("savedAmount")))
                .anySatisfy(
                        saved ->
                                assertThat(
                                                JsonPath.<List<Integer>>read(
                                                        saved, "$.items[*].couponPrice"))
                                        .contains(43_210, (Integer) null));
    }

    @Test
    @DisplayName("저장한 상품의 가격이 바뀌고 쿠폰과 상품이 늘어 더 싸지면 같은 예산의 추천 조합과 같은 값을 주고, 지금 예산을 바꿔도 그대로다")
    void cheaperCombination_matchesRecommendation() throws Exception {
        long bag = addItem(userId, "BAG", 40_000, true);
        addItem(userId, "TOP", 50_000, false);
        addItem(userId, "SHOES", 43_000, false);
        jdbc.update("update users set musinsa_grade = 5 where id = ?", userId);
        saveRecommendations();
        changePrice(bag, 40_100);
        addItem(userId, "ACCESSORY", 8_000, false);
        addCoupon(20_000, 3);
        Map<Object, Map<String, Object>> expected = new HashMap<>();
        for (Map<String, Object> recommended : recommendations()) {
            Map<String, Object> shared = new HashMap<>(recommended);
            shared.keySet()
                    .removeAll(
                            List.of(
                                    "kind",
                                    "belowLowestPriceCount",
                                    "itemCountAfterCouponEnds",
                                    "categoryCountAfterCouponEnds"));
            expected.put(recommended.get("kind"), shared);
        }

        List<Map<String, Object>> listed = savedCombinations();
        jdbc.update("update users set budget = 50000 where id = ?", userId);
        List<Map<String, Object>> afterBudgetChange = savedCombinations();

        assertThat(listed)
                .hasSize(3)
                .allSatisfy(
                        saved -> {
                            Object cheaper = saved.get("cheaperCombination");
                            assertThat(cheaper).isEqualTo(expected.get(saved.get("kind")));
                            assertThat(JsonPath.<Integer>read(cheaper, "$.paymentAmount"))
                                    .isLessThan((Integer) saved.get("paymentAmount"));
                            assertThat(JsonPath.<Integer>read(cheaper, "$.cartCoupon.minCount"))
                                    .isEqualTo(3);
                        });
        assertThat(afterBudgetChange).isEqualTo(listed);
    }

    @Test
    @DisplayName("isCheaperCombination을 true로 보내 바꾸면 종류와 예산이 그대로고 더 싼 조합이 없어진다")
    void changeToCheaper_flow() throws Exception {
        long expensive = addItem(userId, "TOP", 80_000, false);
        addItem(userId, "TOP", 60_000, false);
        save(userId, "MAX_COUNT", List.of(expensive)).andExpect(status().isCreated());
        changePrice(expensive, 81_000);
        jdbc.update("update users set budget = 200000 where id = ?", userId);
        Map<String, Object> saved = savedCombinations().getFirst();
        List<Integer> ids = JsonPath.read(saved, "$.cheaperCombination.items[*].wishlistItemId");

        send(put(PATH + "/" + saved.get("id") + "/items")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(
                                "{\"wishlistItemIds\": %s, \"isCheaperCombination\": true}"
                                        .formatted(ids)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.kind").value("MAX_COUNT"))
                .andExpect(jsonPath("$.budget").value(100_000))
                .andExpect(jsonPath("$.paymentAmount").value(60_000))
                .andExpect(jsonPath("$.cheaperCombination").isEmpty());

        assertThat(savedCombinations().getFirst())
                .containsEntry("kind", "MAX_COUNT")
                .containsEntry("budget", 100_000)
                .containsEntry("cheaperCombination", null);
    }

    @Test
    @DisplayName("추천이 기준보다 조금만 싸지면 null이고, 3% 싸지면 세 종류 모두 준다")
    void cheaperCombination_needsThreshold() throws Exception {
        long item = addItem(userId, "TOP", 79_000, false);
        for (String kind : List.of("MAX_DISCOUNT", "MAX_COUNT", "VARIETY")) {
            save(userId, kind, List.of(item)).andExpect(status().isCreated());
        }

        changePrice(item, 80_000);
        // 80,000원의 3%는 2,400원이다
        long cheaper = addItem(userId, "TOP", 77_601, false);
        assertThat(savedCombinations())
                .hasSize(3)
                .allSatisfy(saved -> assertThat(saved).containsEntry("cheaperCombination", null));

        changePrice(cheaper, 77_600);
        assertThat(savedCombinations())
                .hasSize(3)
                .allSatisfy(
                        saved ->
                                assertThat(
                                                JsonPath.<Integer>read(
                                                        saved,
                                                        "$.cheaperCombination.paymentAmount"))
                                        .isEqualTo(77_600));
    }

    @Test
    @DisplayName("상품 30개에서 예산이 모두 다른 조합 10개를 비교해도 1초 안에 끝난다")
    void getSavedCombinations_thirtyItems_isFast() throws Exception {
        for (int i = 0; i < 30; i++) {
            addItem(userId, CATEGORIES.get(i % CATEGORIES.size()), 20_100 + 3_700 * i, false);
        }
        addDistinctOwnedCoupons();

        assertFast(1_000_000, 10_000, Duration.ofSeconds(1));
    }

    @Test
    @DisplayName("상품 500개, 보유 쿠폰 100장에서 예산이 모두 다른 조합 10개를 비교해도 3초 안에 끝난다")
    void getSavedCombinations_fullWishlist_isFast() throws Exception {
        for (int i = 0; i < 500; i++) {
            addItem(userId, CATEGORIES.get(i % CATEGORIES.size()), 90_001 + 397 * i, false);
        }
        addDistinctOwnedCoupons();

        assertFast(10_000_000, 1_000_000, Duration.ofSeconds(3));
    }

    @Test
    @DisplayName("다른 회원은 내 조합을 볼 수도, 바꿀 수도, 지울 수도 없고 내 상품으로 저장할 수도 없다")
    void otherUser_cannotAccess() throws Exception {
        long mine = addItem(userId, "TOP", 10_000, false);
        Long otherUserId = createUser();
        long others = addItem(otherUserId, "TOP", 10_000, false);
        Integer id =
                JsonPath.read(
                        read(save(userId, "CUSTOM", List.of(mine)).andExpect(status().isCreated())),
                        "$.id");

        send(otherUserId, get(PATH)).andExpect(jsonPath("$.combinations").isEmpty());
        send(otherUserId, withIds(put(PATH + "/" + id + "/items"), List.of(others)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("B001"));
        send(otherUserId, delete(PATH + "/" + id)).andExpect(status().isNoContent());
        save(otherUserId, "CUSTOM", List.of(others, mine))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("W001"));

        send(get(PATH))
                .andExpect(jsonPath("$.combinations.length()").value(1))
                .andExpect(jsonPath("$.combinations[0].id").value(id));
        assertThat(count("saved_combinations")).isEqualTo(1);
    }

    @Test
    @DisplayName("상품을 바꾸면 CUSTOM이 되고, 지우면 목록에서 없어지며, 다시 지워도 204다")
    void changeAndDelete_flow() throws Exception {
        long first = addItem(userId, "TOP", 10_000, false);
        long second = addItem(userId, "SHOES", 20_000, false);
        Integer id = JsonPath.read(read(save(userId, "VARIETY", List.of(first))), "$.id");

        send(withIds(put(PATH + "/" + id + "/items"), List.of(first, second)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(id))
                .andExpect(jsonPath("$.kind").value("CUSTOM"))
                .andExpect(jsonPath("$.items.length()").value(2));
        send(delete(PATH + "/" + id)).andExpect(status().isNoContent());
        send(delete(PATH + "/" + id)).andExpect(status().isNoContent());

        send(get(PATH))
                .andExpect(jsonPath("$.maxCount").value(10))
                .andExpect(jsonPath("$.combinations").isEmpty());
        assertThat(count("wishlist_items")).isEqualTo(2);
    }

    @Test
    @DisplayName("조합이 있는 회원이 탈퇴하면 조합까지 지워지고 다른 회원의 조합은 남으며, 그 토큰은 A001이다")
    void withdraw_withCombinations_deletesAll() throws Exception {
        long item = addItem(userId, "TOP", 10_000, false);
        save(userId, "CUSTOM", List.of(item)).andExpect(status().isCreated());
        Long otherUserId = createUser();
        save(otherUserId, "CUSTOM", List.of(addItem(otherUserId, "TOP", 10_000, false)))
                .andExpect(status().isCreated());

        send(delete("/api/v1/users/me")).andExpect(status().isOk());

        assertThat(jdbc.queryForList("select user_id from saved_combinations", Long.class))
                .containsExactly(otherUserId);
        assertThat(count("saved_combination_items")).isEqualTo(1);
        send(get(PATH))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("A001"));
        save(userId, "CUSTOM", List.of(item))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("A001"));
    }

    @Test
    @DisplayName("조합이 1개일 때와 10개일 때 목록의 쿼리 수가 같다")
    void getSavedCombinations_queryCount_isConstant() throws Exception {
        List<Long> items =
                Stream.generate(() -> addItem(userId, "TOP", 10_000, false)).limit(10).toList();
        save(userId, "CUSTOM", items).andExpect(status().isCreated());
        long queriesForOne = countQueriesOfList(1);
        for (int count = 1; count < 10; count++) {
            save(userId, "CUSTOM", items.subList(0, count)).andExpect(status().isCreated());
        }

        assertThat(queriesForOne).isPositive();
        assertThat(countQueriesOfList(10)).isEqualTo(queriesForOne);
    }

    @Test
    @DisplayName("Swagger 문서에 201과 200, 에러, 요청 제한이 나오고, 추천 조합의 kind에는 CUSTOM이 없다")
    void savedCombinations_documented() throws Exception {
        String save = "$.paths['" + PATH + "'].post";
        String change = "$.paths['" + PATH + "/{combinationId}/items'].put";
        String schemas = "$.components.schemas.";
        ResultActions docs = mockMvc.perform(get("/v3/api-docs")).andExpect(status().isOk());
        docs.andExpect(
                        jsonPath(
                                        schemas
                                                + "SavedCombinationResponse.properties"
                                                + ".cheaperCombination.oneOf[0]['$ref']")
                                .value("#/components/schemas/CheaperCombinationResponse"))
                .andExpect(
                        jsonPath(
                                        schemas
                                                + "SavedCombinationResponse.properties"
                                                + ".cheaperCombination.oneOf[1].type")
                                .value("null"))
                .andExpect(
                        jsonPath(
                                        schemas
                                                + "CheaperCombinationResponse.properties"
                                                + ".cartCoupon.oneOf[1].type")
                                .value("null"))
                .andExpect(
                        jsonPath(
                                        schemas
                                                + "SavedCombinationItemsUpdateRequest.properties"
                                                + ".isCheaperCombination.type")
                                .value(containsInAnyOrder("boolean", "null")))
                .andExpect(
                        jsonPath(schemas + "SavedCombinationItemsUpdateRequest.required")
                                .value(contains("wishlistItemIds")))
                .andExpect(
                        jsonPath("$.paths['" + PATH + "'].get.description")
                                .value(containsString("cheaperCombination")))
                .andExpect(
                        jsonPath("$.paths['" + PATH + "'].get.description")
                                .value(containsString("5,000원 이상이거나")))
                .andExpect(
                        jsonPath(change + ".description")
                                .value(containsString("isCheaperCombination")));
        for (String code : List.of("201", "200")) {
            docs.andExpect(
                    jsonPath(save + ".responses['" + code + "'].content..['$ref']")
                            .value("#/components/schemas/SavedCombinationResponse"));
        }
        docs.andExpect(jsonPath(save + ".responses['400']").exists())
                .andExpect(jsonPath(save + ".responses['401']").exists())
                .andExpect(jsonPath(save + ".responses['404']..code").value("W001"))
                .andExpect(jsonPath(save + ".responses['409']..code").value("B002"))
                .andExpect(
                        jsonPath(change + ".responses['404']..code")
                                .value(containsInAnyOrder("B001", "W001")))
                .andExpect(
                        jsonPath("$.paths['" + PATH + "/{combinationId}'].delete.responses['204']")
                                .exists())
                .andExpect(
                        jsonPath(
                                        schemas
                                                + "SavedCombinationCreateRequest.properties"
                                                + ".wishlistItemIds.minItems")
                                .value(1))
                .andExpect(
                        jsonPath(
                                        schemas
                                                + "SavedCombinationCreateRequest.properties"
                                                + ".wishlistItemIds.maxItems")
                                .value(500))
                .andExpect(
                        jsonPath(schemas + "SavedCombinationResponse.properties.kind.enum")
                                .value(
                                        containsInAnyOrder(
                                                "MAX_DISCOUNT",
                                                "MAX_COUNT",
                                                "VARIETY",
                                                "MUST_BUY_ONLY",
                                                "CUSTOM")))
                .andExpect(
                        jsonPath(schemas + "CombinationResponse.properties.kind.enum")
                                .value(
                                        containsInAnyOrder(
                                                "MAX_DISCOUNT",
                                                "MAX_COUNT",
                                                "VARIETY",
                                                "MUST_BUY_ONLY")));
    }

    /** 예산이 모두 다른 조합 10개를 저장하고, 모두 비교해 더 싼 조합을 찾는 데 걸린 시간을 본다. 첫 요청에만 드는 준비 시간은 재지 않는다. */
    private void assertFast(int firstBudget, int budgetStep, Duration limit) throws Exception {
        List<Long> all = jdbc.queryForList("select id from wishlist_items order by id", Long.class);
        jdbc.update("update users set musinsa_grade = 7 where id = ?", userId);
        for (int i = 0; i < 10; i++) {
            jdbc.update(
                    "update users set budget = ? where id = ?",
                    firstBudget + budgetStep * i,
                    userId);
            List<Long> allButOne = new ArrayList<>(all);
            allButOne.remove(i);
            save(userId, "VARIETY", allButOne).andExpect(status().isCreated());
        }
        // 저장한 상품의 가격이 바뀌어야 비교한다
        jdbc.update("update wishlist_items set sale_price = sale_price + 10");
        send(createUser(), get(PATH)).andExpect(status().isOk());

        Instant start = Instant.now();
        List<Map<String, Object>> listed = savedCombinations();
        Duration elapsed = Duration.between(start, Instant.now());

        assertThat(listed)
                .hasSize(10)
                .allSatisfy(saved -> assertThat(saved.get("cheaperCombination")).isNotNull());
        assertThat(elapsed).isLessThan(limit);
    }

    private void changePrice(long itemId, int salePrice) {
        jdbc.update("update wishlist_items set sale_price = ? where id = ?", salePrice, itemId);
    }

    /** 지금 추천을 종류까지 그대로 저장한다. */
    private void saveRecommendations() throws Exception {
        for (Map<String, Object> recommended : recommendations()) {
            save(
                            userId,
                            (String) recommended.get("kind"),
                            JsonPath.read(recommended, "$.items[*].wishlistItemId"))
                    .andExpect(status().isCreated());
        }
    }

    private List<Map<String, Object>> recommendations() throws Exception {
        return JsonPath.read(read(send(get(PATH + "/recommendations"))), "$.combinations");
    }

    private List<Map<String, Object>> savedCombinations() throws Exception {
        return JsonPath.read(read(send(get(PATH))), "$.combinations");
    }

    private long countQueriesOfList(int expectedCount) throws Exception {
        Statistics statistics = entityManagerFactory.unwrap(SessionFactory.class).getStatistics();
        statistics.setStatisticsEnabled(true);
        statistics.clear();
        send(get(PATH))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.combinations.length()").value(expectedCount));
        long count = statistics.getPrepareStatementCount();
        statistics.setStatisticsEnabled(false);
        return count;
    }

    private ResultActions save(Long ownerId, String kind, List<? extends Number> ids)
            throws Exception {
        return send(
                ownerId,
                post(PATH)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(
                                "{\"kind\": \"%s\", \"wishlistItemIds\": %s}"
                                        .formatted(kind, ids)));
    }

    private static MockHttpServletRequestBuilder withIds(
            MockHttpServletRequestBuilder request, List<Long> ids) {
        return request.contentType(MediaType.APPLICATION_JSON)
                .content("{\"wishlistItemIds\": " + ids + "}");
    }

    private ResultActions send(MockHttpServletRequestBuilder request) throws Exception {
        return send(userId, request);
    }

    private ResultActions send(Long senderId, MockHttpServletRequestBuilder request)
            throws Exception {
        return mockMvc.perform(
                request.header(
                        HttpHeaders.AUTHORIZATION,
                        "Bearer " + accessTokenIssuer.issue(senderId).value()));
    }

    private static String read(ResultActions response) throws Exception {
        return response.andReturn().getResponse().getContentAsString();
    }

    private Integer count(String table) {
        return jdbc.queryForObject("select count(*) from " + table, Integer.class);
    }

    private void addCoupon(int discountAmount, int minCount) {
        jdbc.update(
                "insert into cart_coupons (event_id, code, min_count, discount_amount,"
                        + " is_stackable, valid_from, valid_until, collected_at, created_at, updated_at)"
                        + " select id, 'new', ?, ?, true, starts_at, ends_at, now(), now(), now()"
                        + " from events",
                minCount,
                discountAmount);
    }

    /** 최소 주문 금액이 클수록 많이 깎아, 어느 것도 다른 쿠폰보다 항상 유리하지는 않은 보유 쿠폰 100장. */
    private void addDistinctOwnedCoupons() {
        jdbc.update(
                "insert into owned_coupons (user_id, name, discount_amount, min_amount,"
                        + " valid_until, created_at, updated_at)"
                        + " select ?, '쿠폰 ' || i, 500 * i, 10000 * i, current_date + 30, now(), now()"
                        + " from generate_series(1, 100) i",
                userId);
    }

    private Long createUser() {
        return jdbc.queryForObject(
                "insert into users (budget, created_at, updated_at)"
                        + " values (100000, now(), now()) returning id",
                Long.class);
    }

    private long addItem(Long ownerId, String category, int salePrice, boolean isMustBuy) {
        Long productId =
                jdbc.queryForObject(
                        "insert into products (brand, name, created_at, updated_at)"
                                + " values ('브랜드', gen_random_uuid()::text, now(), now()) returning id",
                        Long.class);
        return jdbc.queryForObject(
                "insert into wishlist_items (user_id, product_id, category, sale_price, priced_at,"
                        + " added_at, is_must_buy, created_at, updated_at)"
                        + " values (?, ?, ?, ?, now(), now(), ?, now(), now()) returning id",
                Long.class,
                ownerId,
                productId,
                category,
                salePrice,
                isMustBuy);
    }
}
