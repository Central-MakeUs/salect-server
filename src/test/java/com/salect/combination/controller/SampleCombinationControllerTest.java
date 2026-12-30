package com.salect.combination.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.then;
import static org.mockito.Mockito.never;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.salect.auth.service.AccessTokenIssuer;
import com.salect.combination.domain.CombinationKind;
import com.salect.combination.domain.RecommendationStatus;
import com.salect.combination.dto.SampleCombinationItemRequest;
import com.salect.combination.dto.SampleCombinationItemResponse;
import com.salect.combination.dto.SampleCombinationResponse;
import com.salect.combination.dto.SampleCombinationsResponse;
import com.salect.combination.service.CombinationPreviewService;
import com.salect.combination.service.CombinationService;
import com.salect.combination.service.SampleCombinationService;
import com.salect.combination.service.SavedCombinationService;
import com.salect.global.security.RestAccessDeniedHandler;
import com.salect.global.security.RestAuthEntryPoint;
import com.salect.global.security.SecurityConfig;
import com.salect.wishlist.domain.ProductCategory;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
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
import org.springframework.test.web.servlet.ResultActions;

@WebMvcTest(CombinationController.class)
@Import({SecurityConfig.class, RestAuthEntryPoint.class, RestAccessDeniedHandler.class})
class SampleCombinationControllerTest {

    private static final String PATH = "/api/v1/combinations/sample";
    private static final String ITEM = "{\"name\": \"가짜 니트\", \"salePrice\": 10000}";

    @Autowired private MockMvc mockMvc;
    @Autowired private JwtEncoder jwtEncoder;
    @MockitoBean private CombinationService combinationService;
    @MockitoBean private CombinationPreviewService previewService;
    @MockitoBean private SampleCombinationService sampleService;
    @MockitoBean private SavedCombinationService savedCombinationService;

    @Test
    @DisplayName("토큰 없이 보낸 상품으로 계산한 결과를 정해진 필드 이름과 형식으로 준다")
    void sample_withoutToken_returnsAllFields() throws Exception {
        given(
                        sampleService.recommend(
                                List.of(
                                        new SampleCombinationItemRequest(
                                                "브랜드",
                                                "가짜 니트",
                                                ProductCategory.TOP,
                                                10_000,
                                                9_000))))
                .willReturn(
                        new SampleCombinationsResponse(
                                RecommendationStatus.RECOMMENDED,
                                Instant.parse("2026-12-26T05:00:00.987Z"),
                                100_000,
                                false,
                                true,
                                List.of(
                                        new SampleCombinationResponse(
                                                CombinationKind.MAX_DISCOUNT,
                                                29_000,
                                                0,
                                                71_000,
                                                null,
                                                List.of(
                                                        new SampleCombinationItemResponse(
                                                                0,
                                                                false,
                                                                "브랜드",
                                                                "가짜 니트",
                                                                ProductCategory.TOP,
                                                                10_000,
                                                                9_000,
                                                                9_000),
                                                        new SampleCombinationItemResponse(
                                                                null,
                                                                true,
                                                                null,
                                                                "가짜 바지",
                                                                ProductCategory.PANTS,
                                                                20_000,
                                                                null,
                                                                20_000))))));

        sample(
                        "{\"items\": [{\"brand\": \"브랜드\", \"name\": \" 가짜  니트\","
                                + " \"category\": \"TOP\", \"salePrice\": 10000,"
                                + " \"couponPrice\": 9000}]}")
                .andExpect(status().isOk())
                .andExpect(
                        content()
                                .json(
                                        """
                                        {"status": "RECOMMENDED",
                                         "calculatedAt": "2026-12-26T05:00:00Z",
                                         "budget": 100000,
                                         "isCartCouponAvailable": false,
                                         "isSameForAllKinds": true,
                                         "combinations": [{"kind": "MAX_DISCOUNT",
                                           "paymentAmount": 29000, "savedAmount": 0,
                                           "remainingBudget": 71000, "cartCoupon": null,
                                           "items": [
                                             {"requestIndex": 0, "isSample": false,
                                              "brand": "브랜드", "name": "가짜 니트",
                                              "category": "TOP", "salePrice": 10000,
                                              "couponPrice": 9000,
                                              "expectedPrice": 9000},
                                             {"requestIndex": null, "isSample": true,
                                              "brand": null, "name": "가짜 바지",
                                              "category": "PANTS", "salePrice": 20000,
                                              "couponPrice": null,
                                              "expectedPrice": 20000}]}]}
                                        """,
                                        JsonCompareMode.STRICT));
    }

    @Test
    @DisplayName("만료되거나 잘못된 토큰이 함께 와도 200이다")
    void sample_withInvalidToken_isOk() throws Exception {
        Clock past = Clock.fixed(Instant.now().minus(Duration.ofDays(1)), ZoneOffset.UTC);
        String expired = new AccessTokenIssuer(jwtEncoder, past).issue(42L).value();

        for (String token : new String[] {expired, "not-a-jwt", "###", ""}) {
            mockMvc.perform(
                            post(PATH)
                                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                                    .contentType(MediaType.APPLICATION_JSON)
                                    .content("{\"items\": []}"))
                    .andExpect(status().isOk());
        }
    }

    @ParameterizedTest
    @CsvSource({
        "GET, /api/v1/combinations/sample",
        "GET, /api/v1/combinations/recommendations",
        "POST, /api/v1/combinations/sample/other",
        "POST, /api/v1/combinations/preview"
    })
    @DisplayName("같은 경로의 다른 메서드와 다른 조합 API는 여전히 토큰이 필요하다")
    void others_withoutToken_areUnauthorized(String method, String path) throws Exception {
        mockMvc.perform(method.equals("GET") ? get(path) : post(path))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("A001"));
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "",
                "null",
                "{}",
                "[]",
                "{\"items\": null}",
                "{\"items\": [null]}",
                "{\"items\": [{\"salePrice\": 10000}]}",
                "{\"items\": [{\"name\": \" \", \"salePrice\": 10000}]}",
                "{\"items\": [{\"name\": \"가짜 니트\"}]}",
                "{\"items\": [{\"name\": \"가짜 니트\", \"salePrice\": 0}]}",
                "{\"items\": [{\"name\": \"가짜 니트\", \"salePrice\": 100000001}]}",
                "{\"items\": [{\"name\": \"가짜 니트\", \"salePrice\": \"많이\"}]}",
                "{\"items\": [{\"name\": \"가짜 니트\", \"salePrice\": 100, \"couponPrice\": 0}]}",
                "{\"items\": [{\"name\": \"가짜 니트\", \"salePrice\": 100, \"couponPrice\": 101}]}",
                "{\"items\": [{\"name\": \"가짜\\u0000니트\", \"salePrice\": 100}]}",
                "{\"items\": [{\"name\": \"가짜 니트\", \"salePrice\": 100, \"category\": \"NOPE\"}]}"
            })
    @DisplayName("상품 목록이 없거나 상품 값이 잘못됐으면 400(C001)이다")
    void sample_invalidBody_isBadRequest(String body) throws Exception {
        sample(body).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("C001"));

        then(sampleService).should(never()).recommend(any());
    }

    @Test
    @DisplayName("이름은 200자, 브랜드는 100자까지 받는다")
    void sample_longText_isLimited() throws Exception {
        sample(text(100, 200)).andExpect(status().isOk());

        sample(text(101, 200))
                .andExpect(jsonPath("$.fieldErrors[0].field").value("items[0].brand"));
        sample(text(100, 201)).andExpect(jsonPath("$.fieldErrors[0].field").value("items[0].name"));
    }

    @Test
    @DisplayName("상품은 0개부터 100개까지 받고, 같은 상품이어도 보낸 개수로 센다")
    void sample_moreThan100Items_isBadRequest() throws Exception {
        sample(items(0)).andExpect(status().isOk());
        sample(items(100)).andExpect(status().isOk());

        sample(items(101))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("C001"))
                .andExpect(jsonPath("$.fieldErrors").doesNotExist());
    }

    @ParameterizedTest
    @ValueSource(strings = {"null", "{}"})
    @DisplayName("빈 원소도 100개를 넘으면 상품을 검사하지 않고 읽을 수 없는 요청으로 거절한다")
    void sample_tooManyEmptyItems_areNotValidated(String item) throws Exception {
        sample("{\"items\": [" + (item + ",").repeat(99) + item + "]}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors").isNotEmpty());

        sample("{\"items\": [" + (item + ",").repeat(100) + item + "]}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("C001"))
                .andExpect(jsonPath("$.detail").value("입력값이 올바르지 않습니다."))
                .andExpect(jsonPath("$.instance").value(PATH))
                .andExpect(jsonPath("$.fieldErrors").doesNotExist());
    }

    private static String text(int brandLength, int nameLength) {
        return "{\"items\": [{\"brand\": \"%s\", \"name\": \"%s\", \"salePrice\": 1}]}"
                .formatted("가".repeat(brandLength), "가".repeat(nameLength));
    }

    private static String items(int count) {
        return Stream.generate(() -> ITEM)
                .limit(count)
                .collect(Collectors.joining(",", "{\"items\": [", "]}"));
    }

    private ResultActions sample(String body) throws Exception {
        return mockMvc.perform(post(PATH).contentType(MediaType.APPLICATION_JSON).content(body));
    }
}
