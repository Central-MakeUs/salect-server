package com.salect.terms.service;

import com.salect.terms.domain.TermsType;
import jakarta.validation.Valid;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import java.util.EnumSet;
import java.util.List;
import java.util.stream.Collectors;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/** 현재 유효한 약관 목록 설정. 잘못되면 동의를 빠뜨리거나 잘못 받으므로 서버가 뜨지 않게 한다. */
@Validated
@ConfigurationProperties("salect.terms")
public record TermsProperties(@NotEmpty List<@Valid Item> items) {

    @AssertTrue(message = "약관은 종류마다 하나씩 있어야 합니다")
    public boolean isEachTypeOnce() {
        return items != null
                && items.size() == TermsType.values().length
                && items.stream()
                        .map(Item::type)
                        .collect(Collectors.toSet())
                        .equals(EnumSet.allOf(TermsType.class));
    }

    /** url은 보여 줄 문서가 없으면 null이다. 가입할 때 동의를 받지 않는 항목은 isAgreementNeeded가 false다. */
    public record Item(
            @NotNull TermsType type,
            @NotBlank String version,
            @NotBlank String title,
            @Pattern(regexp = ".*\\S.*") String url,
            boolean required,
            boolean isAgreementNeeded) {

        // 광고 수신은 회원이 고를 수 있어야 한다
        @AssertTrue(message = "필수 여부와 동의를 받는지가 약관 종류와 맞지 않습니다")
        public boolean isConsentRuleValid() {
            return switch (type) {
                case SERVICE, AGE_OVER_14 -> required && isAgreementNeeded;
                case BENEFIT_NOTIFICATION -> !required && isAgreementNeeded;
                case PRIVACY -> !required && !isAgreementNeeded;
                case null -> true;
            };
        }
    }
}
