package com.obstetrics.api.dto

import com.fasterxml.jackson.annotation.JsonProperty
import com.obstetrics.domain.protocol.ChecklistItem
import com.obstetrics.domain.service.GestationalDating
import com.obstetrics.domain.service.GestationalAgeValue
import com.obstetrics.domain.service.RiskResult
import java.time.LocalDate

enum class AiProcessingStatus {
    @JsonProperty("CONCLUIDO") COMPLETED,
    @JsonProperty("INDISPONIVEL") UNAVAILABLE,
    @JsonProperty("DISPENSADO_POR_PRIORIDADE") SKIPPED_FOR_PRIORITY
}

data class TriageResponse(
    @get:JsonProperty("idadeGestacional")
    @param:JsonProperty("idadeGestacional")
    val gestationalAge: GestationalAgeValue?,
    @get:JsonProperty("dppIso")
    @param:JsonProperty("dppIso")
    val estimatedDueDate: LocalDate?,
    @get:JsonProperty("datacao")
    @param:JsonProperty("datacao")
    val dating: GestationalDating,
    @get:JsonProperty("classificacaoRisco")
    @param:JsonProperty("classificacaoRisco")
    val riskClassification: RiskResult,
    @get:JsonProperty("sinaisAlerta")
    @param:JsonProperty("sinaisAlerta")
    val warningSigns: List<String>,
    @get:JsonProperty("checklistPreNatal")
    @param:JsonProperty("checklistPreNatal")
    val prenatalChecklist: List<ChecklistItem>,
    @get:JsonProperty("perguntasComplementares")
    @param:JsonProperty("perguntasComplementares")
    val followUpQuestions: List<String>,
    @get:JsonProperty("evolucaoSbar")
    @param:JsonProperty("evolucaoSbar")
    val sbar: SbarResponse,
    @get:JsonProperty("statusProcessamentoIa")
    @param:JsonProperty("statusProcessamentoIa")
    val aiProcessingStatus: AiProcessingStatus,
    @get:JsonProperty("avisoProcessamentoIa")
    @param:JsonProperty("avisoProcessamentoIa")
    val aiProcessingNotice: String?,
    @get:JsonProperty("avisoClinico")
    @param:JsonProperty("avisoClinico")
    val clinicalNotice: String
)
