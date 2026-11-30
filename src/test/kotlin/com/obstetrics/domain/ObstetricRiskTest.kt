package com.obstetrics.domain

import com.obstetrics.domain.enums.RiskClassification
import com.obstetrics.domain.enums.RiskClassification.*
import com.obstetrics.domain.enums.ClinicalState.*
import com.obstetrics.domain.enums.EncounterType
import com.obstetrics.domain.model.ClinicalData
import com.obstetrics.domain.model.ClinicalSign
import com.obstetrics.domain.model.ClinicalSign.*
import com.obstetrics.domain.service.ObstetricRisk
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource

class ObstetricRiskTest {
    private val riskClassifier = ObstetricRisk("candidato-teste", 38.0)
    private val data = ClinicalData(
        120, 80, 90, 36.7, ClinicalSign.entries.associateWith { ABSENT }, EncounterType.MILD_STABLE_COMPLAINT
    )

    @ParameterizedTest
    @CsvSource("139,89,GREEN", "140,89,YELLOW", "159,89,YELLOW", "160,89,ORANGE",
        "139,90,YELLOW", "139,109,YELLOW", "139,110,ORANGE")
    fun thresholds(systolic: Int, diastolic: Int, color: RiskClassification) {
        assertEquals(color, riskClassifier.classify(data.copy(systolicBloodPressure = systolic, diastolicBloodPressure = diastolic)).color)
    }

    @Test
    fun `accepts blue for routine encounters with explicitly absent signs`() {
        assertEquals(BLUE, riskClassifier.classify(data.copy(encounterType = EncounterType.ADMINISTRATIVE)).color)
    }

    @Test
    fun `escalates hypertension with visual disturbance`() {
        val risk = riskClassifier.classify(
            data.copy(systolicBloodPressure = 150, signs = data.signs + (VISUAL_DISTURBANCE to PRESENT))
        )
        assertEquals(ORANGE, risk.color)
        assertEquals(listOf("PA_COM_SINTOMAS", "PA_ELEVADA"), risk.triggeredRules.map { it.id })
    }

    @Test
    fun `uses the highest priority and preserves all alerts`() {
        val risk = riskClassifier.classify(data.copy(systolicBloodPressure = 160, signs = mapOf(
            SEIZURE_OR_ECLAMPSIA to PRESENT, SUSPECTED_AMNIOTIC_FLUID_LEAK to PRESENT
        )))
        assertEquals(RED, risk.color)
        assertEquals(0, risk.targetMinutes)
        assertEquals(listOf(RED, ORANGE, YELLOW), risk.triggeredRules.map { it.color })
        assertTrue(risk.warningSigns.contains(SUSPECTED_AMNIOTIC_FLUID_LEAK.description))
    }

    @Test
    fun `prevents low priority when essential data is missing`() {
        for (encounterType in listOf(EncounterType.ADMINISTRATIVE, EncounterType.MILD_STABLE_COMPLAINT)) {
            val risk = riskClassifier.classify(data.copy(
                encounterType = encounterType, heartRate = null, signs = mapOf(CORD_PROLAPSE to UNKNOWN)
            ))
            assertNull(risk.color)
            assertEquals("INCONCLUSIVA", risk.status)
            assertTrue("frequenciaCardiaca" in risk.missingClinicalData)
            assertTrue("sinaisClinicos.PROLAPSO_CORDAO" in risk.missingClinicalData)
        }
    }

    @Test
    fun `recognizes fever and suspected amniotic fluid leak`() {
        assertEquals(YELLOW, riskClassifier.classify(data.copy(temperature = 38.0)).color)
        assertEquals(YELLOW, riskClassifier.classify(data.copy(
            temperature = null, signs = mapOf(CLINICALLY_RELEVANT_FEVER to PRESENT, SUSPECTED_AMNIOTIC_FLUID_LEAK to PRESENT)
        )).color)
    }
}
