package com.salect.coupon;

import static java.util.stream.Collectors.joining;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.salect.TestcontainersConfiguration;
import com.salect.auth.service.TokenService;
import com.salect.global.util.KoreanDate;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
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
import org.springframework.test.web.servlet.ResultMatcher;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/** 쿠폰을 추가해 탈퇴로 지워지기까지를 HTTP 요청부터 실제 PostgreSQL까지 이어서 확인한다. */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@Sql(statements = "truncate users, signup_tickets, social_unlink_tasks restart identity cascade")
class OwnedCouponFlowTest {

    private static final String PATH = "/api/v1/owned-coupons";

    // 자정에 걸쳐 실행돼도 결과가 같도록 오늘에서 넉넉히 떨어진 날짜를 쓴다
    private static final LocalDate USABLE = KoreanDate.of(Instant.now()).plusDays(30);
    private static final LocalDate EXPIRED = KoreanDate.of(Instant.now()).minusDays(30);

    @Autowired private MockMvc mockMvc;
    @Autowired private TokenService tokenService;
    @Autowired private JdbcTemplate jdbc;

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    @DisplayName("일반 회원과 데모 회원이 추가·조회·수정·삭제하고, 탈퇴하면 쿠폰이 남지 않으며 추가는 401이다")
    void ownedCoupons_wholeFlow(boolean isDemo) throws Exception {
        String token = createUserToken(isDemo);
        String otherToken = createUserToken(false);
        int usableId = add(token, USABLE);
        int expiredId = add(token, EXPIRED);
        add(token, EXPIRED);

        call(token, get(PATH))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.usable.length()").value(1))
                .andExpect(jsonPath("$.usable[0].validUntil").value(USABLE.toString()))
                .andExpect(jsonPath("$.expired.length()").value(2));
        call(otherToken, get(PATH))
                .andExpect(jsonPath("$.usable").isEmpty())
                .andExpect(jsonPath("$.expired").isEmpty());
        call(otherToken, json(put(PATH + "/" + usableId), body(USABLE)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("P001"));
        call(otherToken, deleteIds(usableId)).andExpect(status().isNoContent());

        call(token, json(put(PATH + "/" + expiredId), body(USABLE))).andExpect(status().isOk());
        call(token, deleteIds(expiredIds(token))).andExpect(status().isNoContent());
        call(token, get(PATH))
                .andExpect(jsonPath("$.usable.length()").value(2))
                .andExpect(jsonPath("$.expired").isEmpty());
        call(token, deleteIds(usableId)).andExpect(status().isNoContent());
        call(token, get(PATH))
                .andExpect(jsonPath("$.usable.length()").value(1))
                .andExpect(jsonPath("$.usable[0].id").value(expiredId));

        call(token, delete("/api/v1/users/me")).andExpect(status().isOk());
        assertThat(jdbc.queryForObject("select count(*) from owned_coupons", Integer.class))
                .isZero();
        call(token, json(post(PATH), body(USABLE)))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("A001"));
    }

    @Test
    @DisplayName("이름과 최소 상품 수가 저장·수정되고, 0으로 보낸 최소 조건은 없음(null)으로 저장되고 나온다")
    void ownedCoupons_nameAndMinimums_areStored() throws Exception {
        String token = createUserToken(false);
        String body =
                "{\"name\": \"%s\", \"discountAmount\": 5000, \"minAmount\": %d,"
                        + " \"minCount\": %d, \"validUntil\": \"2100-12-31\"}";

        call(token, json(post(PATH), body.formatted(" 카드 할인 ", 70_000, 3)))
                .andExpect(status().isCreated());
        call(token, get(PATH))
                .andExpect(jsonPath("$.usable[0].name").value("카드 할인"))
                .andExpect(jsonPath("$.usable[0].minAmount").value(70_000))
                .andExpect(jsonPath("$.usable[0].minCount").value(3));

        Long id = jdbc.queryForObject("select id from owned_coupons", Long.class);
        call(token, json(put(PATH + "/" + id), body.formatted("생일 할인", 0, 0)))
                .andExpect(status().isOk());
        call(token, get(PATH))
                .andExpect(jsonPath("$.usable[0].name").value("생일 할인"))
                .andExpect(jsonPath("$.usable[0].minAmount").value(nullValue()))
                .andExpect(jsonPath("$.usable[0].minCount").value(nullValue()));
        assertThat(jdbc.queryForMap("select name, min_amount, min_count from owned_coupons"))
                .containsEntry("name", "생일 할인")
                .containsEntry("min_amount", null)
                .containsEntry("min_count", null);
    }

    @Test
    @DisplayName("쿠폰 번호가 숫자가 아니면 400(C001)이다")
    void ownedCoupons_nonNumericId_isBadRequest() throws Exception {
        String token = createUserToken(false);

        call(token, json(put(PATH + "/abc"), body(USABLE)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("C001"));
    }

    @ParameterizedTest
    @CsvSource({
        "'', 400",
        "?ids=, 204",
        "?ids=abc, 400",
        "'?ids=1,abc', 400",
        "'?ids=1,,2', 204",
        "?ids=1&ids=2, 204",
        "?ids=99999999999999999999, 400"
    })
    @DisplayName("삭제할 ids가 없거나 비었거나 숫자가 아닐 때 위시리스트 삭제와 똑같이 응답한다")
    void deleteCoupons_unusualIds_sameAsWishlist(String query, int expected) throws Exception {
        String token = createUserToken(false);

        for (String path : List.of("/api/v1/wishlist-items", PATH)) {
            ResultActions result =
                    call(token, delete(path + query)).andExpect(status().is(expected));
            if (expected == 400) {
                result.andExpect(jsonPath("$.code").value("C001"));
            }
        }
    }

    @Test
    @DisplayName("Swagger 문서에 네 API와 에러, null일 수 있는 값이 나온다")
    void ownedCoupons_documented() throws Exception {
        String add = operation(PATH, "post");
        String list = operation(PATH, "get");
        String update = operation(PATH + "/{couponId}", "put");
        String delete = operation(PATH, "delete");
        ResultActions docs = mockMvc.perform(get("/v3/api-docs")).andExpect(status().isOk());

        for (String operation : new String[] {add, list, update, delete}) {
            docs.andExpect(jsonPath(operation + ".summary").isNotEmpty())
                    .andExpect(jsonPath(example(operation, "401", "A001")).exists())
                    .andExpect(jsonPath(example(operation, "401", "A003")).exists());
        }
        docs.andExpect(jsonPath(add + ".responses['201']").exists())
                .andExpect(jsonPath(example(add, "400", "C001")).exists())
                .andExpect(jsonPath(example(add, "409", "P002")).exists())
                .andExpect(jsonPath(list + ".responses['200']").exists())
                .andExpect(jsonPath(update + ".responses['200']").exists())
                .andExpect(jsonPath(example(update, "400", "C001")).exists())
                .andExpect(jsonPath(example(update, "404", "P001")).exists())
                .andExpect(jsonPath(delete + ".responses['204']").exists())
                .andExpect(jsonPath(example(delete, "400", "C001")).exists())
                .andExpect(jsonPath(delete + ".description").value(containsString("expired")))
                .andExpect(jsonPath(operation(PATH + "/{couponId}", "delete")).doesNotExist())
                .andExpect(jsonPath("$.paths['%s']".formatted(PATH + "/expired")).doesNotExist());

        String request = "$.components.schemas.OwnedCouponRequest";
        String response = "$.components.schemas.OwnedCouponResponse.properties";
        docs.andExpect(
                        jsonPath(request + ".required")
                                .value(containsInAnyOrder("name", "validUntil")))
                .andExpect(jsonPath(request + ".properties.length()").value(7))
                .andExpect(jsonPath(request + ".properties.name.maxLength").value(50))
                .andExpect(
                        jsonPath(request + ".properties.minCount.type")
                                .value(containsInAnyOrder("integer", "null")))
                .andExpect(jsonPath(request + ".properties.validUntil.format").value("date"))
                .andExpect(
                        jsonPath(request + ".properties.discountRate.type")
                                .value(containsInAnyOrder("integer", "null")))
                .andExpect(
                        jsonPath(response + ".discountAmount.type")
                                .value(containsInAnyOrder("integer", "null")))
                .andExpect(
                        jsonPath(response + ".minCount.type")
                                .value(containsInAnyOrder("integer", "null")))
                .andExpect(jsonPath(response + ".validUntil.format").value("date"));
    }

    @Test
    @DisplayName("쿠폰 API의 operationId는 다른 API와 겹치지 않아 위시리스트의 operationId가 그대로다")
    void ownedCoupons_operationIds_keepWishlistIds() throws Exception {
        String wishlist = "/api/v1/wishlist-items";

        mockMvc.perform(get("/v3/api-docs"))
                .andExpect(operationId(PATH, "post", "addOwnedCoupon"))
                .andExpect(operationId(PATH, "get", "getOwnedCoupons"))
                .andExpect(operationId(PATH + "/{couponId}", "put", "updateOwnedCoupon"))
                .andExpect(operationId(PATH, "delete", "deleteOwnedCoupons"))
                .andExpect(operationId(wishlist, "post", "add"))
                .andExpect(operationId(wishlist, "delete", "delete"))
                .andExpect(operationId(wishlist + "/{itemId}", "patch", "update"));
    }

    private static ResultMatcher operationId(String path, String method, String expected) {
        return jsonPath(operation(path, method) + ".operationId").value(expected);
    }

    private static String operation(String path, String method) {
        return "$.paths['%s'].%s".formatted(path, method);
    }

    private static String example(String operation, String status, String code) {
        return operation
                + ".responses['%s'].content['application/problem+json'].examples.%s"
                        .formatted(status, code);
    }

    private int add(String token, LocalDate validUntil) throws Exception {
        String response =
                call(token, json(post(PATH), body(validUntil)))
                        .andExpect(status().isCreated())
                        .andReturn()
                        .getResponse()
                        .getContentAsString();
        return JsonPath.read(response, "$.id");
    }

    private static MockHttpServletRequestBuilder deleteIds(Object... ids) {
        return delete(PATH)
                .param("ids", Arrays.stream(ids).map(String::valueOf).collect(joining(",")));
    }

    private Object[] expiredIds(String token) throws Exception {
        String response = call(token, get(PATH)).andReturn().getResponse().getContentAsString();
        return JsonPath.<List<Integer>>read(response, "$.expired[*].id").toArray();
    }

    private static String body(LocalDate validUntil) {
        return "{\"name\": \"카드 할인\", \"discountAmount\": 5000, \"validUntil\": \"%s\"}"
                .formatted(validUntil);
    }

    private ResultActions call(String token, MockHttpServletRequestBuilder request)
            throws Exception {
        return mockMvc.perform(request.header(HttpHeaders.AUTHORIZATION, "Bearer " + token));
    }

    private String createUserToken(boolean isDemo) {
        Long userId =
                jdbc.queryForObject(
                        "insert into users (is_demo, created_at, updated_at)"
                                + " values (?, now(), now()) returning id",
                        Long.class,
                        isDemo);
        return tokenService.issue(userId).accessToken();
    }

    private static MockHttpServletRequestBuilder json(
            MockHttpServletRequestBuilder request, String body) {
        return request.contentType(MediaType.APPLICATION_JSON).content(body);
    }
}
