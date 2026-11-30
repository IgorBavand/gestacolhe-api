package com.obstetrics.application

import com.obstetrics.agent.AgentContext
import com.obstetrics.agent.ObstetricAgentService
import com.obstetrics.api.dto.SbarResponse
import com.obstetrics.api.dto.AiProcessingStatus
import com.obstetrics.api.dto.TriageRequest
import com.obstetrics.api.dto.TriageResponse
import com.obstetrics.domain.enums.RiskClassification
import com.obstetrics.domain.enums.ClinicalState
import com.obstetrics.domain.model.ClinicalData
import com.obstetrics.domain.model.ClinicalSign
import com.obstetrics.domain.protocol.PrenatalChecklist
import com.obstetrics.domain.service.GestationalAge
import com.obstetrics.domain.service.ObstetricRisk
import org.springframework.stereotype.Service

@Service
class TriageService(
    private val ageCalculator: GestationalAge,
    private val riskClassifier: ObstetricRisk,
    private val checklist: PrenatalChecklist,
    private val agent: ObstetricAgentService
) {
    suspend fun triage(request: TriageRequest): TriageResponse {
        val systolic = request.systolicBloodPressure
        val diastolic = request.diastolicBloodPressure
        require(systolic == null || diastolic == null || systolic > diastolic) {
            "Pressão sistólica deve ser maior que a diastólica."
        }
        require(request.reportedSymptoms.all { it.isNotBlank() && it.length <= 200 }) {
            "Cada sintoma relatado deve conter entre 1 e 200 caracteres."
        }
        val dating = ageCalculator.calculate(
            request.lastMenstrualPeriod, request.ultrasoundDate, request.ultrasoundAgeWeeks, request.ultrasoundAgeDays
        )
        val clinicalData = ClinicalData(
            systolic, diastolic, request.heartRate, request.temperature,
            ClinicalSign.entries.associateWith { request.clinicalSigns[it] ?: ClinicalState.UNKNOWN },
            request.encounterType
        )
        val risk = riskClassifier.classify(clinicalData)
        val weeks = listOfNotNull(dating.lastMenstrualPeriod, dating.ultrasound).map { it.gestationalAge.weeks }.toSet()
        val items = checklist.generate(weeks, request.firstPrenatalVisit, request.prenatalHistory)
        val gestationalAge = dating.estimate?.gestationalAge
        val highPriority = risk.color == RiskClassification.RED || risk.color == RiskClassification.ORANGE
        val bloodPressure = if (systolic == null && diastolic == null) null else
            "${systolic ?: "?"}/${diastolic ?: "?"} mmHg"
        val aiResponse = if (highPriority) null else agent.generate(
            AgentContext(
                request.chiefComplaint.trim(), request.reportedSymptoms.map(String::trim), bloodPressure,
                clinicalData.heartRate, clinicalData.temperature, dating, risk, items
            )
        )
        val status = when {
            highPriority -> AiProcessingStatus.SKIPPED_FOR_PRIORITY
            aiResponse != null -> AiProcessingStatus.COMPLETED
            else -> AiProcessingStatus.UNAVAILABLE
        }
        val assessment = buildList {
            add("Classificação candidata: ${risk.color?.wireName ?: risk.status}.")
            if (bloodPressure != null) add("PA $bloodPressure.")
            clinicalData.heartRate?.let { add("FC $it bpm.") }
            clinicalData.temperature?.let { add("Temperatura $it °C.") }
            gestationalAge?.let { add("IG ${it.weeks} semanas e ${it.days} dias por ${it.method.wireName}.") }
            if (dating.requiresReview) add("Datação divergente. Revisar ambas as estimativas.")
            if (risk.warningSigns.isNotEmpty()) add("Alertas: ${risk.warningSigns.joinToString()}.")
            if (risk.missingClinicalData.isNotEmpty()) add("Há dados clínicos a confirmar.")
        }.joinToString(" ")
        val recommendation = when (risk.color) {
            RiskClassification.RED -> "Sinalizar imediatamente à equipe presencial e seguir o fluxo institucional."
            RiskClassification.ORANGE -> "Priorizar avaliação presencial e sinalizar os alertas à equipe."
            null -> "Completar avaliação presencial e esclarecer dados clínicos pendentes."
            else -> "Revisar a prioridade sugerida com a equipe conforme o protocolo institucional."
        }
        return TriageResponse(
            gestationalAge, dating.estimate?.estimatedDueDate, dating, risk, risk.warningSigns, items,
            aiResponse?.followUpQuestions.orEmpty(),
            SbarResponse(
                aiResponse?.situation ?: "Motivo relatado: ${request.chiefComplaint.trim()}",
                aiResponse?.background ?: when {
                    dating.requiresReview -> "Há duas estimativas gestacionais divergentes."
                    gestationalAge != null -> "Datação disponível pelo método ${gestationalAge.method.wireName}."
                    else -> "Datação gestacional não informada."
                },
                assessment, recommendation
            ),
            status,
            when (status) {
                AiProcessingStatus.UNAVAILABLE -> "Geração por IA indisponível."
                AiProcessingStatus.SKIPPED_FOR_PRIORITY -> "Resultados imediatos por prioridade clínica."
                else -> null
            },
            "Protótipo de apoio à decisão. Não substitui avaliação presencial, protocolos institucionais ou julgamento profissional."
        )
    }
}
