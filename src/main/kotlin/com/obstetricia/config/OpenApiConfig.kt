package com.obstetricia.config

import io.swagger.v3.oas.models.OpenAPI
import io.swagger.v3.oas.models.info.Info
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration

@Configuration(proxyBeanMethods = false)
class OpenApiConfig {
    @Bean
    fun obstetriciaOpenApi() = OpenAPI().info(
        Info().title("Gestacolhe").version("v1")
            .description("Protótipo de apoio à triagem obstétrica. Regras candidatas sujeitas à validação institucional.")
    )
}
