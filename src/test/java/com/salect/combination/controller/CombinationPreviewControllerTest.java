package com.salect.combination.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.then;
import static org.mockito.Mockito.never;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.salect.auth.service.AccessTokenIssuer;
import com.salect.combination.domain.CouponSource;
import com.salect.combination.dto.AppliedCartCouponResponse;
import com.salect.combination.dto.CombinationItemResponse;
import com.salect.combination.dto.CombinationPreviewResponse;
import com.salect.combination.service.CombinationPreviewService;
import com.salect.combination.service.CombinationService;
import com.salect.combination.service.SampleCombinationService;
import com.salect.combination.service.SavedCombinationService;
import com.salect.global.error.BusinessException;
import com.salect.global.error.ErrorCode;
import com.salect.global.security.RestAccessDeniedHandler;
import com.salect.global.security.RestAuthEntryPoint;
import com.salect.global.security.SecurityConfig;
import com.salect.wishlist.domain.ProductCategory;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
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
class CombinationPreviewControllerTest {

    private static final String PATH = "/api/v1/combinations/preview";

    @Autowired private MockMvc mockMvc;
    @Autowired private JwtEncoder jwtEncoder;
    @MockitoBean private CombinationService combinationService;
    @MockitoBean private CombinationPreviewService previewService;
    @MockitoBean private SampleCombinationService sampleService;
    @MockitoBean private SavedCombinationService savedCombinationService;

    @Test
    @DisplayName("계산 결과를 정해진 필드 이름과 형식으로 주고, int 범위를 넘는 금액도 그대로 나온다")
    void preview_returnsAllFields() throws Exception {
        given(previewService.preview(42L, List.of(1L, 5L)))
                .willReturn(
                        new CombinationPreviewResponse(
                                Instant.parse("2026-12-26T05:00:00.987Z"),
                                300_000,
                                50_000_000_000L,
                                10_000,
                                -49_999_700_000L,
                                3_000,
                                2_000,
                                5_000,
                                true,
                                new AppliedCartCouponResponse(
                                        CouponSource.OWNED,
                                        "생일 할인",
                                        50_000,
                                        null,
                                        null,
                                        10,
                                        10_000,
                                        Instant.parse("2026-12-31T14:59:59Z"),
                                        null),
                                List.of(
                                        new CombinationItemResponse(
                                                1L,
                                                null,
                                                "상품",
                                                ProductCategory.OUTER,
                                                159_000,
                                                149_000,
                                                true))));

        preview("{\"wishlistItemIds\": [1, 5]}")
                .andExpect(status().isOk())
                .andExpect(
                        content()
                                .json(
                                        """
                                        {"calculatedAt": "2026-12-26T05:00:00Z",
                                         "budget": 300000,
                                         "paymentAmount": 50000000000,
                                         "savedAmount": 10000,
                                         "remainingBudget": -49999700000,
                                         "productCouponDiscountAmount": 3000,
                                         "gradeDiscountAmount": 2000,
                                         "cartCouponDiscountAmount": 5000,
                                         "isCartCouponAvailable": true,
                                         "cartCoupon": {"source": "OWNED", "name": "생일 할인",
   "minAmount": 50000, "minCount": null,
                                           "discountAmount": null, "discountRate": 10,
                                           "maxDiscountAmount": 10000,
                                           "validUntil": "2026-12-31T14:59:59Z",
                                           "collectedAt": null},
                                         "items": [{"wishlistItemId": 1, "brand": null,
                                           "name": "상품", "category": "OUTER",
                                           "salePrice": 159000, "expectedPrice": 149000, "isMustBuy": true}]}
                                        """,
                                        JsonCompareMode.STRICT));
    }

    @Test
    @DisplayName("예산과 쿠폰이 없으면 필드를 빼지 않고 null로 준다")
    void preview_withoutBudgetAndCoupon_returnsNulls() throws Exception {
        given(previewService.preview(42L, List.of()))
                .willReturn(
                        new CombinationPreviewResponse(
                                Instant.parse("2026-12-26T05:00:00Z"),
                                null,
                                0,
                                0,
                                null,
                                0,
                                0,
                                0,
                                false,
                                null,
                                List.of()));

        preview("{\"wishlistItemIds\": []}")
                .andExpect(status().isOk())
                .andExpect(
                        content()
                                .json(
                                        """
                                        {"calculatedAt": "2026-12-26T05:00:00Z", "budget": null,
                                         "paymentAmount": 0, "savedAmount": 0,
                                         "remainingBudget": null, "productCouponDiscountAmount": 0,
                                         "gradeDiscountAmount": 0, "cartCouponDiscountAmount": 0,
                                         "isCartCouponAvailable": false,
                                         "cartCoupon": null, "items": []}
                                        """,
                                        JsonCompareMode.STRICT));
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "",
                "null",
                "{}",
                "[1]",
                "{\"wishlistItemIds\": null}",
                "{\"wishlistItemIds\": [1, null]}",
                "{\"wishlistItemIds\": 1}",
                "{\"wishlistItemIds\": [\"a\"]}",
                "{\"wishlistItemIds\": [99999999999999999999]}"
            })
    @DisplayName("본문이 없거나 번호 목록이 잘못됐으면 400(C001)이다")
    void preview_invalidBody_isBadRequest(String body) throws Exception {
        preview(body)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("C001"));

        then(previewService).should(never()).preview(any(), any());
    }

    @Test
    @DisplayName("번호는 500개까지 받고, 같은 번호여도 보낸 개수로 센다")
    void preview_moreThan500Ids_isBadRequest() throws Exception {
        preview(sameIds(500)).andExpect(status().isOk());

        preview(sameIds(501))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("C001"))
                .andExpect(jsonPath("$.fieldErrors[0].field").value("wishlistItemIds"));
    }

    @Test
    @DisplayName("위시리스트에 없는 번호면 404(W001)다")
    void preview_unknownItem_isNotFound() throws Exception {
        given(previewService.preview(42L, List.of(9L)))
                .willThrow(new BusinessException(ErrorCode.WISHLIST_ITEM_NOT_FOUND));

        preview("{\"wishlistItemIds\": [9]}")
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("W001"));
    }

    @Test
    @DisplayName("토큰이 없으면 401(A001)이다")
    void preview_withoutToken_isUnauthorized() throws Exception {
        mockMvc.perform(
                        post(PATH)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"wishlistItemIds\": [1]}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("A001"));
    }

    private static String sameIds(int count) {
        return Stream.generate(() -> "1")
                .limit(count)
                .collect(Collectors.joining(",", "{\"wishlistItemIds\": [", "]}"));
    }

    private ResultActions preview(String body) throws Exception {
        String token = new AccessTokenIssuer(jwtEncoder, Clock.systemUTC()).issue(42L).value();
        return mockMvc.perform(
                post(PATH)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body));
    }
}
