package com.salect.combination;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.salect.TestcontainersConfiguration;
import com.salect.auth.service.AccessTokenIssuer;
import com.salect.combination.domain.CombinationKind;
import com.salect.combination.domain.RecommendationStatus;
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
                        // 수와 할인액이 같으면 덜 내는 쪽
                        .andExpect(ids(1, bag, cap, shoes))
                        .andExpect(jsonPath("$.combinations[1].paymentAmount").value(95_000))
                        .andExpect(ids(2, bag, cap, shoes))
                        .andReturn()
                        .getResponse()
                        .getContentAsString();

        String second = recommend(userId).andReturn().getResponse().getContentAsString();
        assertThat(withoutTime(second)).isEqualTo(withoutTime(first));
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
    @DisplayName("상품 500개와 쿠폰 50장을 동시에 10번 조회해도 모두 200이고, 하나는 3초 안에 끝난다")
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

        Instant start = Instant.now();
        recommend(userId).andExpect(status().isOk());
        assertThat(Duration.between(start, Instant.now())).isLessThan(Duration.ofSeconds(3));

        Callable<Object> request = () -> recommend(userId).andReturn().getResponse().getStatus();
        @SuppressWarnings("unchecked")
        Callable<Object>[] requests =
                IntStream.range(0, 10).mapToObj(i -> request).toArray(Callable[]::new);
        assertThat(Concurrently.run(requests)).hasSize(10).containsOnly(200);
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
                                .value("int64"))
                .andExpect(
                        jsonPath(
                                        schemas
                                                + "CombinationResponse"
                                                + ".properties.cartCoupon.oneOf[1].type")
                                .value("null"));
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
}
