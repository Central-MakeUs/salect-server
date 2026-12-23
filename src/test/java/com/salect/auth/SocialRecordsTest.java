package com.salect.auth;

import static org.assertj.core.api.Assertions.assertThat;

import com.salect.auth.domain.SocialProvider;
import com.salect.auth.dto.SocialLoginRequest;
import com.salect.auth.service.SocialIdentity;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 요청 로그나 예외에 record가 찍혀도 민감값이 드러나지 않는지 확인한다. */
class SocialRecordsTest {

    @Test
    @DisplayName("로그인 요청을 문자열로 바꿔도 ID 토큰이 보이지 않는다")
    void socialLoginRequest_toString_masksIdToken() {
        assertThat(new SocialLoginRequest(SocialProvider.KAKAO, "id-token", "nonce").toString())
                .contains("KAKAO")
                .doesNotContain("id-token");
    }

    @Test
    @DisplayName("소셜 계정 식별자를 문자열로 바꿔도 사용자 식별자가 보이지 않는다")
    void socialIdentity_toString_masksUserId() {
        assertThat(new SocialIdentity(SocialProvider.KAKAO, "1001").toString())
                .contains("KAKAO")
                .doesNotContain("1001");
    }
}
