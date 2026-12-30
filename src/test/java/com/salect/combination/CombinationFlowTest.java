package com.salect.combination;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasEntry;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.salect.TestcontainersConfiguration;
import com.salect.auth.service.AccessTokenIssuer;
import com.salect.combination.domain.CombinationKind;
import com.salect.combination.domain.RecommendationStatus;
import com.salect.global.util.KoreanDate;
import com.salect.support.Concurrently;
import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.Callable;
import java.util.stream.IntStream;
import java.util.stream.LongStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.ResultMatcher;

/** 추천 조합 조회를 HTTP 요청부터 실제 PostgreSQL까지 이어서 확인한다. */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@Sql(statements = "truncate users, products, events restart identity cascade")
class CombinationFlowTest {

    private static final String PATH = "/api/v1/combinations/recommendations";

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
    @DisplayName("저장된 예산·상품·가격 기록·쿠폰으로 세 조합을 계산하고, 여러 번 불러도 결과가 같다")
    void recommendations_useSavedData() throws Exception {
        long bag = addItem(userId, "BAG", 40_000, true);
        long top = addItem(userId, "TOP", 50_000, false);
        long shoes = addItem(userId, "SHOES", 45_000, false);
        long cap = addItem(userId, "ACCESSORY", 15_000, false);
        addPriceRecord(top, 60_000, 1);
        addPriceRecord(top, 100_000, 2);
        addItem(createUser(100_000), "PANTS", 1_000, true);
        addCoupon("small", 3_000, null);
        addCoupon("three-items", 5_000, 3);

        String first =
                recommend(userId)
                        .andExpect(status().isOk())
                        .andExpect(jsonPath("$.status").value("RECOMMENDED"))
                        .andExpect(jsonPath("$.budget").value(100_000))
                        .andExpect(jsonPath("$.wishlist.itemCount").value(4))
                        .andExpect(jsonPath("$.wishlist.paymentAmount").value(145_000))
                        .andExpect(jsonPath("$.wishlist.remainingBudget").value(-45_000))
                        .andExpect(jsonPath("$.cheapestSalePrice").value(15_000))
                        .andExpect(jsonPath("$.isCartCouponAvailable").value(true))
                        .andExpect(jsonPath("$.isSameForAllKinds").value(false))
                        // 60,000원보다 17% 싼 TOP이 먼저 들어가고, 셋이 되면 5,000원 쿠폰으로 예산에 든다
                        .andExpect(ids(0, bag, cap, top))
                        .andExpect(jsonPath("$.combinations[0].paymentAmount").value(100_000))
                        .andExpect(jsonPath("$.combinations[0].cartCoupon.minCount").value(3))
                        // 기록된 최저가 60,000원보다 싼 TOP은 첫 조합에만 있다
                        .andExpect(jsonPath("$.combinations[0].belowLowestPriceCount").value(1))
                        .andExpect(jsonPath("$.combinations[1].belowLowestPriceCount").value(0))
                        // 수와 할인액이 같으면 덜 내는 쪽
                        .andExpect(ids(1, bag, cap, shoes))
                        .andExpect(jsonPath("$.combinations[1].paymentAmount").value(95_000))
                        // 분류 수가 같으면 덜 내는 쪽이 아니라 할인율이 높은 쪽
                        .andExpect(ids(2, bag, cap, top))
                        .andReturn()
                        .getResponse()
                        .getContentAsString();

        String second = recommend(userId).andReturn().getResponse().getContentAsString();
        assertThat(withoutTime(second)).isEqualTo(withoutTime(first));
    }

    @Test
    @DisplayName("상품 쿠폰은 아낀 금액에 넣지 않고 상품의 쿠폰 적용가로 주며, 쿠폰이 없는 상품은 null이다")
    void recommendations_productCoupon_isReturnedAsItemPrice() throws Exception {
        addItem(userId, "TOP", 15_000, false);
        long discounted = addItem(userId, "SHOES", 20_000, false);
        jdbc.update("update wishlist_items set coupon_price = 14000 where id = ?", discounted);

        // 나중에 담은 상품이 앞이다
        recommend(userId)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.cheapestSalePrice").value(14_000))
                .andExpect(jsonPath("$.combinations[0].paymentAmount").value(29_000))
                .andExpect(jsonPath("$.combinations[0].savedAmount").value(0))
                .andExpect(jsonPath("$.combinations[0].productCouponDiscountAmount").doesNotExist())
                .andExpect(jsonPath("$.combinations[0].items[0].salePrice").value(20_000))
                .andExpect(jsonPath("$.combinations[0].items[0].couponPrice").value(14_000))
                .andExpect(jsonPath("$.combinations[0].items[1]", hasEntry("couponPrice", null)));
    }

    @Test
    @DisplayName("다른 회원이 더 나중에 본 가격이 있으면 그 가격으로 추천한다")
    void recommendations_priceChangedByOther_usesLatestPrice() throws Exception {
        long item = addItem(userId, "TOP", 159_000, false);
        jdbc.update(
                "insert into product_prices (product_id, sale_price, priced_at, changed_at)"
                        + " select product_id, 13900, priced_at + interval '1 second',"
                        + " priced_at + interval '1 second' from wishlist_items where id = ?",
                item);

        recommend(userId)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.wishlist.paymentAmount").value(13_900))
                .andExpect(jsonPath("$.combinations[0].paymentAmount").value(13_900))
                .andExpect(jsonPath("$.combinations[0].items[0].salePrice").value(13_900));
    }

    @Test
    @DisplayName("탈퇴한 회원의 토큰이면 401(A001)이다")
    void recommendations_withdrawnUser_isUnauthorized() throws Exception {
        mockMvc.perform(
                        delete("/api/v1/users/me")
                                .header(HttpHeaders.AUTHORIZATION, bearer(userId)))
                .andExpect(status().isOk());

        recommend(userId)
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("A001"));
    }

    @Test
    @DisplayName("상품 500개, 행사 쿠폰 50장, 보유 쿠폰 100장을 동시에 10번 조회해도 모두 200이고, 하나는 1초 안에 끝난다")
    void recommendations_fullWishlist_handlesConcurrentRequests() throws Exception {
        jdbc.update("update users set budget = 100000000 where id = ?", userId);
        for (int i = 0; i < 500; i++) {
            addItem(
                    userId,
                    i % 2 == 0 ? "TOP" : "SHOES",
                    1_000_001 + 397_123 * i % 90_000_000,
                    false);
        }
        for (int i = 1; i <= 50; i++) {
            addCoupon("coupon-" + i, 100_000 * i, i % 25 + 1);
        }

        addDistinctOwnedCoupons();
        jdbc.update("update users set musinsa_grade = 7 where id = ?", userId);

        assertFast();

        Callable<Object> request = () -> recommend(userId).andReturn().getResponse().getStatus();
        @SuppressWarnings("unchecked")
        Callable<Object>[] requests =
                IntStream.range(0, 10).mapToObj(i -> request).toArray(Callable[]::new);
        assertThat(Concurrently.run(requests)).hasSize(10).containsOnly(200);
    }

    @Test
    @DisplayName("모든 조합을 보는 상품 20개에 조건이 다른 보유 쿠폰 100장이 있어도 1초 안에 끝난다")
    void recommendations_exhaustiveSearch_isFast() throws Exception {
        jdbc.update("update users set musinsa_grade = 7 where id = ?", userId);
        jdbc.update("update users set budget = 1000000 where id = ?", userId);
        for (int i = 0; i < 20; i++) {
            addItem(userId, "TOP", 20_100 + 3_700 * i, false);
        }
        for (int i = 1; i <= 10; i++) {
            addCoupon("coupon-" + i, 600 * i, i);
        }
        addDistinctOwnedCoupons();

        assertFast();
    }

    @Test
    @DisplayName("상품 500개에서 두 목적의 행사 쿠폰이 서로 다른 때에 끝나 두 번 다시 계산해도 1초 안에 끝난다")
    void recommendations_fullWishlistAfterCouponEnds_isFast() throws Exception {
        jdbc.update("update users set musinsa_grade = 7, budget = 10000000 where id = ?", userId);
        for (int i = 0; i < 499; i++) {
            addItem(userId, "TOP", 90_001 + 37 * i, false);
        }
        addItem(userId, "SHOES", 75_000_000, false);
        addEndingCoupon("count", 1_000_000, null, 50, 1);
        addEndingCoupon("variety", 73_000_000, 75_000_000, null, 2);
        addDistinctOwnedCoupons();

        assertFast();
        assertCountsAfterCouponEnds();
    }

    @Test
    @DisplayName("모든 조합을 보는 상품 20개에서 두 번 다시 계산해도 1초 안에 끝난다")
    void recommendations_exhaustiveSearchAfterCouponEnds_isFast() throws Exception {
        jdbc.update("update users set musinsa_grade = 7, budget = 300000 where id = ?", userId);
        for (int i = 0; i < 19; i++) {
            addItem(userId, "TOP", 20_100 + 3_700 * i, false);
        }
        addItem(userId, "SHOES", 1_250_000, false);
        addEndingCoupon("count", 70_000, null, 8, 1);
        addEndingCoupon("variety", 1_190_000, 1_250_000, null, 2);
        addDistinctOwnedCoupons();

        assertFast();
        assertCountsAfterCouponEnds();
    }

    @Test
    @DisplayName("만료된 보유 쿠폰과 남의 보유 쿠폰은 쓰지 않고, 만료일 당일의 쿠폰은 쓴다")
    void recommendations_ownedCoupons_areOwnAndUsable() throws Exception {
        addItem(userId, "TOP", 50_000, false);
        addOwnedCoupon(userId, "지난 쿠폰", 9_000, -1);
        addOwnedCoupon(createUser(100_000), "남의 쿠폰", 8_000, 1);

        recommend(userId)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.combinations[0].paymentAmount").value(50_000))
                .andExpect(jsonPath("$.combinations[0].cartCoupon").isEmpty());

        addOwnedCoupon(userId, "오늘까지 쿠폰", 1_000, 0);

        recommend(userId)
                .andExpect(jsonPath("$.combinations[0].paymentAmount").value(49_000))
                .andExpect(jsonPath("$.combinations[0].cartCoupon.source").value("OWNED"))
                .andExpect(jsonPath("$.combinations[0].cartCoupon.name").value("오늘까지 쿠폰"))
                .andExpect(jsonPath("$.combinations[0].cartCoupon.collectedAt").isEmpty())
                .andExpect(jsonPath("$.isCartCouponAvailable").value(false));
    }

    @Test
    @DisplayName("Swagger 문서에 상태와 조합 종류의 뜻, null일 수 있는 값이 나온다")
    void recommendations_documented() throws Exception {
        String operation = "$.paths['" + PATH + "'].get";
        String schemas = "$.components.schemas.";
        ResultActions docs = mockMvc.perform(get("/v3/api-docs")).andExpect(status().isOk());
        for (RecommendationStatus value : RecommendationStatus.values()) {
            docs.andExpect(
                    jsonPath(operation + ".description").value(containsString(value.name())));
        }
        for (CombinationKind value : CombinationKind.values()) {
            docs.andExpect(
                    jsonPath(operation + ".description").value(containsString(value.name())));
        }
        for (String property : new String[] {"name", "collectedAt"}) {
            docs.andExpect(
                    jsonPath(schemas + "AppliedCartCouponResponse.properties." + property + ".type")
                            .value(containsInAnyOrder("string", "null")));
        }
        docs.andExpect(
                        jsonPath(schemas + "AppliedCartCouponResponse.properties.source.enum")
                                .value(contains("EVENT", "OWNED")))
                .andExpect(
                        jsonPath(schemas + "CombinationItemResponse.properties.expectedPrice")
                                .exists());
        docs.andExpect(jsonPath(operation + ".parameters").doesNotExist())
                .andExpect(
                        jsonPath(operation + ".responses['200'].content['application/json']")
                                .exists())
                .andExpect(jsonPath(operation + ".responses['401']").exists())
                .andExpect(
                        jsonPath(
                                        schemas
                                                + "CombinationRecommendationsResponse"
                                                + ".properties.budget.type")
                                .value(containsInAnyOrder("integer", "null")))
                .andExpect(
                        jsonPath(schemas + "CombinationResponse.properties.paymentAmount.format")
                                .value("int64"));
        for (String schema :
                new String[] {
                    "CombinationResponse", "CombinationPreviewResponse", "SavedCombinationResponse"
                }) {
            docs.andExpect(
                    jsonPath(schemas + schema + ".properties.productCouponDiscountAmount")
                            .doesNotExist());
        }
        for (String schema :
                new String[] {"CombinationItemResponse", "SampleCombinationItemResponse"}) {
            docs.andExpect(
                    jsonPath(schemas + schema + ".properties.couponPrice.type")
                            .value(containsInAnyOrder("integer", "null")));
        }
        for (String property : new String[] {"gradeDiscountAmount", "cartCouponDiscountAmount"}) {
            docs.andExpect(
                            jsonPath(
                                            schemas
                                                    + "CombinationResponse.properties."
                                                    + property
                                                    + ".format")
                                    .value("int64"))
                    .andExpect(
                            jsonPath(schemas + "SampleCombinationResponse.properties." + property)
                                    .doesNotExist());
        }
        for (String property :
                new String[] {"itemCountAfterCouponEnds", "categoryCountAfterCouponEnds"}) {
            docs.andExpect(
                    jsonPath(schemas + "CombinationResponse.properties." + property + ".type")
                            .value(containsInAnyOrder("integer", "null")));
        }
        for (String property :
                new String[] {
                    "belowLowestPriceCount",
                    "itemCountAfterCouponEnds",
                    "categoryCountAfterCouponEnds"
                }) {
            docs.andExpect(jsonPath(operation + ".description").value(containsString(property)));
            for (String schema :
                    new String[] {
                        "CombinationPreviewResponse",
                        "SampleCombinationResponse",
                        "SavedCombinationResponse"
                    }) {
                docs.andExpect(
                        jsonPath(schemas + schema + ".properties." + property).doesNotExist());
            }
        }
        docs.andExpect(
                jsonPath(schemas + "CombinationResponse" + ".properties.cartCoupon.oneOf[1].type")
                        .value("null"));
    }

    /** 첫 요청에만 드는 준비 시간은 재지 않는다. */
    private void assertFast() throws Exception {
        recommend(createUser(1)).andExpect(status().isOk());

        Instant start = Instant.now();
        recommend(userId)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("RECOMMENDED"));
        assertThat(Duration.between(start, Instant.now())).isLessThan(Duration.ofSeconds(1));
    }

    /** 최다 구매와 최다 종류의 쿠폰이 달라 실제로 두 번 다시 계산했는지 본다. SHOES는 뒤의 쿠폰이 있어야 담을 수 있다. */
    private void assertCountsAfterCouponEnds() throws Exception {
        recommend(userId)
                .andExpect(jsonPath("$.combinations[1].cartCoupon.minCount").isNumber())
                .andExpect(jsonPath("$.combinations[1].itemCountAfterCouponEnds").isNumber())
                .andExpect(jsonPath("$.combinations[2].cartCoupon.minAmount").isNumber())
                .andExpect(jsonPath("$.combinations[2].cartCoupon.source").value("EVENT"))
                .andExpect(jsonPath("$.combinations[2].categoryCountAfterCouponEnds").value(1));
    }

    private static ResultMatcher ids(int index, long... ids) {
        return jsonPath("$.combinations[%d].items[*].wishlistItemId".formatted(index))
                .value(
                        contains(
                                LongStream.of(ids)
                                        .mapToObj(id -> (int) id)
                                        .toArray(Integer[]::new)));
    }

    private static String withoutTime(String response) {
        return response.replaceFirst("\"calculatedAt\":\"[^\"]+\"", "");
    }

    private ResultActions recommend(Long userId) throws Exception {
        return mockMvc.perform(get(PATH).header(HttpHeaders.AUTHORIZATION, bearer(userId)));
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

    /** 나중에 넣은 상품이 더 최근에 담은 상품이다. */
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

    private void addPriceRecord(long itemId, int salePrice, int daysAgo) {
        jdbc.update(
                "insert into price_records (id, product_id, sale_price, source, captured_on)"
                        + " select gen_random_uuid(), product_id, ?, 'USER_CAPTURE', current_date - ?"
                        + " from wishlist_items where id = ?",
                salePrice,
                daysAgo,
                itemId);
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

    private void addEndingCoupon(
            String code, int discountAmount, Integer minAmount, Integer minCount, int daysLeft) {
        jdbc.update(
                "insert into cart_coupons (event_id, code, min_amount, min_count, discount_amount,"
                        + " is_stackable, valid_from, valid_until, collected_at, created_at, updated_at)"
                        + " select id, ?, ?, ?, ?, true, starts_at, now() + ? * interval '1 day',"
                        + " now(), now(), now() from events",
                code,
                minAmount,
                minCount,
                discountAmount,
                daysLeft);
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

    /** 만료일은 한국 날짜로 오늘에서 daysLeft일 뒤다. */
    private void addOwnedCoupon(Long ownerId, String name, int discountAmount, int daysLeft) {
        jdbc.update(
                "insert into owned_coupons (user_id, name, discount_amount, valid_until,"
                        + " created_at, updated_at) values (?, ?, ?, ?, now(), now())",
                ownerId,
                name,
                discountAmount,
                KoreanDate.of(Instant.now()).plusDays(daysLeft));
    }
}
