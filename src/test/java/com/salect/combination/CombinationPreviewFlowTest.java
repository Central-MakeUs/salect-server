package com.salect.combination;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.salect.TestcontainersConfiguration;
import com.salect.auth.service.AccessTokenIssuer;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.assertj.core.api.InstanceOfAssertFactories;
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

/** 고른 상품의 금액 계산을 HTTP 요청부터 실제 PostgreSQL까지 이어서 확인한다. */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@Sql(statements = "truncate users, products, events restart identity cascade")
class CombinationPreviewFlowTest {

    private static final String PATH = "/api/v1/combinations/preview";

    @Autowired private MockMvc mockMvc;
    @Autowired private AccessTokenIssuer accessTokenIssuer;
    @Autowired private JdbcTemplate jdbc;

    private Long userId;

    @BeforeEach
    void setUp() {
        userId = createUser(100_000);
        jdbc.update(
                "insert into events (code, name, starts_at, ends_at, created_at, updated_at)"
                        + " values ('sample', '예시 행사', now() - interval '1 day',"
                        + " now() + interval '1 day', now(), now())");
    }

    @Test
    @DisplayName("추천 조합의 상품을 그대로 보내면 추천 조합과 금액, 할인 2개, 쿠폰, 상품별 예상가가 모두 같고 예상가의 합은 결제 금액이다")
    void preview_recommendedItems_matchesRecommendation() throws Exception {
        addItem(userId, "BAG", 40_000, true);
        addItem(userId, "TOP", 50_000, false);
        // 쿠폰 적용가 43,210원인 TOP보다 등급 할인액이 작아, 조합에는 TOP이 들어간다
        addItem(userId, "SHOES", 43_000, false);
        addItem(userId, "ACCESSORY", 15_000, false);
        addCoupon("small", 3_000, null);
        addCoupon("three-items", 5_000, 3);
        // 고정 상품, TOP, ACCESSORY의 합계는 등급 할인 전에 98,210원이고 뒤에는 96,737원이다
        addOwnedCoupon("생일 할인", 5_001, 98_210);
        jdbc.update("update users set musinsa_grade = 5 where id = ?", userId);
        jdbc.update("update wishlist_items set coupon_price = 43210 where category = 'TOP'");

        String recommendations =
                mockMvc.perform(
                                get("/api/v1/combinations/recommendations")
                                        .header(HttpHeaders.AUTHORIZATION, bearer(userId)))
                        .andExpect(status().isOk())
                        .andReturn()
                        .getResponse()
                        .getContentAsString();
        List<Map<String, Object>> combinations = JsonPath.read(recommendations, "$.combinations");
        assertThat(combinations).hasSize(3);
        assertThat(JsonPath.<List<String>>read(recommendations, "$..cartCoupon.name"))
                .contains("생일 할인");
        assertThat(combinations)
                .allSatisfy(
                        combination ->
                                assertThat(sumOfExpectedPrices(combination))
                                        .isEqualTo(combination.get("paymentAmount")));
        // TOP에만 쿠폰 적용가가 있다
        assertThat(combinations.getFirst().get("items"))
                .asInstanceOf(InstanceOfAssertFactories.list(Map.class))
                .extracting(item -> item.get("category"), item -> item.get("couponPrice"))
                .contains(tuple("TOP", 43_210), tuple("BAG", null));

        for (int i = 0; i < combinations.size(); i++) {
            List<Integer> ids =
                    JsonPath.read(
                            recommendations,
                            "$.combinations[%d].items[*].wishlistItemId".formatted(i));
            Map<String, Object> preview = JsonPath.read(previewed(userId, ids), "$");
            assertThat(preview)
                    .containsAllEntriesOf(withoutRecommendationOnly(combinations.get(i)))
                    .containsKeys("gradeDiscountAmount", "cartCouponDiscountAmount")
                    .doesNotContainKeys(
                            "productCouponDiscountAmount",
                            "belowLowestPriceCount",
                            "itemCountAfterCouponEnds",
                            "categoryCountAfterCouponEnds")
                    .containsEntry("budget", 100_000)
                    .containsEntry("isCartCouponAvailable", true);
        }
    }

    @Test
    @DisplayName("주문 쿠폰이 없으면 상품별 예상가가 위시리스트와 같고, 주문 쿠폰이 생겨도 위시리스트의 값은 그대로다")
    void preview_withoutOrderCoupon_matchesWishlist() throws Exception {
        long top = addItem(userId, "TOP", 60_000, false);
        long shoes = addItem(userId, "SHOES", 33_333, false);
        jdbc.update("update wishlist_items set coupon_price = 50000 where id = ?", top);
        jdbc.update("update users set musinsa_grade = 9 where id = ?", userId);
        Map<Integer, Integer> expected = Map.of((int) top, 48_000, (int) shoes, 32_000);

        String preview = previewed(userId, List.of(top, shoes));

        assertThat(expectedPrices(preview, "wishlistItemId")).isEqualTo(expected);
        assertThat(expectedPrices(wishlist(), "id")).isEqualTo(expected);

        addCoupon("small", 3_000, null);
        assertThat(expectedPrices(previewed(userId, List.of(top, shoes)), "wishlistItemId"))
                .isNotEqualTo(expected);
        assertThat(expectedPrices(wishlist(), "id")).isEqualTo(expected);

        addOwnedCoupon("생일 할인", 5_000, 10_000);
        assertThat(expectedPrices(wishlist(), "id")).isEqualTo(expected);
    }

    @Test
    @DisplayName("다른 회원의 상품, 없는 번호, 삭제한 상품이 섞이면 404(W001)다")
    void preview_notOwnedItem_isNotFound() throws Exception {
        long mine = addItem(userId, "TOP", 10_000, false);
        long others = addItem(createUser(100_000), "TOP", 20_000, false);
        long deleted = addItem(userId, "TOP", 30_000, false);
        jdbc.update("delete from wishlist_items where id = ?", deleted);

        for (long id : new long[] {others, deleted, 999_999L, 0L, -1L}) {
            preview(userId, List.of(mine, id))
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.code").value("W001"));
        }
        preview(userId, List.of(mine)).andExpect(status().isOk());
    }

    @Test
    @DisplayName("탈퇴한 회원의 토큰이면 401(A001)이다")
    void preview_withdrawnUser_isUnauthorized() throws Exception {
        long item = addItem(userId, "TOP", 10_000, false);
        mockMvc.perform(
                        delete("/api/v1/users/me")
                                .header(HttpHeaders.AUTHORIZATION, bearer(userId)))
                .andExpect(status().isOk());

        preview(userId, List.of(item))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("A001"));
    }

    @Test
    @DisplayName("상품 500개를 모두 보내고 보유 쿠폰이 100장이어도 1초 안에 끝난다")
    void preview_fullWishlist_isFast() throws Exception {
        List<Long> ids = new ArrayList<>();
        for (int i = 0; i < 500; i++) {
            ids.add(addItem(userId, "TOP", 100_000_000 - i, false));
        }
        for (int i = 1; i <= 100; i++) {
            addOwnedCoupon("쿠폰 " + i, 500 * i, 10_000 * i);
        }
        jdbc.update("update users set musinsa_grade = 7 where id = ?", userId);
        // 첫 요청에만 드는 준비 시간은 재지 않는다
        preview(userId, List.of()).andExpect(status().isOk());

        Instant start = Instant.now();
        preview(userId, ids)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(500));
        assertThat(Duration.between(start, Instant.now())).isLessThan(Duration.ofSeconds(1));
    }

    @Test
    @DisplayName("계산해도 저장된 데이터가 바뀌지 않는다")
    void preview_doesNotChangeData() throws Exception {
        long first = addItem(userId, "TOP", 10_000, true);
        long second = addItem(userId, "SHOES", 20_000, false);
        addCoupon("small", 3_000, null);
        addOwnedCoupon("생일 할인", 4_000, 10_000);
        List<String> before = allRows();

        preview(userId, List.of(first, second)).andExpect(status().isOk());
        preview(userId, List.of(second)).andExpect(status().isOk());
        preview(userId, List.of(first, 999_999L)).andExpect(status().isNotFound());

        assertThat(before).isNotEmpty();
        assertThat(allRows()).isEqualTo(before);
    }

    @Test
    @DisplayName("Swagger 문서에 요청 제한, null일 수 있는 응답 값, 에러가 나온다")
    void preview_documented() throws Exception {
        String operation = "$.paths['" + PATH + "'].post";
        String request = "$.components.schemas.CombinationPreviewRequest";
        String response = "$.components.schemas.CombinationPreviewResponse.properties";
        mockMvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath(operation + ".operationId").value("previewCombination"))
                .andExpect(jsonPath(operation + ".summary").isNotEmpty())
                .andExpect(jsonPath(operation + ".parameters").doesNotExist())
                .andExpect(jsonPath(operation + ".responses['200']").exists())
                .andExpect(jsonPath(operation + ".responses['400']").exists())
                .andExpect(jsonPath(operation + ".responses['401']").exists())
                .andExpect(jsonPath(operation + ".responses['404']").exists())
                .andExpect(jsonPath(request + ".required[0]").value("wishlistItemIds"))
                .andExpect(jsonPath(request + ".properties.wishlistItemIds.maxItems").value(500))
                .andExpect(
                        jsonPath(response + ".remainingBudget.type")
                                .value(containsInAnyOrder("integer", "null")))
                .andExpect(jsonPath(response + ".cartCoupon.oneOf[1].type").value("null"))
                .andExpect(jsonPath(response + ".gradeDiscountAmount.format").value("int64"))
                .andExpect(jsonPath(response + ".cartCouponDiscountAmount.format").value("int64"));
    }

    private String wishlist() throws Exception {
        return mockMvc.perform(
                        get("/api/v1/wishlist-items")
                                .header(HttpHeaders.AUTHORIZATION, bearer(userId)))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
    }

    private static Map<Integer, Integer> expectedPrices(String response, String idField) {
        List<Map<String, Integer>> items = JsonPath.read(response, "$.items");
        return items.stream()
                .collect(
                        Collectors.toMap(
                                item -> item.get(idField), item -> item.get("expectedPrice")));
    }

    private static Object sumOfExpectedPrices(Map<String, Object> combination) {
        List<Integer> prices = JsonPath.read(combination, "$.items[*].expectedPrice");
        return prices.stream().mapToInt(Integer::intValue).sum();
    }

    /** 추천 조합에만 있는 필드를 뺀다. */
    private static Map<String, Object> withoutRecommendationOnly(Map<String, Object> combination) {
        Map<String, Object> copy = new HashMap<>(combination);
        copy.keySet()
                .removeAll(
                        List.of(
                                "kind",
                                "belowLowestPriceCount",
                                "itemCountAfterCouponEnds",
                                "categoryCountAfterCouponEnds"));
        return copy;
    }

    /** 모든 테이블의 행을 글자로 읽는다. */
    private List<String> allRows() {
        return jdbc
                .queryForList(
                        "select table_name from information_schema.tables"
                                + " where table_schema = 'public' and table_type = 'BASE TABLE'"
                                + " order by table_name",
                        String.class)
                .stream()
                .flatMap(this::rowsOf)
                .toList();
    }

    private Stream<String> rowsOf(String table) {
        return jdbc
                .queryForList(
                        "select t::text from \"%s\" t order by 1".formatted(table), String.class)
                .stream()
                .map(row -> table + row);
    }

    private String previewed(Long userId, List<? extends Number> ids) throws Exception {
        return preview(userId, ids)
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
    }

    private ResultActions preview(Long userId, List<? extends Number> ids) throws Exception {
        return mockMvc.perform(
                post(PATH)
                        .header(HttpHeaders.AUTHORIZATION, bearer(userId))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"wishlistItemIds\": " + ids + "}"));
    }

    private String bearer(Long userId) {
        return "Bearer " + accessTokenIssuer.issue(userId).value();
    }

    private Long createUser(int budget) {
        return jdbc.queryForObject(
                "insert into users (budget, created_at, updated_at)"
                        + " values (?, now(), now()) returning id",
                Long.class,
                budget);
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

    private void addCoupon(String code, int discountAmount, Integer minCount) {
        jdbc.update(
                "insert into cart_coupons (event_id, code, min_count, discount_amount,"
                        + " is_stackable, valid_from, valid_until, collected_at, created_at, updated_at)"
                        + " select id, ?, ?, ?, true, starts_at, ends_at, now(), now(), now()"
                        + " from events",
                code,
                minCount,
                discountAmount);
    }

    private void addOwnedCoupon(String name, int discountAmount, int minAmount) {
        jdbc.update(
                "insert into owned_coupons (user_id, name, discount_amount, min_amount,"
                        + " valid_until, created_at, updated_at)"
                        + " values (?, ?, ?, ?, current_date + 30, now(), now())",
                userId,
                name,
                discountAmount,
                minAmount);
    }
}
