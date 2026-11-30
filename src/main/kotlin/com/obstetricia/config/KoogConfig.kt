package com.obstetricia.config

import com.fasterxml.jackson.databind.ObjectMapper
import com.fasterxml.jackson.module.kotlin.KotlinFeature
import com.fasterxml.jackson.module.kotlin.KotlinModule
import com.obstetricia.domain.protocol.PrenatalChecklist
import com.obstetricia.domain.protocol.ProtocoloPreNatal
import com.obstetricia.domain.service.GestationalAge
import com.obstetricia.domain.service.ObstetricRisk
import org.springframework.boot.context.properties.ConfigurationProperties
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.core.io.ResourceLoader
import java.time.Clock
import java.time.ZoneId

@ConfigurationProperties("protocolos")
data class ClinicalProperties(
    val fuso: String,
    val versaoRisco: String,
    val febreCelsius: Double,
    val prenatal: String
) {
    init {
        require(versaoRisco.isNotBlank())
        require(febreCelsius in 37.0..40.0)
    }
}

@Configuration(proxyBeanMethods = false)
class KoogConfig {
    @Bean
    fun kotlinModule(): KotlinModule = KotlinModule.Builder().enable(KotlinFeature.StrictNullChecks).build()

    @Bean
    fun clock(properties: ClinicalProperties): Clock = Clock.system(ZoneId.of(properties.fuso))

    @Bean
    fun gestationalAge(clock: Clock) = GestationalAge(clock)

    @Bean
    fun obstetricRisk(properties: ClinicalProperties) =
        ObstetricRisk(properties.versaoRisco, properties.febreCelsius)

    @Bean
    fun prenatalChecklist(properties: ClinicalProperties, resources: ResourceLoader, mapper: ObjectMapper): PrenatalChecklist {
        require(properties.prenatal.startsWith("classpath:") || properties.prenatal.startsWith("file:"))
        val protocolo = resources.getResource(properties.prenatal).inputStream.use {
            mapper.readValue(it, ProtocoloPreNatal::class.java)
        }
        return PrenatalChecklist(protocolo)
    }
}
