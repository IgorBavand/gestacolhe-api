package com.obstetricia.config

import org.springframework.boot.context.properties.ConfigurationProperties
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.http.HttpHeaders
import org.springframework.web.reactive.config.CorsRegistry
import org.springframework.web.reactive.config.WebFluxConfigurer
import org.springframework.web.server.WebFilter

@ConfigurationProperties("app.cors")
data class CorsProperties(val allowedOrigins: List<String>)

@Configuration(proxyBeanMethods = false)
class CorsConfig(private val properties: CorsProperties) : WebFluxConfigurer {
    override fun addCorsMappings(registry: CorsRegistry) {
        require(properties.allowedOrigins.none { '*' in it }) { "Configure origens CORS explícitas." }
        registry.addMapping("/api/**")
            .allowedOrigins(*properties.allowedOrigins.toTypedArray())
            .allowedMethods("POST", "OPTIONS")
            .allowedHeaders(HttpHeaders.CONTENT_TYPE)
            .exposedHeaders("X-Request-Id")
    }

    @Bean
    fun responseHeaders() = WebFilter { exchange, chain ->
        exchange.response.headers.set("X-Request-Id", exchange.request.id)
        if (exchange.request.path.value().startsWith("/api/")) {
            exchange.response.headers.set(HttpHeaders.CACHE_CONTROL, "no-store")
        }
        chain.filter(exchange)
    }
}
