package com.salect.purchase;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.salect.TestcontainersConfiguration;
import com.salect.auth.service.AccessTokenIssuer;
import jakarta.persistence.EntityManagerFactory;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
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

/** 조합을 들고 구매하러 갔다가 답하고, 예산이 끝나고, 탈퇴하는 것까지 HTTP 요청부터 실제 PostgreSQL까지 이어서 확인한다. */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@Sql(statements = "truncate users, products, events restart identity cascade")
class PurchaseFlowTest {

    private static final String PATH = "/api/v1/purchases";
    private static final String COMBINATIONS = "/api/v1/combinations";
    private static final String ME = "/api/v1/users/me";

    @Autowired private MockMvc mockMvc;
    @Autowired private AccessTokenIssuer accessTokenIssuer;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private EntityManagerFactory entityManagerFactory;

    private Long userId;

    @BeforeEach
    void setUp() {
        userId = createUser();
    }

    @Test
    @DisplayName("추천 조합, 직접 고른 조합, 저장한 조합으로 구매하러 가면 저장하지 않았어도 금액과 상품이 조합 응답과 같게 기록된다")
    void create_everyCombination_matchesResponse() throws Exception {
        addItem(userId, "BAG", 40_000, true);
        long top = addItem(userId, "TOP", 50_001, false);
        long shoes = addItem(userId, "SHOES", 42_999, false);
        addItem(userId, "ACCESSORY", 15_000, false);
        jdbc.update("update wishlist_items set coupon_price = 43210 where category = 'TOP'");
        jdbc.update("update users set musinsa_grade = 5 where id = ?", userId);
        jdbc.update(
                "insert into owned_coupons (user_id, name, discount_amount, valid_until,"
                        + " created_at, updated_at)"
                        + " values (?, '생일 할인', 3000, current_date + 30, now(), now())",
                userId);
        List<Map<String, Object>> recommended =
                JsonPath.read(read(send(get(COMBINATIONS + "/recommendations"))), "$.combinations");
        assertThat(recommended).hasSize(3);
        Map<String, Object> custom =
                JsonPath.read(
                        read(
                                send(
                                        post(COMBINATIONS + "/preview"),
                                        "{\"wishlistItemIds\": [%d, %d]}".formatted(top, shoes))),
                        "$");
        Map<String, Object> saved =
                JsonPath.read(
                        read(send(post(COMBINATIONS), body("VARIETY", List.of(shoes, top)))), "$");
        jdbc.update("delete from saved_combinations");

        for (Map<String, Object> combination : recommended) {
            assertRecordedAs(combination, (String) combination.get("kind"));
        }
        assertRecordedAs(custom, "CUSTOM");
        assertRecordedAs(saved, "VARIETY");
        assertThat(count("saved_combinations")).isZero();
    }

    @ParameterizedTest
    @ValueSource(strings = {"AS_PLANNED", "DIFFERENT"})
    @DisplayName("샀다고 답하면 예산을 정하기 전으로 돌아가고, 새 예산을 정한 뒤 같은 답을 다시 보내도 그대로다")
    void answer_endsBudgetOnce(String answer) throws Exception {
        long item = addItem(userId, "TOP", 10_000, false);
        send(put(ME + "/budget"), "{\"budget\": 90000}")
                .andExpect(jsonPath("$.budgetUpdatedAt").isNotEmpty());
        String update = PATH + "/" + create("CUSTOM", List.of(item));

        send(patch(update), "{\"answer\": \"%s\"}".formatted(answer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.answer").value(answer))
                .andExpect(jsonPath("$.answeredAt").isNotEmpty())
                .andExpect(jsonPath("$.budget").value(90_000));

        send(get(PATH)).andExpect(jsonPath("$.purchases").isEmpty());
        send(get(ME))
                .andExpect(jsonPath("$.budget").isEmpty())
                .andExpect(jsonPath("$.budgetUpdatedAt").isEmpty());
        send(get(COMBINATIONS + "/recommendations"))
                .andExpect(jsonPath("$.status").value("BUDGET_REQUIRED"))
                .andExpect(jsonPath("$.combinations").isEmpty());

        send(put(ME + "/budget"), "{\"budget\": 70000}").andExpect(status().isOk());
        send(patch(update), "{\"answer\": \"%s\"}".formatted(answer)).andExpect(status().isOk());
        send(get(ME)).andExpect(jsonPath("$.budget").value(70_000));
        send(get(COMBINATIONS + "/recommendations"))
                .andExpect(jsonPath("$.status").value("RECOMMENDED"));
    }

    @Test
    @DisplayName("다시 보지 않기를 켜면 목록에 남되 isPromptHidden이 true이고, 같은 조합으로 다시 가면 200과 함께 다시 묻는다")
    void hidePrompt_thenGoAgain_asksAgain() throws Exception {
        List<Long> items = List.of(addItem(userId, "TOP", 10_000, false));
        Integer id = create("CUSTOM", items);

        send(patch(PATH + "/" + id), "{\"isPromptHidden\": true}").andExpect(status().isOk());
        send(get(PATH))
                .andExpect(jsonPath("$.purchases[0].id").value(id))
                .andExpect(jsonPath("$.purchases[0].isPromptHidden").value(true))
                .andExpect(jsonPath("$.purchases[0].answer").isEmpty());

        send(post(PATH), body("CUSTOM", items))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(id))
                .andExpect(jsonPath("$.isPromptHidden").value(false));
    }

    @Test
    @DisplayName("남의 기록은 보이지 않고, 답하면 G001이며, 남의 상품으로 기록하면 W001이다")
    void otherUser_cannotAccess() throws Exception {
        long item = addItem(userId, "TOP", 10_000, false);
        Integer id = create("CUSTOM", List.of(item));
        Long owner = userId;
        userId = createUser();

        send(get(PATH)).andExpect(jsonPath("$.purchases").isEmpty());
        for (String request :
                List.of("{\"answer\": \"AS_PLANNED\"}", "{\"isPromptHidden\": true}")) {
            send(patch(PATH + "/" + id), request)
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.code").value("G001"));
        }
        send(post(PATH), body("CUSTOM", List.of(item)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("W001"));

        userId = owner;
        send(get(PATH)).andExpect(jsonPath("$.purchases[0].isPromptHidden").value(false));
        send(get(ME)).andExpect(jsonPath("$.budget").value(100_000));
    }

    @Test
    @DisplayName("탈퇴하면 답한 기록까지 지워지고 다른 회원의 기록은 남으며, 그 토큰은 A001이다")
    void withdraw_withPurchases_deletesAll() throws Exception {
        long first = addItem(userId, "TOP", 10_000, false);
        long second = addItem(userId, "SHOES", 10_000, false);
        Integer answered = create("CUSTOM", List.of(first));
        send(patch(PATH + "/" + answered), "{\"answer\": \"AS_PLANNED\"}")
                .andExpect(status().isOk());
        create("CUSTOM", List.of(first, second));
        Long withdrawn = userId;
        userId = createUser();
        create("CUSTOM", List.of(addItem(userId, "TOP", 10_000, false)));
        Long other = userId;
        userId = withdrawn;

        send(delete(ME)).andExpect(status().isOk());

        assertThat(jdbc.queryForList("select user_id from purchases", Long.class))
                .containsExactly(other);
        assertThat(count("purchase_items")).isEqualTo(1);
        for (ResultActions response :
                List.of(
                        send(get(PATH)),
                        send(post(PATH), body("CUSTOM", List.of(first))),
                        send(patch(PATH + "/" + answered), "{\"answer\": \"AS_PLANNED\"}"))) {
            response.andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.code").value("A001"));
        }
    }

    @Test
    @DisplayName("기록이 1개일 때와 10개일 때 목록의 쿼리 수가 같다")
    void getPurchases_queryCount_isConstant() throws Exception {
        List<Long> items =
                Stream.generate(() -> addItem(userId, "TOP", 10_000, false)).limit(10).toList();
        create("CUSTOM", items);
        long queriesForOne = countQueriesOfList(1);
        for (int count = 1; count < 10; count++) {
            create("CUSTOM", items.subList(0, count));
        }

        assertThat(queriesForOne).isPositive();
        assertThat(countQueriesOfList(10)).isEqualTo(queriesForOne);
    }

    @Test
    @DisplayName("Swagger 문서에 201과 200, 에러, null일 수 있는 값, 앱이 알아야 할 처리가 나온다")
    void purchases_documented() throws Exception {
        String create = "$.paths['" + PATH + "'].post";
        String list = "$.paths['" + PATH + "'].get";
        String update = "$.paths['" + PATH + "/{purchaseId}'].patch";
        String schemas = "$.components.schemas.";
        ResultActions docs = mockMvc.perform(get("/v3/api-docs")).andExpect(status().isOk());
        for (String code : List.of("201", "200")) {
            docs.andExpect(
                    jsonPath(create + ".responses['" + code + "'].content..['$ref']")
                            .value("#/components/schemas/PurchaseResponse"));
        }
        docs.andExpect(jsonPath(create + ".responses['400']..code").value("C001"))
                .andExpect(jsonPath(create + ".responses['401']").exists())
                .andExpect(jsonPath(create + ".responses['404']..code").value("W001"))
                .andExpect(jsonPath(update + ".responses['400']..code").value("C001"))
                .andExpect(jsonPath(update + ".responses['404']..code").value("G001"))
                .andExpect(jsonPath(list + ".tags[0]").value("Purchase"))
                .andExpect(jsonPath(list + ".description").value(containsString("첫 번째")))
                .andExpect(jsonPath(update + ".description").value(containsString("아직이에요")))
                .andExpect(jsonPath(update + ".description").value(containsString("budget")))
                .andExpect(
                        jsonPath(schemas + "PurchaseItemResponse.properties.wishlistItemId.type")
                                .value(containsInAnyOrder("integer", "null")))
                .andExpect(
                        jsonPath(schemas + "PurchaseUpdateRequest.properties.answer.type")
                                .value(containsInAnyOrder("string", "null")))
                .andExpect(jsonPath(schemas + "PurchaseUpdateRequest.required").doesNotExist())
                .andExpect(
                        jsonPath(schemas + "UserResponse.properties.budgetUpdatedAt.type")
                                .value(containsInAnyOrder("string", "null")));
        for (String field : List.of("answer", "answeredAt")) {
            docs.andExpect(
                    jsonPath(schemas + "PurchaseResponse.properties." + field + ".type")
                            .value(containsInAnyOrder("string", "null")));
        }
    }

    /** 조합 응답에 있는 상품으로 구매하러 가면 201이고, 금액과 상품이 조합 응답과 같은지 본다. */
    private void assertRecordedAs(Map<String, Object> combination, String kind) throws Exception {
        List<Integer> ids = JsonPath.read(combination, "$.items[*].wishlistItemId");
        Map<String, Object> purchase =
                JsonPath.read(
                        read(send(post(PATH), body(kind, ids)).andExpect(status().isCreated())),
                        "$");
        assertThat(purchase)
                .containsEntry("kind", kind)
                .containsEntry("budget", 100_000)
                .containsEntry("paymentAmount", combination.get("paymentAmount"))
                .containsEntry("savedAmount", combination.get("savedAmount"))
                .containsEntry("items", combination.get("items"));
        assertThat(JsonPath.<List<Map<String, Object>>>read(read(send(get(PATH))), "$.purchases"))
                .contains(purchase);
        jdbc.update("delete from purchases");
    }

    private Integer create(String kind, List<Long> ids) throws Exception {
        return JsonPath.read(
                read(send(post(PATH), body(kind, ids)).andExpect(status().isCreated())), "$.id");
    }

    private long countQueriesOfList(int expectedCount) throws Exception {
        Statistics statistics = entityManagerFactory.unwrap(SessionFactory.class).getStatistics();
        statistics.setStatisticsEnabled(true);
        statistics.clear();
        send(get(PATH))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.purchases.length()").value(expectedCount));
        long count = statistics.getPrepareStatementCount();
        statistics.setStatisticsEnabled(false);
        return count;
    }

    private static String body(String kind, List<? extends Number> ids) {
        return "{\"kind\": \"%s\", \"wishlistItemIds\": %s}".formatted(kind, ids);
    }

    private ResultActions send(MockHttpServletRequestBuilder request, String body)
            throws Exception {
        return send(request.contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private ResultActions send(MockHttpServletRequestBuilder request) throws Exception {
        return mockMvc.perform(
                request.header(
                        HttpHeaders.AUTHORIZATION,
                        "Bearer " + accessTokenIssuer.issue(userId).value()));
    }

    private static String read(ResultActions response) throws Exception {
        return response.andReturn().getResponse().getContentAsString();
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
