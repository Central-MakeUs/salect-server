package com.salect.product;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.containsStringIgnoringCase;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.salect.TestcontainersConfiguration;
import com.salect.auth.service.AccessTokenIssuer;
import com.salect.support.Concurrently;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.RepeatedTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.ResultMatcher;

/** 운영진의 가격 등록을 HTTP 요청부터 실제 PostgreSQL, 회원이 보는 비교 결과까지 이어서 확인한다. */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@TestPropertySource(
        properties = {
            "salect.admin.token=" + AdminPriceRecordFlowTest.ADMIN_TOKEN,
            "salect.job.token=" + AdminPriceRecordFlowTest.JOB_TOKEN
        })
@Sql(statements = "truncate users, products restart identity cascade")
@ExtendWith(OutputCaptureExtension.class)
class AdminPriceRecordFlowTest {

    static final String ADMIN_TOKEN = "test-admin-token";
    static final String JOB_TOKEN = "test-job-token";

    private static final String PATH = "/internal/admin/price-records";
    private static final LocalDate TODAY = LocalDate.now(ZoneId.of("Asia/Seoul"));
    private static final LocalDate YESTERDAY = TODAY.minusDays(1);

    @Autowired private MockMvc mockMvc;
    @Autowired private AccessTokenIssuer accessTokenIssuer;
    @Autowired private JdbcTemplate jdbc;

    @Test
    @DisplayName("121개를 보내면 상품과 ADMIN 기록이 121개씩 생기고, 다시 보내면 늘지 않는다")
    void register_sameFileTwice_addsOnce(CapturedOutput output) throws Exception {
        String request = request(items(121, 10_000));

        assertCounts(register(request), 121, 121, 121, 0, 0);
        assertCounts(register(request), 121, 0, 0, 0, 121);

        assertThat(count("products")).isEqualTo(121);
        assertThat(count("price_records where source = 'ADMIN'")).isEqualTo(121);
        assertThat(count("price_records")).isEqualTo(121);
        assertThat(output.getAll()).doesNotContain(ADMIN_TOKEN);
    }

    @Test
    @DisplayName("고친 가격을 다시 보내면 그 날짜의 ADMIN 기록만 바뀐다")
    void register_correctedPrice_replacesOnlyThatDay() throws Exception {
        captureAsUser("상품 1", 10_000);
        register(request(item("상품 1", 10_000, null, TODAY.minusDays(7))));
        register(
                request(
                        item("상품 1", 10_000, null, YESTERDAY),
                        item("상품 2", 20_000, null, YESTERDAY),
                        item("상품 3", 30_000, null, YESTERDAY)));

        ResultActions corrected =
                register(
                        request(
                                item("상품 1", 9_000, null, YESTERDAY),
                                item("상품 2", 20_000, 18_000, YESTERDAY),
                                item("상품 3", 30_000, null, YESTERDAY),
                                item("상품 4", 40_000, null, YESTERDAY)));

        assertCounts(corrected, 4, 1, 1, 2, 1);
        assertThat(pricesOf("상품 1"))
                .containsExactlyInAnyOrder(
                        "USER_CAPTURE " + TODAY + " 10000 null",
                        "ADMIN " + TODAY.minusDays(7) + " 10000 null",
                        "ADMIN " + YESTERDAY + " 9000 null");
        assertThat(pricesOf("상품 2")).containsExactly("ADMIN " + YESTERDAY + " 20000 18000");
    }

    @Test
    @DisplayName("쿠폰가를 빼고 다시 보내면 쿠폰가가 지워진다")
    void register_withoutCouponPrice_clearsIt() throws Exception {
        register(request(item("상품 1", 10_000, 9_000, YESTERDAY)));

        assertCounts(register(request(item("상품 1", 10_000, null, YESTERDAY))), 1, 0, 0, 1, 0);

        assertThat(pricesOf("상품 1")).containsExactly("ADMIN " + YESTERDAY + " 10000 null");
    }

    @Test
    @DisplayName("등록된 상품을 다른 날 처음 담은 회원은 등록 가격과 비교한 결과를 받는다")
    void userCapture_afterRegister_isCompared() throws Exception {
        register(request(item("니트 네이비", 50_000, null, YESTERDAY)));

        captureAsUser("니트 블랙", 40_000)
                .andExpect(jsonPath("$.results[0].status").value("ADDED"))
                .andExpect(comparison("reliability", "OBSERVED"))
                .andExpect(comparison("lowestPrice", 50_000))
                .andExpect(comparison("lowestRecordedOn", YESTERDAY.toString()))
                .andExpect(comparison("discountRate", 20));
    }

    @Test
    @DisplayName("같은 날 같은 가격의 회원 기록과 ADMIN 기록은 둘 다 남고 비교에서는 한 건이다")
    void register_samePriceAsUser_countsAsOne() throws Exception {
        captureAsUser("상품 1", 10_000);

        assertCounts(register(request(item("상품 1", 10_000, null, TODAY))), 1, 0, 1, 0, 0);

        assertThat(count("price_records")).isEqualTo(2);
        captureAsUser("상품 1", 10_000).andExpect(comparison("reliability", "INSUFFICIENT"));
    }

    @Test
    @DisplayName("브랜드가 없거나 공백이면 브랜드를 모르는 상품으로 등록한다")
    void register_withoutBrand_isAccepted() throws Exception {
        String noBrand =
                """
                {"name": "상품 1", "salePrice": 1000, "observedOn": "%s"}"""
                        .formatted(YESTERDAY);
        String blankBrand =
                """
                {"brand": " ", "name": "상품 2", "salePrice": 1000, "observedOn": "%s"}"""
                        .formatted(YESTERDAY);

        assertCounts(register(request(noBrand, blankBrand)), 2, 2, 2, 0, 0);

        assertThat(count("products where brand is null")).isEqualTo(2);
    }

    @ParameterizedTest
    @CsvSource(
            delimiter = '|',
            value = {
                "name       | {\"brand\": \"b\", \"salePrice\": 1, \"observedOn\": \"2026-12-01\"}",
                "name       | {\"name\": \" \", \"salePrice\": 1, \"observedOn\": \"2026-12-01\"}",
                "salePrice  | {\"name\": \"n\", \"observedOn\": \"2026-12-01\"}",
                "salePrice  | {\"name\": \"n\", \"salePrice\": 0, \"observedOn\": \"2026-12-01\"}",
                "salePrice  | {\"name\": \"n\", \"salePrice\": 100000001,"
                        + " \"observedOn\": \"2026-12-01\"}",
                "couponPrice| {\"name\": \"n\", \"salePrice\": 1, \"couponPrice\": 0,"
                        + " \"observedOn\": \"2026-12-01\"}",
                "couponPrice| {\"name\": \"n\", \"salePrice\": 1, \"couponPrice\": 2,"
                        + " \"observedOn\": \"2026-12-01\"}",
                "brand      | {\"brand\": \"a\\u0000\", \"name\": \"n\", \"salePrice\": 1,"
                        + " \"observedOn\": \"2026-12-01\"}",
                "observedOn | {\"name\": \"n\", \"salePrice\": 1}"
            })
    @DisplayName("하나라도 틀리면 그 필드의 C001이고 아무것도 저장하지 않는다")
    void register_invalidItem_savesNothing(String field, String invalid) throws Exception {
        register(request(item("정상 상품", 1_000, null, YESTERDAY), invalid))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("C001"))
                .andExpect(jsonPath("$.fieldErrors.length()").value(1))
                .andExpect(jsonPath("$.fieldErrors[0].field").value("items[1]." + field));

        assertNothingSaved();
    }

    @Test
    @DisplayName("브랜드 100자, 상품명 200자까지만 받는다")
    void register_tooLongText_isRejected() throws Exception {
        String format =
                """
                {"brand": "%s", "name": "%s", "salePrice": 1, "observedOn": "2026-12-01"}""";

        register(request(format.formatted("b".repeat(101), "n")))
                .andExpect(status().isBadRequest());
        register(request(format.formatted("b", "n".repeat(201))))
                .andExpect(status().isBadRequest());
        register(request(format.formatted("b".repeat(100), "n".repeat(200))))
                .andExpect(status().isOk());
    }

    @Test
    @DisplayName("날짜 범위를 벗어나거나 날짜가 아니면 C001이고 아무것도 저장하지 않는다")
    void register_invalidDate_savesNothing() throws Exception {
        for (String date :
                List.of("2019-12-31", TODAY.plusDays(1).toString(), "2026-02-30", "어제")) {
            String invalid =
                    """
                    {"name": "n", "salePrice": 1, "observedOn": "%s"}"""
                            .formatted(date);
            register(request(item("정상 상품", 1_000, null, YESTERDAY), invalid))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("C001"));
        }

        assertNothingSaved();
    }

    @Test
    @DisplayName("한 번에 1~500개만 받는다")
    void register_itemCount_isLimited() throws Exception {
        for (String body : List.of("{}", request(), request("null"), request(items(501, 1_000)))) {
            register(body)
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("C001"));
        }
        assertNothingSaved();

        assertCounts(register(request(items(500, 1_000))), 500, 500, 500, 0, 0);
    }

    @ParameterizedTest
    @ValueSource(strings = {"상품 1", " 상품  1 ", "상품\u3000 1"})
    @DisplayName("이름을 정리했을 때 같은 상품·날짜가 두 번 있으면 C001이고 아무것도 저장하지 않는다")
    void register_duplicate_savesNothing(String sameName) throws Exception {
        register(
                        request(
                                item("상품 1", 1_000, null, YESTERDAY),
                                item(sameName, 2_000, null, YESTERDAY)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("C001"));

        assertNothingSaved();
    }

    @Test
    @DisplayName("같은 상품이라도 날짜가 다르면 한 번에 보낼 수 있다")
    void register_sameProductOtherDay_isAccepted() throws Exception {
        assertCounts(
                register(
                        request(
                                item("상품 1", 1_000, null, YESTERDAY),
                                item("상품 1", 1_000, null, TODAY))),
                2,
                1,
                2,
                0,
                0);
    }

    @Test
    @DisplayName("ADMIN_TOKEN이 없거나 틀리거나, 작업 토큰이나 Access Token이면 401(A001)이다")
    void register_withoutAdminToken_returnsA001() throws Exception {
        String body = request(item("상품 1", 1_000, null, YESTERDAY));
        String bearer = "Bearer " + accessTokenIssuer.issue(createUser()).value();

        assertA001(
                mockMvc.perform(put(PATH).contentType(MediaType.APPLICATION_JSON).content(body)));
        for (List<String> header :
                List.of(
                        List.of("X-Admin-Token", "wrong"),
                        List.of("X-Admin-Token", JOB_TOKEN),
                        List.of("X-Job-Token", JOB_TOKEN),
                        List.of("X-Job-Token", ADMIN_TOKEN),
                        List.of(HttpHeaders.AUTHORIZATION, bearer))) {
            assertA001(
                    mockMvc.perform(
                            put(PATH)
                                    .header(header.getFirst(), header.getLast())
                                    .contentType(MediaType.APPLICATION_JSON)
                                    .content(body)));
        }
        assertNothingSaved();
    }

    @Test
    @DisplayName("ADMIN_TOKEN으로는 정리 작업을 부를 수 없다")
    void cleanup_adminToken_returnsA001() throws Exception {
        assertA001(
                mockMvc.perform(
                        post("/internal/jobs/cleanup").header("X-Admin-Token", ADMIN_TOKEN)));
        assertA001(
                mockMvc.perform(post("/internal/jobs/cleanup").header("X-Job-Token", ADMIN_TOKEN)));
    }

    @Test
    @DisplayName("운영진 API는 Swagger 문서에 나오지 않는다")
    void register_isNotDocumented() throws Exception {
        mockMvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("/api/v1/wishlist-items")))
                .andExpect(content().string(not(containsString("internal/"))))
                .andExpect(content().string(not(containsStringIgnoringCase("admin"))));
    }

    @RepeatedTest(20)
    @DisplayName("같은 파일을 동시에 여러 번 보내고 회원이 같은 상품을 담아도 오류와 중복이 없고 건수가 맞는다")
    void register_concurrently_countsExactly() throws Exception {
        List<String> items = items(30, 1_000);
        String forward = request(items);
        String backward = request(items.reversed());
        List<String> users = List.of(newUserToken(), newUserToken());

        List<Object> results =
                Concurrently.run(
                        register(forward, "addedCount"),
                        register(backward, "addedCount"),
                        register(forward, "addedCount"),
                        register(backward, "addedCount"),
                        () -> captureStatus(users.getFirst(), 30, false),
                        () -> captureStatus(users.getLast(), 30, true));

        assertThat(results.subList(0, 4)).containsExactlyInAnyOrder(30, 0, 0, 0);
        assertThat(results.subList(4, 6)).containsOnly(200);
        assertThat(count("products")).isEqualTo(30);
        assertThat(count("price_records where source = 'ADMIN'")).isEqualTo(30);
        assertThat(count("price_records where source = 'USER_CAPTURE'")).isEqualTo(30);
    }

    private Callable<Object> register(String body, String countField) {
        return () ->
                JsonPath.read(
                        register(body).andReturn().getResponse().getContentAsString(),
                        "$." + countField);
    }

    private ResultActions register(String body) throws Exception {
        return mockMvc.perform(
                put(PATH)
                        .header("X-Admin-Token", ADMIN_TOKEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body));
    }

    private ResultActions captureAsUser(String name, int salePrice) throws Exception {
        return capture(newUserToken(), captureItem(name, salePrice));
    }

    private Object captureStatus(String token, int count, boolean isReversed) throws Exception {
        List<String> items =
                IntStream.rangeClosed(1, count)
                        .mapToObj(number -> captureItem("상품 " + number, 1_000))
                        .toList();
        return capture(token, String.join(",", isReversed ? items.reversed() : items))
                .andReturn()
                .getResponse()
                .getStatus();
    }

    private ResultActions capture(String token, String items) throws Exception {
        return mockMvc.perform(
                post("/api/v1/wishlist-items")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"items\": [" + items + "]}"));
    }

    private static String captureItem(String name, int salePrice) {
        return """
        {"brand": "브랜드", "name": "%s", "salePrice": %d, "capturedAt": "%s"}"""
                .formatted(name, salePrice, Instant.now());
    }

    private static void assertCounts(
            ResultActions response, int items, int products, int added, int replaced, int unchanged)
            throws Exception {
        response.andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(5))
                .andExpect(jsonPath("$.itemCount").value(items))
                .andExpect(jsonPath("$.createdProductCount").value(products))
                .andExpect(jsonPath("$.addedCount").value(added))
                .andExpect(jsonPath("$.replacedCount").value(replaced))
                .andExpect(jsonPath("$.unchangedCount").value(unchanged));
    }

    private static void assertA001(ResultActions response) throws Exception {
        response.andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value("A001"));
    }

    private static ResultMatcher comparison(String field, Object value) {
        return jsonPath("$.results[0].item.priceComparison." + field).value(value);
    }

    private void assertNothingSaved() {
        assertThat(count("products")).isZero();
        assertThat(count("price_records")).isZero();
    }

    private static List<String> items(int count, int salePrice) {
        return IntStream.rangeClosed(1, count)
                .mapToObj(number -> item("상품 " + number, salePrice, null, YESTERDAY))
                .toList();
    }

    private static String item(
            String name, int salePrice, Integer couponPrice, LocalDate observedOn) {
        return """
        {"brand": "브랜드", "name": "%s", "salePrice": %d, "couponPrice": %s, "observedOn": "%s"}"""
                .formatted(name, salePrice, couponPrice, observedOn);
    }

    private static String request(String... items) {
        return request(Stream.of(items).toList());
    }

    private static String request(List<String> items) {
        return items.stream().collect(Collectors.joining(",", "{\"items\": [", "]}"));
    }

    private List<String> pricesOf(String name) {
        return jdbc.query(
                "select source, captured_on, sale_price, coupon_price from price_records"
                        + " where product_id = (select id from products where name = ?)",
                (row, index) ->
                        "%s %s %s %s"
                                .formatted(
                                        row.getString(1),
                                        row.getString(2),
                                        row.getInt(3),
                                        row.getObject(4)),
                name);
    }

    private String newUserToken() {
        return accessTokenIssuer.issue(createUser()).value();
    }

    private Long createUser() {
        return jdbc.queryForObject(
                "insert into users (created_at, updated_at) values (now(), now()) returning id",
                Long.class);
    }

    private Integer count(String table) {
        return jdbc.queryForObject("select count(*) from " + table, Integer.class);
    }
}
