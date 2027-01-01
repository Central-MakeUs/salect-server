package com.salect.appversion.dto;

import com.salect.appversion.domain.AppVersion;
import com.salect.appversion.domain.VersionNumber;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** 등록할 플랫폼 하나의 앱 버전 안내. 세 값을 모두 보낸다. */
public record AdminAppVersionRequest(
        @NotNull @Pattern(regexp = VersionNumber.REGEX, message = VERSION_MESSAGE)
                String minimumVersion,
        @NotNull @Pattern(regexp = VersionNumber.REGEX, message = VERSION_MESSAGE)
                String latestVersion,
        @NotNull
                @Size(max = AppVersion.MAX_STORE_URL_LENGTH)
                @Pattern(regexp = HTTPS_URL_REGEX, message = "https 주소여야 합니다")
                String storeUrl) {

    private static final String VERSION_MESSAGE = "1.2.3처럼 점으로 나눈 숫자 세 개여야 합니다";

    // 호스트의 마디 수를 제한하지 않으면 아주 긴 값을 검사하다 스택이 넘친다.
    // 앱이 그대로 열 수 있도록 주소에 쓸 수 있는 글자만 받는다. 한글은 %로 바꿔 보낸다
    private static final String HTTPS_URL_REGEX =
            "https://[A-Za-z0-9-]{1,63}(\\.[A-Za-z0-9-]{1,63}){1,10}"
                    + "([/?#][A-Za-z0-9._~:/?#\\[\\]@!$&'()*+,;=%-]*)?";

    /** 형식이 틀린 값은 @NotNull과 @Pattern이 알리므로 여기서는 지나간다. */
    @AssertTrue(message = "최소 버전이 최신 버전보다 높습니다")
    public boolean isVersionOrderValid() {
        if (!VersionNumber.isValid(minimumVersion) || !VersionNumber.isValid(latestVersion)) {
            return true;
        }
        return VersionNumber.parse(minimumVersion).compareTo(VersionNumber.parse(latestVersion))
                <= 0;
    }
}
