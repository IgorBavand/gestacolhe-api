package com.obstetrics.agent.tools

import ai.koog.agents.core.tools.annotations.LLMDescription
import ai.koog.agents.core.tools.annotations.Tool
import ai.koog.agents.core.tools.reflect.ToolSet
import com.fasterxml.jackson.databind.ObjectMapper
import com.obstetrics.domain.service.RiskResult

class ObstetricRiskTools(private val risk: RiskResult, private val mapper: ObjectMapper) : ToolSet {
    @Tool
    @LLMDescription("Sem parâmetros. Consulta a classificação candidata deste atendimento. Retorna JSON com cor, prioridade, tempo em minutos, alertas, regras, lacunas e versão.")
    fun getObstetricRisk(): String = mapper.writeValueAsString(risk)
}
