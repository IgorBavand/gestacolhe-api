package com.obstetrics.domain.service

import com.fasterxml.jackson.annotation.JsonProperty
import com.obstetrics.domain.enums.RiskClassification
import com.obstetrics.domain.enums.RiskClassification.*
import com.obstetrics.domain.enums.ClinicalState
import com.obstetrics.domain.enums.EncounterType
import com.obstetrics.domain.model.ClinicalData
import com.obstetrics.domain.model.ClinicalSign
import com.obstetrics.domain.model.ClinicalSign.*

data class TriggeredRule(
    val id: String,
    @get:JsonProperty("cor")
    @param:JsonProperty("cor")
    val color: RiskClassification,
    @get:JsonProperty("descricao")
    @param:JsonProperty("descricao")
    val description: String
)
data class RiskResult(
    @get:JsonProperty("cor")
    @param:JsonProperty("cor")
    val color: RiskClassification?,
    @get:JsonProperty("justificativa")
    @param:JsonProperty("justificativa")
    val rationale: String,
    @get:JsonProperty("sinaisAlerta")
    @param:JsonProperty("sinaisAlerta")
    val warningSigns: List<String>,
    @get:JsonProperty("regrasAcionadas")
    @param:JsonProperty("regrasAcionadas")
    val triggeredRules: List<TriggeredRule>,
    @get:JsonProperty("dadosClinicosAusentes")
    @param:JsonProperty("dadosClinicosAusentes")
    val missingClinicalData: List<String>,
    @get:JsonProperty("versaoProtocolo")
    @param:JsonProperty("versaoProtocolo")
    val protocolVersion: String
) {
    @get:JsonProperty(access = JsonProperty.Access.READ_ONLY)
    val status: String get() = if (color == null) "INCONCLUSIVA" else "SUGERIDA"
    @get:JsonProperty(value = "prioridade", access = JsonProperty.Access.READ_ONLY)
    val priority: Int? get() = color?.priority
    @get:JsonProperty(value = "descricao", access = JsonProperty.Access.READ_ONLY)
    val description: String? get() = color?.description
    @get:JsonProperty(value = "tempoAlvoMinutos", access = JsonProperty.Access.READ_ONLY)
    val targetMinutes: Int? get() = color?.targetMinutes
}

class ObstetricRisk(
    private val version: String,
    private val feverCelsius: Double
) {
    fun classify(data: ClinicalData): RiskResult {
        val presentSigns = ClinicalSign.entries.filter { data.signs[it] == ClinicalState.PRESENT }
        val missingData = buildList {
            if (data.systolicBloodPressure == null) add("paSistolica")
            if (data.diastolicBloodPressure == null) add("paDiastolica")
            if (data.heartRate == null) add("frequenciaCardiaca")
            if (data.temperature == null) add("temperatura")
            ClinicalSign.entries.filter { data.signs[it] == null || data.signs[it] == ClinicalState.UNKNOWN }
                .forEach { add("sinaisClinicos.${it.wireName}") }
        }
        val systolic = data.systolicBloodPressure ?: 0
        val diastolic = data.diastolicBloodPressure ?: 0
        val hypertension = systolic >= 140 || diastolic >= 90
        val severeHypertension = systolic >= 160 || diastolic >= 110
        val hypertensionSymptoms = listOf(SEVERE_HEADACHE, VISUAL_DISTURBANCE, EPIGASTRIC_PAIN)
            .filter { it in presentSigns }
        val measuredFever = data.temperature?.let { it >= feverCelsius } == true
        val rules = buildList {
            presentSigns.forEach { sign ->
                val color = when (sign) {
                    SEIZURE_OR_ECLAMPSIA, HEMODYNAMIC_INSTABILITY, SEVERE_HEMORRHAGE,
                    CORD_PROLAPSE, SEVERE_FETAL_BRADYCARDIA -> RED
                    IMPENDING_ECLAMPSIA, MODERATE_OR_HEAVY_BLEEDING, CLINICALLY_RELEVANT_REDUCED_FETAL_MOVEMENT -> ORANGE
                    SUSPECTED_AMNIOTIC_FLUID_LEAK, ACTIVE_LABOR, CLINICALLY_RELEVANT_FEVER -> YELLOW
                    SEVERE_HEADACHE, VISUAL_DISTURBANCE, EPIGASTRIC_PAIN -> null
                }
                if (color != null) add(TriggeredRule(sign.wireName, color, sign.description))
            }
            if (severeHypertension) add(TriggeredRule("PA_GRAVE", ORANGE, "Pressão arterial em faixa grave"))
            if (hypertension && hypertensionSymptoms.isNotEmpty()) {
                add(TriggeredRule("PA_COM_SINTOMAS", ORANGE, "Hipertensão associada a sintomas de alerta"))
            }
            if (hypertension && !severeHypertension) add(TriggeredRule("PA_ELEVADA", YELLOW, "Pressão arterial elevada"))
            if (measuredFever) add(TriggeredRule("FEBRE_MEDIDA", YELLOW, "Temperatura elevada no limiar candidato"))
            if (isEmpty() && missingData.isEmpty() && presentSigns.isEmpty()) {
                when (data.encounterType) {
                    EncounterType.MILD_STABLE_COMPLAINT -> add(TriggeredRule("QUEIXA_LEVE", GREEN, "Queixa leve e estável avaliada"))
                    EncounterType.ADMINISTRATIVE, EncounterType.ROUTINE_WITHOUT_ACUTE_COMPLAINT ->
                        add(TriggeredRule("ROTINA", BLUE, "Demanda administrativa ou de rotina avaliada"))
                    else -> Unit
                }
            }
        }.sortedBy { it.color.priority }
        val alerts = buildList {
            if (hypertension) add("Pressão arterial elevada")
            if (measuredFever) add("Temperatura elevada")
            addAll(presentSigns.map { it.description })
        }
        val highestPriorityRule = rules.firstOrNull()
        return RiskResult(
            highestPriorityRule?.color, highestPriorityRule?.description ?: "Dados insuficientes ou contexto requer avaliação presencial.",
            alerts, rules, missingData + if (data.encounterType == null) listOf("tipoDemanda") else emptyList(), version
        )
    }
}
