package com.obstetrics.agent

import com.obstetrics.domain.protocol.ChecklistItem
import com.obstetrics.domain.service.GestationalDating
import com.obstetrics.domain.service.RiskResult

data class AgentResponse(
    val situation: String,
    val background: String,
    val followUpQuestions: List<String>
) {
    init {
        require(situation.isNotBlank() && situation.length <= 600)
        require(background.isNotBlank() && background.length <= 600)
        require(followUpQuestions.size <= 5)
    }
}

data class AgentContext(
    val complaint: String,
    val symptoms: List<String>,
    val bloodPressureMmHg: String?,
    val heartRateBpm: Int?,
    val temperatureCelsius: Double?,
    val dating: GestationalDating,
    val risk: RiskResult,
    val checklist: List<ChecklistItem>,
    val forClinicalReport: Boolean = false
)
