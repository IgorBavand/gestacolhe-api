package com.obstetrics.config

import org.springframework.boot.context.properties.ConfigurationProperties
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.core.Ordered
import org.springframework.core.annotation.Order
import org.springframework.http.HttpHeaders
import org.springframework.web.server.WebFilter

@ConfigurationProperties("app.cors")
data class CorsProperties(val allowedOrigins: List<String>)

@Configuration(proxyBeanMethods = false)
class CorsConfig {
    @Bean
    @Order(Ordered.HIGHEST_PRECEDENCE)
    fun responseHeaders() = WebFilter { exchange, chain ->
        exchange.response.headers.set("X-Request-Id", exchange.request.id)
        if (exchange.request.path.value().startsWith("/api/")) {
            exchange.response.headers.set(HttpHeaders.CACHE_CONTROL, "no-store")
        }
        chain.filter(exchange)
    }
}
