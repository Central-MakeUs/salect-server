package com.salect.global.swagger;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Swagger(OpenAPI) 공통 설정 (컨벤션 5.5). local·dev에서만 켜지고 prod에서는 꺼진다 (application-prod.yml).
 *
 * <p>모든 API는 기본으로 Bearer 토큰이 필요하다고 표시한다. 공개 API는 XxxApiDocs 메서드에 {@code @SecurityRequirements()}(빈
 * 값)를 단다.
 */
@Configuration
public class SwaggerConfig {

    public static final String BEARER_AUTH = "bearerAuth";

    @Bean
    public OpenAPI openAPI() {
        return new OpenAPI()
                .info(
                        new Info()
                                .title("SALECT API")
                                .description(
                                        """
                                세일 기간 실제 할인율과 예산으로 구매 조합을 설계하는 SALECT 앱 API.
                                에러는 ProblemDetail(application/problem+json)이며, 앱은 `code` 값으로 분기한다.""")
                                .version("v1"))
                .components(
                        new Components()
                                .addSecuritySchemes(
                                        BEARER_AUTH,
                                        new SecurityScheme()
                                                .type(SecurityScheme.Type.HTTP)
                                                .scheme("bearer")
                                                .bearerFormat("JWT")))
                .addSecurityItem(new SecurityRequirement().addList(BEARER_AUTH));
    }
}
