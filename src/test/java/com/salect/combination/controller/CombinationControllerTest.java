package com.salect.combination.controller;

import static org.mockito.BDDMockito.given;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.salect.auth.service.AccessTokenIssuer;
import com.salect.combination.domain.CombinationKind;
import com.salect.combination.domain.CouponSource;
import com.salect.combination.domain.RecommendationStatus;
import com.salect.combination.dto.AppliedCartCouponResponse;
import com.salect.combination.dto.CombinationItemResponse;
import com.salect.combination.dto.CombinationRecommendationsResponse;
import com.salect.combination.dto.CombinationResponse;
import com.salect.combination.dto.WishlistAmountResponse;
import com.salect.combination.service.CombinationPreviewService;
import com.salect.combination.service.CombinationService;
import com.salect.combination.service.SampleCombinationService;
import com.salect.combination.service.SavedCombinationService;
import com.salect.global.security.RestAccessDeniedHandler;
import com.salect.global.security.RestAuthEntryPoint;
import com.salect.global.security.SecurityConfig;
import com.salect.wishlist.domain.ProductCategory;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.json.JsonCompareMode;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(CombinationController.class)
@Import({SecurityConfig.class, RestAuthEntryPoint.class, RestAccessDeniedHandler.class})
class CombinationControllerTest {

    private static final String PATH = "/api/v1/combinations/recommendations";

    @Autowired private MockMvc mockMvc;
    @Autowired private JwtEncoder jwtEncoder;
    @MockitoBean private CombinationService combinationService;
    @MockitoBean private CombinationPreviewService previewService;
    @MockitoBean private SampleCombinationService sampleService;
    @MockitoBean private SavedCombinationService savedCombinationService;

    @Test
    @DisplayName("추천 결과를 정해진 필드 이름과 형식으로 주고, int 범위를 넘는 금액도 그대로 나온다")
    void getRecommendations_returnsAllFields() throws Exception {
        given(combinationService.recommend(42L))
                .willReturn(
                        new CombinationRecommendationsResponse(
                                RecommendationStatus.RECOMMENDED,
                                Instant.parse("2026-12-25T13:00:00.987Z"),
                                300_000,
                                new WishlistAmountResponse(500, 50_000_000_000L, -49_999_700_000L),
                                19_000,
                                true,
                                false,
                                List.of(
                                        new CombinationResponse(
                                                CombinationKind.MAX_DISCOUNT,
                                                149_000,
                                                7_000,
                                                151_000,
                                                2_000,
                                                5_000,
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
                                                3,
                                                5,
                                                null,
                                                List.of(
                                                        new CombinationItemResponse(
                                                                1L,
                                                                null,
                                                                "상품",
                                                                ProductCategory.OUTER,
                                                                159_000,
                                                                152_000,
                                                                149_000,
                                                                true))))));

        mockMvc.perform(get(PATH).header(HttpHeaders.AUTHORIZATION, bearer()))
                .andExpect(status().isOk())
                .andExpect(
                        content()
                                .json(
                                        """
                                        {"status": "RECOMMENDED",
                                         "calculatedAt": "2026-12-25T13:00:00Z",
                                         "budget": 300000,
                                         "wishlist": {"itemCount": 500,
                                           "paymentAmount": 50000000000,
                                           "remainingBudget": -49999700000},
                                         "cheapestSalePrice": 19000,
                                         "isCartCouponAvailable": true,
                                         "isSameForAllKinds": false,
                                         "combinations": [{
                                           "kind": "MAX_DISCOUNT",
                                           "paymentAmount": 149000,
                                           "savedAmount": 7000,
                                           "remainingBudget": 151000,
                                           "gradeDiscountAmount": 2000,
                                           "cartCouponDiscountAmount": 5000,
                                           "cartCoupon": {"source": "OWNED", "name": "생일 할인",
   "minAmount": 50000, "minCount": null,
                                             "discountAmount": null, "discountRate": 10,
                                             "maxDiscountAmount": 10000,
                                             "validUntil": "2026-12-31T14:59:59Z",
                                             "collectedAt": null},
                                           "belowLowestPriceCount": 3,
                                           "itemCountAfterCouponEnds": 5,
                                           "categoryCountAfterCouponEnds": null,
                                           "items": [{"wishlistItemId": 1, "brand": null,
                                             "name": "상품", "category": "OUTER",
                                             "salePrice": 159000, "couponPrice": 152000,
                                             "expectedPrice": 149000, "isMustBuy": true}]}]}
                                        """,
                                        JsonCompareMode.STRICT));
    }

    @Test
    @DisplayName("토큰이 없으면 401(A001)이다")
    void getRecommendations_withoutToken_isUnauthorized() throws Exception {
        mockMvc.perform(get(PATH))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("A001"));
    }

    private String bearer() {
        return "Bearer " + new AccessTokenIssuer(jwtEncoder, Clock.systemUTC()).issue(42L).value();
    }
}
