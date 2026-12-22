package com.salect.global.config;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/** 실제 MVC 응답에서 시각이 iOS가 바로 디코딩할 수 있는 모양으로 나가는지 검증한다. */
@WebMvcTest(UtcInstantSerializerTest.TimeTestController.class)
@Import(UtcInstantSerializerTest.TimeTestController.class)
@WithMockUser
class UtcInstantSerializerTest {

    @Autowired private MockMvc mockMvc;

    @Test
    @DisplayName("응답 시각은 UTC Z 표기, 초 단위로 나간다 (소수점 초는 버린다)")
    void instant_inResponse_isUtcSecondsWithZ() throws Exception {
        mockMvc.perform(get("/test/time"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.at").value("2026-12-22T05:12:00Z"));
    }

    record TimeResponse(Instant at) {}

    @RestController
    static class TimeTestController {

        @GetMapping("/test/time")
        TimeResponse time() {
            return new TimeResponse(Instant.parse("2026-12-22T05:12:00.123456789Z"));
        }
    }
}
