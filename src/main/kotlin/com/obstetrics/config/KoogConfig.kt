package com.obstetrics.config

import com.fasterxml.jackson.databind.ObjectMapper
import com.fasterxml.jackson.module.kotlin.KotlinFeature
import com.fasterxml.jackson.module.kotlin.KotlinModule
import com.obstetrics.domain.protocol.PrenatalChecklist
import com.obstetrics.domain.protocol.PrenatalProtocol
import com.obstetrics.domain.service.GestationalAge
import com.obstetrics.domain.service.ObstetricRisk
import org.springframework.boot.context.properties.ConfigurationProperties
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.core.io.ResourceLoader
import java.time.Clock
import java.time.ZoneId

@ConfigurationProperties("protocols")
data class ClinicalProperties(
    val timeZone: String,
    val riskVersion: String,
    val feverCelsius: Double,
    val prenatalLocation: String
) {
    init {
        require(riskVersion.isNotBlank())
        require(feverCelsius in 37.0..40.0)
    }
}

@Configuration(proxyBeanMethods = false)
class KoogConfig {
    @Bean
    fun kotlinModule(): KotlinModule = KotlinModule.Builder().enable(KotlinFeature.StrictNullChecks).build()

    @Bean
    fun clock(properties: ClinicalProperties): Clock = Clock.system(ZoneId.of(properties.timeZone))

    @Bean
    fun gestationalAge(clock: Clock) = GestationalAge(clock)

    @Bean
    fun obstetricRisk(properties: ClinicalProperties) =
        ObstetricRisk(properties.riskVersion, properties.feverCelsius)

    @Bean
    fun prenatalChecklist(properties: ClinicalProperties, resources: ResourceLoader, mapper: ObjectMapper): PrenatalChecklist {
        require(properties.prenatalLocation.startsWith("classpath:") || properties.prenatalLocation.startsWith("file:"))
        val protocol = resources.getResource(properties.prenatalLocation).inputStream.use {
            mapper.readValue(it, PrenatalProtocol::class.java)
        }
        return PrenatalChecklist(protocol)
    }
}
