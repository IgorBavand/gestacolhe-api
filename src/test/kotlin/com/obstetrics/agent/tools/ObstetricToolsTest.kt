package com.obstetrics.agent.tools

import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import com.obstetrics.domain.enums.RiskClassification
import com.obstetrics.domain.service.GestationalDating
import com.obstetrics.domain.service.RiskResult
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

class ObstetricToolsTest {
    @Test
    fun `Koog discovers only annotated clinical queries`() {
        val mapper = jacksonObjectMapper()
        val dating = GestationalAgeTools(GestationalDating(null, null, null, false), mapper)
        val risk = ObstetricRiskTools(
            RiskResult(RiskClassification.RED, "Caso sintético", listOf("Alerta"), emptyList(), emptyList(), "teste"),
            mapper
        )
        val checklist = PrenatalChecklistTools(emptyList(), mapper)

        val tools = listOf(dating, risk, checklist).flatMap { it.asTools() }
        assertEquals(setOf("getGestationalDating", "getObstetricRisk", "getPrenatalChecklist"), tools.map { it.name }.toSet())
        assertEquals(0, mapper.readTree(risk.getObstetricRisk())["tempoAlvoMinutos"].asInt())
        assertFalse(mapper.readTree(dating.getGestationalDating())["requerRevisao"].asBoolean())
        assertTrue(mapper.readTree(checklist.getPrenatalChecklist()).isArray)
    }
}
