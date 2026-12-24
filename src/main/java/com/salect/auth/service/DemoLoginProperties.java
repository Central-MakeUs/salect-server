package com.salect.auth.service;

import com.salect.auth.dto.DemoLoginRequest;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import org.springframework.boot.context.properties.ConfigurationProperties;

/** 심사용 데모 로그인 설정. 켰는데 아이디나 비밀번호가 틀리면 서버가 뜨지 않는다. items(JSON)는 {@link DemoWishlist}가 읽는다. */
@ConfigurationProperties("salect.demo-login")
public record DemoLoginProperties(boolean enabled, String id, String password, String items) {

    // 아이디를 추측할 수 있으면 누구나 비밀번호를 틀려 심사자를 잠글 수 있다
    private static final int MIN_ID_LENGTH = 12;
    private static final int MIN_PASSWORD_LENGTH = 20;

    // @Size 같은 검증 어노테이션은 실패 로그에 값을 그대로 찍으므로 직접 검사한다
    public DemoLoginProperties {
        id = id == null ? "" : id.strip();
        password = password == null ? "" : password.strip();
        items = items == null ? "" : items.strip();
        if (enabled && (id.length() < MIN_ID_LENGTH || id.length() > DemoLoginRequest.MAX_LENGTH)) {
            throw new IllegalStateException(
                    "데모 로그인을 켜려면 아이디(DEMO_LOGIN_ID)가 %d자 이상 %d자 이하여야 합니다."
                            .formatted(MIN_ID_LENGTH, DemoLoginRequest.MAX_LENGTH));
        }
        if (enabled
                && (password.length() < MIN_PASSWORD_LENGTH
                        || password.length() > DemoLoginRequest.MAX_LENGTH)) {
            throw new IllegalStateException(
                    "데모 로그인을 켜려면 비밀번호(DEMO_LOGIN_PASSWORD)가 %d자 이상 %d자 이하여야 합니다."
                            .formatted(MIN_PASSWORD_LENGTH, DemoLoginRequest.MAX_LENGTH));
        }
    }

    boolean matchesId(String candidate) {
        return isEqual(id, candidate);
    }

    boolean matchesPassword(String candidate) {
        return isEqual(password, candidate);
    }

    // 비교에 걸리는 시간으로 값을 추측하지 못하게 상수 시간으로 비교한다
    private static boolean isEqual(String expected, String candidate) {
        return MessageDigest.isEqual(
                expected.getBytes(StandardCharsets.UTF_8),
                candidate.getBytes(StandardCharsets.UTF_8));
    }

    // record 기본 toString은 비밀번호를 그대로 보여 준다
    @Override
    public String toString() {
        return "DemoLoginProperties[enabled=%s, id=%s, password=***]".formatted(enabled, id);
    }
}
