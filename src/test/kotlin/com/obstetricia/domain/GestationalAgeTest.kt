package com.obstetricia.domain

import com.obstetricia.domain.service.GestationalAge
import com.obstetricia.domain.service.IdadeGestacional
import com.obstetricia.domain.service.MetodoDatacao
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

class GestationalAgeTest {
    private val calculadora = on("2026-11-30")

    @Test
    fun `DUM calcula semanas e DPP em outro ano`() {
        val resultado = calculadora.calcular(LocalDate.parse("2026-05-10"), null, null, null).estimativa!!
        assertEquals(IdadeGestacional(29, 1, MetodoDatacao.DUM), resultado.idadeGestacional)
        assertEquals(LocalDate.parse("2027-02-14"), resultado.dppIso)
    }

    @Test
    fun `ultrassom calcula IG e DPP atraves de meses`() {
        val resultado = calculadora.calcular(null, LocalDate.parse("2026-10-30"), 24, 5).estimativa!!
        assertEquals(IdadeGestacional(29, 1, MetodoDatacao.ULTRASSOM), resultado.idadeGestacional)
        assertEquals(LocalDate.parse("2027-02-14"), resultado.dppIso)
    }

    @Test
    fun `ano bissexto inclui 29 de fevereiro`() {
        val resultado = on("2024-03-01").calcular(LocalDate.parse("2024-02-22"), null, null, null)
        assertEquals(IdadeGestacional(1, 1, MetodoDatacao.DUM), resultado.estimativa?.idadeGestacional)
    }

    @Test
    fun `referencia anterior a DUM e exame invalida calculo`() {
        val futura = LocalDate.parse("2026-12-01")
        assertThrows(IllegalArgumentException::class.java) { calculadora.calcular(futura, null, null, null) }
        assertThrows(IllegalArgumentException::class.java) { calculadora.calcular(null, futura, 5, 0) }
    }

    @Test
    fun `ultrassom exige todos os componentes validos`() {
        assertThrows(IllegalArgumentException::class.java) { calculadora.calcular(null, null, 24, 5) }
        assertThrows(IllegalArgumentException::class.java) {
            calculadora.calcular(null, LocalDate.parse("2026-10-30"), 24, 7)
        }
    }

    @Test
    fun `divergencia preserva ambas estimativas e pede revisao`() {
        val resultado = calculadora.calcular(LocalDate.parse("2026-05-10"), LocalDate.parse("2026-10-30"), 22, 5)
        assertEquals(14L, resultado.diferencaDias)
        assertNotNull(resultado.dum)
        assertNotNull(resultado.ultrassom)
        assertTrue(resultado.requerRevisao)
        assertNull(resultado.estimativa)
    }

    private fun on(date: String) = GestationalAge(Clock.fixed(Instant.parse("${date}T12:00:00Z"), ZoneOffset.UTC))
}
