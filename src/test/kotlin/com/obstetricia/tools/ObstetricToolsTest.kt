package com.obstetricia.tools

import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import com.obstetricia.domain.enums.ClassificacaoRisco
import com.obstetricia.domain.service.Datacao
import com.obstetricia.domain.service.ResultadoRisco
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

class ObstetricToolsTest {
    @Test
    fun `Koog descobre somente as consultas clinicas anotadas`() {
        val mapper = jacksonObjectMapper()
        val datacao = GestationalAgeTools(Datacao(null, null, null, false), mapper)
        val risco = ObstetricRiskTools(
            ResultadoRisco(ClassificacaoRisco.VERMELHO, "Caso sintético", listOf("Alerta"), emptyList(), emptyList(), "teste"),
            mapper
        )
        val checklist = PrenatalChecklistTools(emptyList(), mapper)

        val ferramentas = listOf(datacao, risco, checklist).flatMap { it.asTools() }
        assertEquals(setOf("consultarDatacao", "consultarRisco", "consultarChecklist"), ferramentas.map { it.name }.toSet())
        assertEquals(0, mapper.readTree(risco.consultarRisco())["tempoAlvoMinutos"].asInt())
        assertFalse(mapper.readTree(datacao.consultarDatacao())["requerRevisao"].asBoolean())
        assertTrue(mapper.readTree(checklist.consultarChecklist()).isArray)
    }
}
