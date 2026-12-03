package com.obstetrics.agent.tools

import ai.koog.agents.core.tools.annotations.LLMDescription
import ai.koog.agents.core.tools.annotations.Tool
import ai.koog.agents.core.tools.reflect.ToolSet
import com.fasterxml.jackson.databind.ObjectMapper
import com.obstetrics.agent.AgentContext

class ClinicalReportTools(private val context: AgentContext, private val mapper: ObjectMapper) : ToolSet {
    @Tool
    @LLMDescription("Retorna a queixa, os sintomas relatados e os sinais vitais registrados para redigir o laudo. Valores nulos indicam dados não informados.")
    fun getClinicalReportFacts(): String = mapper.writeValueAsString(mapOf(
        "queixa" to context.complaint,
        "sintomasRelatados" to context.symptoms,
        "pressaoMmHg" to context.bloodPressureMmHg,
        "frequenciaCardiacaBpm" to context.heartRateBpm,
        "temperaturaCelsius" to context.temperatureCelsius
    ))
}
