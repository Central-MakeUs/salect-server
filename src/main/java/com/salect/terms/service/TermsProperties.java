package com.salect.terms.service;

import com.salect.terms.domain.TermsType;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/** 현재 유효한 약관 목록 설정. 비어 있으면 동의 없이 가입되므로 서버가 뜨지 않게 한다. */
@Validated
@ConfigurationProperties("salect.terms")
public record TermsProperties(@NotEmpty List<@Valid Item> items) {

    public record Item(
            @NotNull TermsType type,
            @NotBlank String version,
            @NotBlank String title,
            @NotBlank String url,
            boolean required) {}
}
