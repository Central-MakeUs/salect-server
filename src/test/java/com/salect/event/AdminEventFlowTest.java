package com.salect.event;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.containsStringIgnoringCase;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.salect.TestcontainersConfiguration;
import com.salect.auth.service.AccessTokenIssuer;
import com.salect.support.Concurrently;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.regex.Matcher;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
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
import org.springframework.test.json.JsonCompareMode;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/** 운영진의 행사·장바구니 쿠폰 등록을 HTTP 요청부터 실제 PostgreSQL까지 이어서 확인한다. */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@TestPropertySource(
        properties = {
            "salect.admin.token=" + AdminEventFlowTest.ADMIN_TOKEN,
            "salect.job.token=" + AdminEventFlowTest.JOB_TOKEN
        })
@Sql(statements = "truncate users, events restart identity cascade")
@ExtendWith(OutputCaptureExtension.class)
class AdminEventFlowTest {

    static final String ADMIN_TOKEN = "test-admin-token";
    static final String JOB_TOKEN = "test-job-token";

    private static final String EVENT_CODE = "sample-event";
    private static final String AMOUNT_COUPON =
            """
            {"code": "amount", "minAmount": 30000, "minCount": 2, "discountAmount": 3000,
             "isStackable": true,
             "validFrom": "2027-03-01T00:00:00+09:00", "validUntil": "2027-03-02T00:00:00+09:00"}\
            """;
    private static final String RATE_COUPON =
            """
            {"code": "rate", "discountRate": 15, "maxDiscountAmount": 20000, "isStackable": false,
             "validFrom": "2027-03-01T00:00:00Z", "validUntil": "2027-03-02T00:00:00Z"}\
            """;

    @Autowired private MockMvc mockMvc;
    @Autowired private AccessTokenIssuer accessTokenIssuer;
    @Autowired private JdbcTemplate jdbc;

    @Test
    @DisplayName("행사와 쿠폰을 처음 등록하면 저장된 값을 보낸 순서대로 돌려준다")
    void register_newEvent_returnsSavedValues(CapturedOutput output) throws Exception {
        register(event("예시 행사", AMOUNT_COUPON, RATE_COUPON))
                .andExpect(status().isOk())
                .andExpect(
                        content()
                                .json(
                                        """
                                        {"name": "예시 행사",
                                         "startsAt": "2027-02-28T15:00:00Z",
                                         "endsAt": "2027-03-07T15:00:00Z",
                                         "coupons": [
                                           {"code": "amount", "minAmount": 30000, "minCount": 2,
                                            "discountAmount": 3000, "discountRate": null,
                                            "maxDiscountAmount": null, "isStackable": true,
                                            "validFrom": "2027-02-28T15:00:00Z",
                                            "validUntil": "2027-03-01T15:00:00Z"},
                                           {"code": "rate", "minAmount": null, "minCount": null,
                                            "discountAmount": null, "discountRate": 15,
                                            "maxDiscountAmount": 20000, "isStackable": false,
                                            "validFrom": "2027-03-01T00:00:00Z",
                                            "validUntil": "2027-03-02T00:00:00Z"}]}
                                        """,
                                        JsonCompareMode.STRICT));

        assertThat(eventNames()).containsExactly("예시 행사");
        assertThat(couponRows())
                .containsExactly(
                        "1 amount 30000 2 3000 null null true 2027-02-28T15:00:00Z 2027-03-01T15:00:00Z",
                        "2 rate null null null 15 20000 false 2027-03-01T00:00:00Z 2027-03-02T00:00:00Z");
        assertThat(output.getAll()).doesNotContain(ADMIN_TOKEN);
    }

    @Test
    @DisplayName("같은 요청을 다시 보내면 값과 id는 그대로이고 쿠폰의 확인 시각만 새로워진다")
    void register_sameRequestTwice_onlyRefreshesCollectedAt() throws Exception {
        String request = event("예시 행사", AMOUNT_COUPON, RATE_COUPON);
        register(request).andExpect(status().isOk());
        List<String> before = couponRows();
        jdbc.update("update cart_coupons set collected_at = '2020-01-01T00:00:00Z'");

        register(request).andExpect(status().isOk());

        assertThat(eventNames()).containsExactly("예시 행사");
        assertThat(couponRows()).isEqualTo(before);
        assertThat(count("cart_coupons where collected_at > now() - interval '1 minute'"))
                .isEqualTo(2);
    }

    @Test
    @DisplayName("다시 보내면 전체가 바뀐다. 남은 쿠폰은 id를 유지하고, 빠진 쿠폰은 지우고, 새 쿠폰은 넣는다")
    void register_changedEvent_keepsIdsOfRemainingCoupons() throws Exception {
        register(event("예시 행사", AMOUNT_COUPON, RATE_COUPON)).andExpect(status().isOk());
        register("other-event", event("다른 행사", AMOUNT_COUPON)).andExpect(status().isOk());
        Long eventId = eventId(EVENT_CODE);
        Long rateId = couponIds(EVENT_CODE).get("rate");
        Map<String, Long> othersIds = couponIds("other-event");

        String changedRate =
                """
                {"code": "rate", "minCount": 3, "discountAmount": 5000, "isStackable": true,
                 "validFrom": "2027-04-01T00:00:00Z", "validUntil": "2027-04-02T00:00:00Z"}""";
        register(
                        """
                        {"name": "바뀐 이름", "startsAt": "2027-04-01T00:00:00Z",
                         "endsAt": "2027-04-08T00:00:00Z", "coupons": [%s, %s]}"""
                                .formatted(coupon("new"), changedRate))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("바뀐 이름"))
                .andExpect(jsonPath("$.startsAt").value("2027-04-01T00:00:00Z"))
                .andExpect(jsonPath("$.endsAt").value("2027-04-08T00:00:00Z"))
                .andExpect(jsonPath("$.coupons.length()").value(2))
                .andExpect(jsonPath("$.coupons[0].code").value("new"))
                .andExpect(jsonPath("$.coupons[1].code").value("rate"));

        assertThat(eventId(EVENT_CODE)).isEqualTo(eventId);
        assertThat(eventNames()).containsExactly("바뀐 이름", "다른 행사");
        assertThat(couponIds(EVENT_CODE))
                .containsOnlyKeys("rate", "new")
                .containsEntry("rate", rateId);
        assertThat(couponRows())
                .contains(
                        rateId
                                + " rate null 3 5000 null null true"
                                + " 2027-04-01T00:00:00Z 2027-04-02T00:00:00Z");
        assertThat(couponIds("other-event")).isEqualTo(othersIds);
    }

    @Test
    @DisplayName("쿠폰을 빈 목록으로 보내면 행사만 남는다")
    void register_emptyCoupons_deletesAllCoupons() throws Exception {
        register(event("예시 행사", AMOUNT_COUPON, RATE_COUPON)).andExpect(status().isOk());

        register(event("예시 행사"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.coupons.length()").value(0));

        assertThat(eventNames()).containsExactly("예시 행사");
        assertThat(count("cart_coupons")).isZero();
    }

    @Test
    @DisplayName("각 값의 경계까지 받는다")
    void register_boundaryValues_areAccepted() throws Exception {
        String longCode = "a".repeat(50);
        String max =
                """
                {"code": "%s", "minAmount": 100000000, "minCount": 100, "discountRate": 100,
                 "maxDiscountAmount": 100000000, "isStackable": true,
                 "validFrom": "2020-01-01T00:00:00Z", "validUntil": "2100-12-31T23:59:59Z"}"""
                        .formatted(longCode);
        String min =
                """
                {"code": "0", "minAmount": 1, "minCount": 1, "discountRate": 1,
                 "maxDiscountAmount": 1, "isStackable": true,
                 "validFrom": "2027-03-01T00:00:00Z", "validUntil": "2027-03-01T00:00:01Z"}""";
        String maxAmount =
                """
                {"code": "-", "discountAmount": 100000000, "isStackable": true,
                 "validFrom": "2027-03-01T00:00:00Z", "validUntil": "2027-03-02T00:00:00Z"}""";

        register("b".repeat(50), event("가".repeat(100), max, min, maxAmount))
                .andExpect(status().isOk());

        assertThat(count("cart_coupons")).isEqualTo(3);
    }

    @Test
    @DisplayName("쿠폰은 50개까지 받고 51개면 아무것도 저장하지 않는다")
    void register_couponCount_isLimited() throws Exception {
        assertC001(register(event("예시 행사", coupons(51))));
        assertThat(count("events")).isZero();

        register(event("예시 행사", coupons(50))).andExpect(status().isOk());

        assertThat(count("cart_coupons")).isEqualTo(50);
    }

    @Test
    @DisplayName("초 아래는 버린 값을 저장하고 돌려준다")
    void register_fractionalSeconds_areTruncated() throws Exception {
        String coupon =
                """
                {"code": "a", "discountAmount": 1, "isStackable": true,
                 "validFrom": "2027-03-01T00:00:00Z",
                 "validUntil": "2027-03-01T23:59:59.9999999Z"}""";

        register(event("예시 행사", coupon))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.coupons[0].validUntil").value("2027-03-01T23:59:59Z"));

        assertThat(couponRows().getFirst()).endsWith(" 2027-03-01T23:59:59Z");
    }

    @ParameterizedTest
    @ValueSource(strings = {"Sample", "sample_event", "행사", "a b", "a.b"})
    @DisplayName("행사 코드가 영문 소문자·숫자·-가 아니면 C001이다")
    void register_invalidEventCode_isRejected(String eventCode) throws Exception {
        assertC001(register(eventCode, event("예시 행사")));
        assertThat(count("events")).isZero();
    }

    @Test
    @DisplayName("행사 코드가 50자를 넘으면 C001이다")
    void register_tooLongEventCode_isRejected() throws Exception {
        assertC001(register("a".repeat(51), event("예시 행사")));
        assertThat(count("events")).isZero();
    }

    // 정상 요청에서 한 값만 바꾼다. null이면 그 항목을 뺀 것과 같다
    @ParameterizedTest
    @CsvSource(
            delimiter = '|',
            quoteCharacter = '`',
            value = {
                "name     | null",
                "name     | \" \"",
                "name     | \"a\\u0000\"",
                "startsAt | null",
                "endsAt   | null",
                "coupons  | null",
                "coupons  | [null]"
            })
    @DisplayName("행사 값이 틀리면 C001이고 기존 행사와 쿠폰이 그대로다")
    void register_invalidEvent_changesNothing(String field, String value) throws Exception {
        assertRejectedWithoutChange(eventWith(field, value));
    }

    @Test
    @DisplayName("행사 이름이 100자를 넘으면 C001이다")
    void register_tooLongName_changesNothing() throws Exception {
        assertRejectedWithoutChange(event("가".repeat(101)));
    }

    @ParameterizedTest
    @CsvSource(
            delimiter = '|',
            quoteCharacter = '`',
            value = {
                "code              | null",
                "code              | \"\"",
                "code              | \"Upper\"",
                "code              | \"a_b\"",
                "code              | \"aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa\"",
                "minAmount         | 0",
                "minAmount         | 100000001",
                "minAmount         | 99999999999",
                "minAmount         | 1.5",
                "minAmount         | \"1000\"",
                "minCount          | 0",
                "minCount          | 101",
                "minCount          | 2.0",
                "discountAmount    | 0",
                "discountAmount    | -1",
                "discountAmount    | 100000001",
                "discountAmount    | null",
                "discountAmount    | true",
                "discountRate      | 10",
                "maxDiscountAmount | 1000",
                "isStackable       | null",
                "isStackable       | 1",
                "isStackable       | \"true\"",
                "validFrom         | null",
                "validUntil        | null"
            })
    @DisplayName("쿠폰 값이 하나라도 틀리면 C001이고 기존 행사와 쿠폰이 그대로다")
    void register_invalidCoupon_changesNothing(String field, String value) throws Exception {
        assertRejectedWithoutChange(event("바뀐 이름", coupon("valid"), couponWith(field, value)));
    }

    @ParameterizedTest
    @CsvSource(
            delimiter = '|',
            quoteCharacter = '`',
            value = {
                "discountRate      | 0",
                "discountRate      | 101",
                "discountRate      | 10.5",
                "maxDiscountAmount | 0",
                "maxDiscountAmount | 100000001",
                "maxDiscountAmount | \"1\""
            })
    @DisplayName("할인율 쿠폰의 할인율과 최대 할인액이 틀리면 C001이다")
    void register_invalidRateCoupon_changesNothing(String field, String value) throws Exception {
        String base =
                """
                {"code": "a", "discountRate": 10, "maxDiscountAmount": 1000, "isStackable": true,
                 "validFrom": "2027-03-01T00:00:00Z", "validUntil": "2027-03-02T00:00:00Z"}""";

        assertRejectedWithoutChange(event("바뀐 이름", replaced(base, field, value)));
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "1803859200",
                "\"1803859200\"",
                "\"\"",
                "\"2027-03-05\"",
                "\"2027-03-05T00:00:00\"",
                "\"2027-02-30T00:00:00Z\"",
                "\"2027-03-05T00:00:00+0900\"",
                "\"2027-03-05T00:00:00[Asia/Seoul]\"",
                "\"2101-01-01T00:00:00Z\"",
                "\"+999999999-12-31T00:00:00Z\"",
                "\"내일\"",
                "true",
                "[]"
            })
    @DisplayName("시각은 시간대가 있는 ISO 8601 문자열만 받고 2100년을 넘을 수 없다")
    void register_invalidInstant_changesNothing(String value) throws Exception {
        assertRejectedWithoutChange(eventWith("endsAt", value));
        assertRejectedWithoutChange(event("바뀐 이름", couponWith("validUntil", value)));
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "\"2019-12-31T23:59:59Z\"",
                "\"-999999999-01-01T00:00:00Z\"",
                "\"2027-03-02T00:00:00Z\"",
                "\"2027-03-02T09:00:00+09:00\"",
                "\"2027-03-02T00:00:00.5Z\"",
                "\"2027-04-01T00:00:00Z\""
            })
    @DisplayName("시작이 2020년보다 이르거나 끝과 같거나 늦으면 C001이다")
    void register_invalidPeriod_changesNothing(String startsAt) throws Exception {
        assertRejectedWithoutChange(
                """
                {"name": "바뀐 이름", "startsAt": %s, "endsAt": "2027-03-02T00:00:00Z",
                 "coupons": []}"""
                        .formatted(startsAt));
        assertRejectedWithoutChange(event("바뀐 이름", couponWith("validFrom", startsAt)));
    }

    @Test
    @DisplayName("한 요청에 같은 쿠폰 코드가 두 번 있으면 C001이다")
    void register_duplicateCouponCode_changesNothing() throws Exception {
        assertRejectedWithoutChange(event("바뀐 이름", coupon("same"), coupon("same")));
    }

    @Test
    @DisplayName("범위를 벗어난 값은 몇 번째 쿠폰의 어느 필드인지 알려 준다")
    void register_invalidCoupon_reportsField() throws Exception {
        register(event("예시 행사", coupon("valid"), couponWith("minCount", "101")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.length()").value(1))
                .andExpect(jsonPath("$.fieldErrors[0].field").value("coupons[1].minCount"));
        register(event("예시 행사", coupon("valid"), couponWith("discountRate", "10")))
                .andExpect(status().isBadRequest())
                .andExpect(
                        jsonPath("$.fieldErrors[*].reason")
                                .value(hasItem("할인액과 할인율 중 하나만 있어야 합니다")));
    }

    @Test
    @DisplayName("ADMIN_TOKEN이 없거나 틀리거나, 작업 토큰이나 Access Token이면 401(A001)이다")
    void register_withoutAdminToken_returnsA001() throws Exception {
        String bearer = "Bearer " + accessTokenIssuer.issue(createUser()).value();

        assertA001(null, null);
        assertA001("X-Admin-Token", "wrong");
        assertA001("X-Admin-Token", JOB_TOKEN);
        assertA001("X-Job-Token", JOB_TOKEN);
        assertA001(HttpHeaders.AUTHORIZATION, bearer);

        assertThat(count("events")).isZero();
    }

    @Test
    @DisplayName("운영진 API는 Swagger 문서에 나오지 않는다")
    void register_isNotDocumented() throws Exception {
        mockMvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("/api/v1/wishlist-items")))
                .andExpect(content().string(not(containsString("internal/"))))
                // 스키마 이름만 본다. 추천 조합 응답에는 isCartCouponAvailable이 있다
                .andExpect(content().string(not(containsString("\"CartCoupon"))))
                .andExpect(content().string(not(containsStringIgnoringCase("admin"))));
    }

    @RepeatedTest(20)
    @DisplayName("같은 행사를 동시에 처음 등록해도 모두 성공하고 행사와 쿠폰은 하나씩이다")
    void register_firstTimeConcurrently_savesOnce() throws Exception {
        List<String> coupons = List.of(coupons(30));
        String forward = event("예시 행사", coupons.toArray(String[]::new));
        String backward = event("예시 행사", coupons.reversed().toArray(String[]::new));

        List<Object> statuses =
                Concurrently.run(
                        statusOf(forward),
                        statusOf(backward),
                        statusOf(forward),
                        statusOf(backward),
                        statusOf(forward),
                        statusOf(backward));

        assertThat(statuses).containsOnly(200);
        assertThat(count("events")).isEqualTo(1);
        assertThat(count("cart_coupons")).isEqualTo(30);
    }

    @RepeatedTest(20)
    @DisplayName("같은 행사를 동시에 다르게 고치면 한 요청의 값만 온전히 남고, 계속 있던 쿠폰의 id는 그대로다")
    void register_differentRequestsConcurrently_keepsOneOfThem() throws Exception {
        register(event("처음", coupon("kept"), coupon("old"))).andExpect(status().isOk());
        Long keptId = couponIds(EVENT_CODE).get("kept");
        String first = event("첫째", coupon("kept"), coupon("a"), coupon("b"));
        String second = event("둘째", coupon("b"), coupon("c"), coupon("kept"));

        List<Object> statuses =
                Concurrently.run(
                        statusOf(first), statusOf(second), statusOf(first), statusOf(second));

        assertThat(statuses).containsOnly(200);
        assertThat(eventNames()).hasSize(1);
        assertThat(couponIds(EVENT_CODE).keySet())
                .isEqualTo(
                        eventNames().getFirst().equals("첫째")
                                ? Set.of("kept", "a", "b")
                                : Set.of("kept", "b", "c"));
        assertThat(couponIds(EVENT_CODE)).containsEntry("kept", keptId);
    }

    private void assertRejectedWithoutChange(String request) throws Exception {
        jdbc.execute("truncate events restart identity cascade");
        register(event("예시 행사", AMOUNT_COUPON, RATE_COUPON)).andExpect(status().isOk());
        List<Map<String, Object>> events = jdbc.queryForList("select * from events");
        List<Map<String, Object>> coupons = jdbc.queryForList("select * from cart_coupons");

        assertC001(register(request));

        assertThat(jdbc.queryForList("select * from events")).isEqualTo(events);
        assertThat(jdbc.queryForList("select * from cart_coupons")).isEqualTo(coupons);
    }

    private static void assertC001(ResultActions response) throws Exception {
        response.andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("C001"));
    }

    private void assertA001(String header, String value) throws Exception {
        var request =
                put("/internal/admin/events/{eventCode}", EVENT_CODE)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(event("예시 행사"));
        if (header != null) {
            request.header(header, value);
        }
        mockMvc.perform(request)
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("A001"));
    }

    private Callable<Object> statusOf(String body) {
        return () -> register(body).andReturn().getResponse().getStatus();
    }

    private ResultActions register(String body) throws Exception {
        return register(EVENT_CODE, body);
    }

    private ResultActions register(String eventCode, String body) throws Exception {
        return mockMvc.perform(
                put("/internal/admin/events/{eventCode}", eventCode)
                        .header("X-Admin-Token", ADMIN_TOKEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body));
    }

    private static String event(String name, String... coupons) {
        return """
        {"name": "%s", "startsAt": "2027-03-01T00:00:00+09:00",
         "endsAt": "2027-03-08T00:00:00+09:00", "coupons": [%s]}"""
                .formatted(name, String.join(",", coupons));
    }

    private static String eventWith(String field, String value) {
        return replaced(
                """
                {"name": "바뀐 이름", "startsAt": "2027-03-01T00:00:00Z",
                 "endsAt": "2027-03-08T00:00:00Z", "coupons": []}""",
                field,
                value);
    }

    private static String coupon(String code) {
        return """
        {"code": "%s", "minAmount": 1000, "minCount": 1, "discountAmount": 1000,
         "discountRate": null, "maxDiscountAmount": null, "isStackable": true,
         "validFrom": "2027-03-01T00:00:00Z", "validUntil": "2027-03-02T00:00:00Z"}"""
                .formatted(code);
    }

    private static String couponWith(String field, String value) {
        return replaced(coupon("invalid"), field, value);
    }

    /** JSON에서 이 항목의 값만 바꾼다. */
    private static String replaced(String json, String field, String value) {
        String changed =
                json.replaceFirst(
                        "\"" + field + "\": (\"[^\"]*\"|\\[]|[^,}]+)",
                        Matcher.quoteReplacement("\"" + field + "\": " + value));
        assertThat(changed).isNotEqualTo(json);
        return changed;
    }

    private static String[] coupons(int count) {
        return IntStream.rangeClosed(1, count)
                .mapToObj(number -> coupon("coupon-" + number))
                .toArray(String[]::new);
    }

    private List<String> eventNames() {
        return jdbc.queryForList("select name from events order by id", String.class);
    }

    private Long eventId(String eventCode) {
        return jdbc.queryForObject("select id from events where code = ?", Long.class, eventCode);
    }

    private Map<String, Long> couponIds(String eventCode) {
        return jdbc
                .queryForList(
                        "select code, id from cart_coupons where event_id = ?", eventId(eventCode))
                .stream()
                .collect(
                        Collectors.toMap(
                                row -> (String) row.get("code"), row -> (Long) row.get("id")));
    }

    private List<String> couponRows() {
        return jdbc.query(
                "select * from cart_coupons order by id",
                (row, index) ->
                        "%s %s %s %s %s %s %s %s %s %s"
                                .formatted(
                                        row.getLong("id"),
                                        row.getString("code"),
                                        row.getObject("min_amount"),
                                        row.getObject("min_count"),
                                        row.getObject("discount_amount"),
                                        row.getObject("discount_rate"),
                                        row.getObject("max_discount_amount"),
                                        row.getBoolean("is_stackable"),
                                        row.getTimestamp("valid_from").toInstant(),
                                        row.getTimestamp("valid_until").toInstant()));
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
