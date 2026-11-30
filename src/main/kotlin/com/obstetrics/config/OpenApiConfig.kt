package com.obstetrics.config

import io.swagger.v3.oas.models.Components
import io.swagger.v3.oas.models.OpenAPI
import io.swagger.v3.oas.models.security.SecurityRequirement
import io.swagger.v3.oas.models.security.SecurityScheme
import io.swagger.v3.oas.models.info.Info
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration

@Configuration(proxyBeanMethods = false)
class OpenApiConfig {
    @Bean
    fun obstetricOpenApi() = OpenAPI().info(
        Info().title("Gestacolhe").version("v1")
            .description("Protótipo de apoio à triagem obstétrica. Regras candidatas sujeitas à validação institucional.")
    ).components(Components().addSecuritySchemes("bearerAuth", SecurityScheme()
        .type(SecurityScheme.Type.HTTP).scheme("bearer").bearerFormat("JWT")))
        .addSecurityItem(SecurityRequirement().addList("bearerAuth"))
}
