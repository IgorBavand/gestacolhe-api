package com.obstetrics.domain

import com.obstetrics.domain.service.GestationalAge
import com.obstetrics.domain.service.GestationalAgeValue
import com.obstetrics.domain.service.DatingMethod
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

class GestationalAgeTest {
    private val ageCalculator = on("2026-11-30")

    @Test
    fun `calculates age and due date across years from LMP`() {
        val result = ageCalculator.calculate(LocalDate.parse("2026-05-10"), null, null, null).estimate!!
        assertEquals(GestationalAgeValue(29, 1, DatingMethod.LMP), result.gestationalAge)
        assertEquals(LocalDate.parse("2027-02-14"), result.estimatedDueDate)
    }

    @Test
    fun `calculates age and due date across months from ultrasound`() {
        val result = ageCalculator.calculate(null, LocalDate.parse("2026-10-30"), 24, 5).estimate!!
        assertEquals(GestationalAgeValue(29, 1, DatingMethod.ULTRASOUND), result.gestationalAge)
        assertEquals(LocalDate.parse("2027-02-14"), result.estimatedDueDate)
    }

    @Test
    fun `includes leap day in gestational age`() {
        val result = on("2024-03-01").calculate(LocalDate.parse("2024-02-22"), null, null, null)
        assertEquals(GestationalAgeValue(1, 1, DatingMethod.LMP), result.estimate?.gestationalAge)
    }

    @Test
    fun `rejects LMP and ultrasound dates after the reference date`() {
        val futura = LocalDate.parse("2026-12-01")
        assertThrows(IllegalArgumentException::class.java) { ageCalculator.calculate(futura, null, null, null) }
        assertThrows(IllegalArgumentException::class.java) { ageCalculator.calculate(null, futura, 5, 0) }
    }

    @Test
    fun `requires all ultrasound fields to be valid`() {
        assertThrows(IllegalArgumentException::class.java) { ageCalculator.calculate(null, null, 24, 5) }
        assertThrows(IllegalArgumentException::class.java) {
            ageCalculator.calculate(null, LocalDate.parse("2026-10-30"), 24, 7)
        }
    }

    @Test
    fun `preserves conflicting dating estimates for review`() {
        val result = ageCalculator.calculate(LocalDate.parse("2026-05-10"), LocalDate.parse("2026-10-30"), 22, 5)
        assertEquals(14L, result.differenceDays)
        assertNotNull(result.lastMenstrualPeriod)
        assertNotNull(result.ultrasound)
        assertTrue(result.requiresReview)
        assertNull(result.estimate)
    }

    private fun on(date: String) = GestationalAge(Clock.fixed(Instant.parse("${date}T12:00:00Z"), ZoneOffset.UTC))
}
