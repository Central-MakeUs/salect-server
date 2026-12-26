package com.salect.coupon.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.then;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.salect.auth.service.AccessTokenIssuer;
import com.salect.coupon.dto.OwnedCouponRequest;
import com.salect.coupon.dto.OwnedCouponResponse;
import com.salect.coupon.dto.OwnedCouponsResponse;
import com.salect.coupon.service.OwnedCouponService;
import com.salect.global.error.BusinessException;
import com.salect.global.error.ErrorCode;
import com.salect.global.security.RestAccessDeniedHandler;
import com.salect.global.security.RestAuthEntryPoint;
import com.salect.global.security.SecurityConfig;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import java.util.List;
import java.util.function.Supplier;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Named;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.json.JsonCompareMode;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

@WebMvcTest(OwnedCouponController.class)
@Import({SecurityConfig.class, RestAuthEntryPoint.class, RestAccessDeniedHandler.class})
class OwnedCouponControllerTest {

    private static final String PATH = "/api/v1/owned-coupons";
    private static final String BODY =
            """
            {"name": "카드 할인", "discountAmount": null, "discountRate": 15,
             "minAmount": 70000, "minCount": 3, "maxDiscountAmount": 20000, "validUntil": "2027-01-15"}
            """;
    private static final String RESPONSE_BODY = BODY.replace("{", "{\"id\": 1, ");
    private static final LocalDate VALID_UNTIL = LocalDate.of(2027, 1, 15);
    private static final OwnedCouponRequest REQUEST =
            new OwnedCouponRequest("카드 할인", null, 15, 70_000, 3, 20_000, VALID_UNTIL);
    private static final OwnedCouponRequest REQUIRED_ONLY =
            new OwnedCouponRequest("생일 할인", 5_000, null, null, null, null, VALID_UNTIL);
    private static final OwnedCouponResponse RESPONSE =
            new OwnedCouponResponse(1L, "카드 할인", null, 15, 70_000, 3, 20_000, VALID_UNTIL);

    @Autowired private MockMvc mockMvc;
    @Autowired private JwtEncoder jwtEncoder;
    @MockitoBean private OwnedCouponService ownedCouponService;

    @Test
    @DisplayName("추가하면 201과 쿠폰을 준다")
    void add_valid_returnsCreated() throws Exception {
        given(ownedCouponService.add(42L, REQUEST)).willReturn(RESPONSE);

        mockMvc.perform(authenticated(json(post(PATH), BODY)))
                .andExpect(status().isCreated())
                .andExpect(content().json(RESPONSE_BODY, JsonCompareMode.STRICT));
    }

    @Test
    @DisplayName("필수 값만 보내도 추가된다")
    void add_requiredOnly_isAccepted() throws Exception {
        mockMvc.perform(authenticated(json(post(PATH), discount("\"discountAmount\": 5000"))))
                .andExpect(status().isCreated());

        then(ownedCouponService).should().add(42L, REQUIRED_ONLY);
    }

    @Test
    @DisplayName("최소 주문 금액과 최소 상품 수의 0은 추가와 수정 모두 조건 없음(null)으로 바뀐다")
    void addAndUpdate_zeroMinimum_becomesNull() throws Exception {
        String body = discount("\"discountAmount\": 5000, \"minAmount\": 0, \"minCount\": 0");

        mockMvc.perform(authenticated(json(post(PATH), body))).andExpect(status().isCreated());
        mockMvc.perform(authenticated(json(put(PATH + "/1"), body))).andExpect(status().isOk());

        then(ownedCouponService).should().add(42L, REQUIRED_ONLY);
        then(ownedCouponService).should().update(42L, 1L, REQUIRED_ONLY);
    }

    @Test
    @DisplayName("이름의 앞뒤 공백은 지운다")
    void add_paddedName_isStripped() throws Exception {
        mockMvc.perform(authenticated(json(post(PATH), named("\" \\u3000생일 할인\\n \""))))
                .andExpect(status().isCreated());

        then(ownedCouponService).should().add(42L, REQUIRED_ONLY);
    }

    @Test
    @DisplayName("이름의 길이는 앞뒤 공백을 지운 뒤에 세어 50자까지 받는다")
    void add_name50WithPadding_isAccepted() throws Exception {
        String name = "가".repeat(50);

        mockMvc.perform(authenticated(json(post(PATH), named("\"  " + name + "  \""))))
                .andExpect(status().isCreated());

        then(ownedCouponService)
                .should()
                .add(42L, new OwnedCouponRequest(name, 5_000, null, null, null, null, VALID_UNTIL));
    }

    static Stream<String> invalidNames() {
        return Stream.of(
                "null",
                "\"\"",
                "\"   \"",
                "\"\\u3000\"",
                "\"" + "가".repeat(51) + "\"",
                "\"카드\\u0000할인\"",
                "\"카드\\ud800할인\"");
    }

    @ParameterizedTest
    @MethodSource("invalidNames")
    @DisplayName("이름이 없거나, 공백뿐이거나, 50자를 넘거나, 저장할 수 없는 글자가 있으면 추가와 수정 모두 400(C001)이다")
    void addAndUpdate_invalidName_returnsFieldError(String name) throws Exception {
        for (MockHttpServletRequestBuilder request : List.of(post(PATH), put(PATH + "/1"))) {
            mockMvc.perform(authenticated(json(request, named(name))))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("C001"))
                    .andExpect(jsonPath("$.fieldErrors.length()").value(1))
                    .andExpect(jsonPath("$.fieldErrors[0].field").value("name"));
        }

        then(ownedCouponService).shouldHaveNoInteractions();
    }

    @Test
    @DisplayName("100개를 넘으면 409(P002)다")
    void add_overLimit_returnsConflict() throws Exception {
        given(ownedCouponService.add(any(), any()))
                .willThrow(new BusinessException(ErrorCode.OWNED_COUPON_LIMIT_EXCEEDED));

        mockMvc.perform(authenticated(json(post(PATH), BODY)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("P002"));
    }

    @Test
    @DisplayName("목록은 usable과 expired로 나눠 준다")
    void getCoupons_returnsBothGroups() throws Exception {
        given(ownedCouponService.getCoupons(42L))
                .willReturn(new OwnedCouponsResponse(List.of(RESPONSE), List.of()));

        mockMvc.perform(authenticated(get(PATH)))
                .andExpect(status().isOk())
                .andExpect(
                        content()
                                .json(
                                        "{\"usable\": [%s], \"expired\": []}"
                                                .formatted(RESPONSE_BODY),
                                        JsonCompareMode.STRICT));
    }

    @Test
    @DisplayName("고치면 200과 바뀐 쿠폰을 준다")
    void update_valid_returnsCoupon() throws Exception {
        given(ownedCouponService.update(42L, 1L, REQUEST)).willReturn(RESPONSE);

        mockMvc.perform(authenticated(json(put(PATH + "/1"), BODY)))
                .andExpect(status().isOk())
                .andExpect(content().json(RESPONSE_BODY, JsonCompareMode.STRICT));
    }

    @Test
    @DisplayName("고칠 쿠폰이 없으면 404(P001)다")
    void update_notFound_returnsNotFound() throws Exception {
        given(ownedCouponService.update(any(), any(), any()))
                .willThrow(new BusinessException(ErrorCode.OWNED_COUPON_NOT_FOUND));

        mockMvc.perform(authenticated(json(put(PATH + "/1"), BODY)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("P001"));
    }

    @Test
    @DisplayName("고른 쿠폰을 지우면 204다")
    void delete_ids_returnsNoContent() throws Exception {
        mockMvc.perform(authenticated(delete(PATH).param("ids", "1,2,3")))
                .andExpect(status().isNoContent())
                .andExpect(content().string(""));

        then(ownedCouponService).should().delete(42L, List.of(1L, 2L, 3L));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "?ids=1,abc"})
    @DisplayName("ids가 없거나 숫자가 아니면 400(C001)이다")
    void delete_invalidIds_returnsBadRequest(String query) throws Exception {
        mockMvc.perform(authenticated(delete(PATH + query)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("C001"));

        then(ownedCouponService).shouldHaveNoInteractions();
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "\"discountAmount\": 1",
                "\"discountAmount\": 100000000",
                "\"discountRate\": 1",
                "\"discountRate\": 100",
                "\"discountAmount\": 1000, \"minAmount\": 1",
                "\"discountAmount\": 1000, \"minAmount\": 100000000",
                "\"discountAmount\": 1000, \"minCount\": 1",
                "\"discountAmount\": 1000, \"minCount\": 100",
                "\"discountRate\": 10, \"maxDiscountAmount\": 1",
                "\"discountRate\": 10, \"maxDiscountAmount\": 100000000"
            })
    @DisplayName("금액, 할인율, 개수의 경계값은 받는다")
    void add_boundaryDiscount_isAccepted(String discount) throws Exception {
        mockMvc.perform(authenticated(json(post(PATH), discount(discount))))
                .andExpect(status().isCreated());
    }

    @ParameterizedTest
    @CsvSource(
            delimiter = '|',
            quoteCharacter = '\'',
            value = {
                "\"minAmount\": 1000 | discountAmount",
                "\"discountAmount\": null, \"discountRate\": null | discountAmount",
                "\"discountAmount\": 1000, \"discountRate\": 10 | discountAmount",
                "\"discountAmount\": 1000, \"maxDiscountAmount\": 500 | maxDiscountAmount",
                "\"discountAmount\": 0 | discountAmount",
                "\"discountAmount\": -1 | discountAmount",
                "\"discountAmount\": 100000001 | discountAmount",
                "\"discountRate\": 0 | discountRate",
                "\"discountRate\": 101 | discountRate",
                "\"discountRate\": -1 | discountRate",
                "\"discountAmount\": 1000, \"minAmount\": -1 | minAmount",
                "\"discountAmount\": 1000, \"minCount\": -1 | minCount",
                "\"discountAmount\": 1000, \"minCount\": 101 | minCount",
                "\"discountRate\": 10, \"maxDiscountAmount\": -1 | maxDiscountAmount",
                "\"discountAmount\": 1000, \"minAmount\": 100000001 | minAmount",
                "\"discountRate\": 10, \"maxDiscountAmount\": 0 | maxDiscountAmount",
                "\"discountRate\": 10, \"maxDiscountAmount\": 100000001 | maxDiscountAmount"
            })
    @DisplayName("할인이 하나가 아니거나 범위를 벗어나면 400(C001)이고 틀린 필드 하나를 알려 준다")
    void add_invalidDiscount_returnsFieldError(String discount, String field) throws Exception {
        mockMvc.perform(authenticated(json(post(PATH), discount(discount))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("C001"))
                .andExpect(jsonPath("$.fieldErrors.length()").value(1))
                .andExpect(jsonPath("$.fieldErrors[0].field").value(field));

        then(ownedCouponService).shouldHaveNoInteractions();
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "\"discountAmount\": 3.5",
                "\"discountAmount\": \"3\"",
                "\"discountAmount\": 99999999999",
                "\"discountRate\": 3.5",
                "\"discountRate\": \"3\"",
                "\"discountAmount\": 1000, \"minAmount\": 3.5",
                "\"discountAmount\": 1000, \"minAmount\": \"3\"",
                "\"discountAmount\": 1000, \"minAmount\": 0.5",
                "\"discountAmount\": 1000, \"minAmount\": \"0\"",
                "\"discountAmount\": 1000, \"minCount\": 3.5",
                "\"discountAmount\": 1000, \"minCount\": \"3\"",
                "\"discountRate\": 10, \"maxDiscountAmount\": 3.5",
                "\"discountRate\": 10, \"maxDiscountAmount\": \"3\""
            })
    @DisplayName("금액, 할인율, 개수가 JSON 정수가 아니면 400(C001)이다")
    void add_notInteger_returnsBadRequest(String discount) throws Exception {
        expectBadRequest(discount(discount));
    }

    @ParameterizedTest
    @ValueSource(strings = {"2020-01-01", "2100-12-31", "2028-02-29"})
    @DisplayName("지난 날짜를 포함해 2020-01-01부터 2100-12-31까지 받는다")
    void add_boundaryDate_isAccepted(String date) throws Exception {
        mockMvc.perform(authenticated(json(post(PATH), validUntil("\"" + date + "\""))))
                .andExpect(status().isCreated());
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "null",
                "\"\"",
                "\"2019-12-31\"",
                "\"2101-01-01\"",
                "\"2027-02-30\"",
                "\"2027-1-5\"",
                "\"2027.01.15\"",
                "\"2027-01-15T00:00:00Z\"",
                "20833",
                "[2027, 1, 15]"
            })
    @DisplayName("만료일이 없거나 범위를 벗어나거나 yyyy-MM-dd가 아니면 400(C001)이다")
    void add_invalidDate_returnsBadRequest(String date) throws Exception {
        expectBadRequest(validUntil(date));
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "{\"discountAmount\": 1000, \"validUntil\": \"2027-01-15\"}",
                "{\"name\": \"생일 할인\", \"discountAmount\": 1000}",
                "{}",
                "null",
                ""
            })
    @DisplayName("필수 값이나 본문이 없으면 400(C001)이다")
    void add_missingRequired_returnsBadRequest(String body) throws Exception {
        expectBadRequest(body);
    }

    @Test
    @DisplayName("고칠 때도 같은 기준으로 검증한다")
    void update_invalid_returnsBadRequest() throws Exception {
        mockMvc.perform(authenticated(json(put(PATH + "/1"), discount("\"discountRate\": 101"))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("C001"));

        then(ownedCouponService).shouldHaveNoInteractions();
    }

    static Stream<Named<Supplier<MockHttpServletRequestBuilder>>> requests() {
        return Stream.of(
                Named.of("추가", () -> json(post(PATH), BODY)),
                Named.of("목록", () -> get(PATH)),
                Named.of("수정", () -> json(put(PATH + "/1"), BODY)),
                Named.of("삭제", () -> delete(PATH).param("ids", "1")));
    }

    @ParameterizedTest
    @MethodSource("requests")
    @DisplayName("토큰이 없으면 401(A001), 만료됐으면 401(A003)이다")
    void request_withoutValidToken_returnsUnauthorized(
            Supplier<MockHttpServletRequestBuilder> request) throws Exception {
        mockMvc.perform(request.get())
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("A001"));
        mockMvc.perform(
                        withToken(
                                request.get(),
                                Clock.offset(Clock.systemUTC(), Duration.ofHours(-1))))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("A003"));

        then(ownedCouponService).shouldHaveNoInteractions();
    }

    private void expectBadRequest(String body) throws Exception {
        mockMvc.perform(authenticated(json(post(PATH), body)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("C001"));

        then(ownedCouponService).shouldHaveNoInteractions();
    }

    private static String discount(String discount) {
        return "{\"name\": \"생일 할인\", \"validUntil\": \"2027-01-15\", %s}".formatted(discount);
    }

    private static String named(String name) {
        return "{\"name\": %s, \"discountAmount\": 5000, \"validUntil\": \"2027-01-15\"}"
                .formatted(name);
    }

    private static String validUntil(String date) {
        return "{\"name\": \"생일 할인\", \"discountAmount\": 1000, \"validUntil\": %s}"
                .formatted(date);
    }

    private MockHttpServletRequestBuilder authenticated(MockHttpServletRequestBuilder request) {
        return withToken(request, Clock.systemUTC());
    }

    private MockHttpServletRequestBuilder withToken(
            MockHttpServletRequestBuilder request, Clock clock) {
        String accessToken = new AccessTokenIssuer(jwtEncoder, clock).issue(42L).value();
        return request.header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken);
    }

    private static MockHttpServletRequestBuilder json(
            MockHttpServletRequestBuilder request, String body) {
        return request.contentType(MediaType.APPLICATION_JSON).content(body);
    }
}
