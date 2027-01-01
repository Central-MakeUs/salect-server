package com.salect.terms.controller;

import static org.mockito.BDDMockito.given;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.salect.global.security.RestAccessDeniedHandler;
import com.salect.global.security.RestAuthEntryPoint;
import com.salect.global.security.SecurityConfig;
import com.salect.terms.domain.TermsType;
import com.salect.terms.dto.TermsResponse;
import com.salect.terms.service.TermsService;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.json.JsonCompareMode;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(TermsController.class)
@Import({SecurityConfig.class, RestAuthEntryPoint.class, RestAccessDeniedHandler.class})
class TermsControllerTest {

    @Autowired private MockMvc mockMvc;
    @MockitoBean private TermsService termsService;

    @Test
    @DisplayName("현재 약관 목록을 인증 없이 조회한다")
    void getTerms_withoutAuth_returnsTerms() throws Exception {
        given(termsService.getCurrentTerms())
                .willReturn(
                        List.of(
                                new TermsResponse(
                                        TermsType.SERVICE,
                                        "1",
                                        "이용약관",
                                        "https://example.com/service",
                                        true,
                                        true),
                                new TermsResponse(
                                        TermsType.AGE_OVER_14,
                                        "1",
                                        "만 14세 이상 확인",
                                        null,
                                        true,
                                        true),
                                new TermsResponse(
                                        TermsType.PRIVACY,
                                        "2",
                                        "개인정보 처리방침",
                                        "https://example.com/privacy",
                                        false,
                                        false)));

        mockMvc.perform(get("/api/v1/terms"))
                .andExpect(status().isOk())
                .andExpect(
                        content()
                                .json(
                                        """
                                        [{"type": "SERVICE", "version": "1", "title": "이용약관",
                                          "url": "https://example.com/service", "required": true,
                                          "isAgreementNeeded": true},
                                         {"type": "AGE_OVER_14", "version": "1", "title": "만 14세 이상 확인",
                                          "url": null, "required": true, "isAgreementNeeded": true},
                                         {"type": "PRIVACY", "version": "2", "title": "개인정보 처리방침",
                                          "url": "https://example.com/privacy", "required": false,
                                          "isAgreementNeeded": false}]
                                        """,
                                        JsonCompareMode.STRICT));
    }
}
