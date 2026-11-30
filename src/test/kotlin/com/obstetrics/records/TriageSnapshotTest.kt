package com.obstetrics.records

import com.fasterxml.jackson.databind.DeserializationFeature
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule
import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import com.obstetrics.api.dto.AiProcessingStatus
import com.obstetrics.api.dto.SbarResponse
import com.obstetrics.api.dto.TriageResponse
import com.obstetrics.domain.enums.RiskClassification
import com.obstetrics.domain.service.GestationalAge
import com.obstetrics.domain.service.RiskResult
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

class TriageSnapshotTest {
    @Test
    fun `round trips persisted results with computed JSON properties and strict decoding`() {
        val mapper = jacksonObjectMapper().registerModule(JavaTimeModule())
            .enable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
        val clock = Clock.fixed(Instant.parse("2026-11-30T12:00:00Z"), ZoneOffset.UTC)
        val dating = GestationalAge(clock).calculate(LocalDate.of(2026, 5, 10), null, null, null)
        val risk = RiskResult(RiskClassification.YELLOW, "Caso sintético", emptyList(), emptyList(), emptyList(), "test")
        val result = TriageResponse(
            dating.estimate?.gestationalAge, dating.estimate?.estimatedDueDate, dating, risk, emptyList(),
            emptyList(), emptyList(), SbarResponse("Situação", "Histórico", "Avaliação", "Recomendação"),
            AiProcessingStatus.UNAVAILABLE, "IA indisponível", "Protocolo candidato"
        )
        val serialized = mapper.writeValueAsString(result)
        val restored = mapper.readValue(serialized, TriageResponse::class.java)
        assertEquals(result, restored)
        assertEquals(30, mapper.readTree(serialized).path("classificacaoRisco").path("tempoAlvoMinutos").asInt())
    }
}
