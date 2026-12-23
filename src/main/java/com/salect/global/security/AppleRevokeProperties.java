package com.salect.global.security;

import java.net.URI;
import org.springframework.boot.context.properties.ConfigurationProperties;

/** 애플 연결 끊기 설정. privateKey는 .p8 파일 내용(PEM)이다. */
@ConfigurationProperties("salect.apple.revoke")
public record AppleRevokeProperties(
        String teamId, String keyId, String privateKey, URI tokenUri, URI revokeUri) {

    public AppleRevokeProperties {
        teamId = teamId == null ? "" : teamId.strip();
        keyId = keyId == null ? "" : keyId.strip();
        privateKey = privateKey == null ? "" : privateKey.strip();
    }

    // record 기본 toString은 개인 키를 그대로 보여 준다
    @Override
    public String toString() {
        return "AppleRevokeProperties[teamId=%s, keyId=%s, privateKey=***, tokenUri=%s, revokeUri=%s]"
                .formatted(teamId, keyId, tokenUri, revokeUri);
    }
}
