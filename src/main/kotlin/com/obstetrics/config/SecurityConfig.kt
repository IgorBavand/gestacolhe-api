package com.obstetrics.config

import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.security.config.web.server.ServerHttpSecurity
import org.springframework.security.web.server.SecurityWebFilterChain
import org.springframework.security.web.server.context.NoOpServerSecurityContextRepository
import org.springframework.web.cors.CorsConfiguration
import org.springframework.web.cors.reactive.UrlBasedCorsConfigurationSource

@Configuration(proxyBeanMethods = false)
class SecurityConfig {
    @Bean
    fun securityFilterChain(http: ServerHttpSecurity, properties: CorsProperties): SecurityWebFilterChain {
        require(properties.allowedOrigins.none { '*' in it }) { "Configure origens CORS explícitas." }
        val cors = UrlBasedCorsConfigurationSource().apply {
            registerCorsConfiguration("/api/**", CorsConfiguration().apply {
                allowedOrigins = properties.allowedOrigins
                allowedMethods = listOf("GET", "POST", "PUT", "PATCH", "OPTIONS")
                allowedHeaders = listOf("Authorization", "Content-Type", "Idempotency-Key")
                exposedHeaders = listOf("X-Request-Id")
            })
        }
        return http.csrf { it.disable() }
            .securityContextRepository(NoOpServerSecurityContextRepository.getInstance())
            .cors { it.configurationSource(cors) }
            .authorizeExchange {
                it.pathMatchers("/swagger-ui.html", "/swagger-ui/**", "/webjars/**", "/v3/api-docs/**").permitAll()
                    .anyExchange().authenticated()
            }
            .oauth2ResourceServer { it.jwt {} }
            .build()
    }
}
