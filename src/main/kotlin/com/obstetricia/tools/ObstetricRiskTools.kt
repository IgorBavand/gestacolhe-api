package com.obstetricia.tools

import ai.koog.agents.core.tools.annotations.LLMDescription
import ai.koog.agents.core.tools.annotations.Tool
import ai.koog.agents.core.tools.reflect.ToolSet
import com.fasterxml.jackson.databind.ObjectMapper
import com.obstetricia.domain.service.ResultadoRisco

class ObstetricRiskTools(private val risco: ResultadoRisco, private val mapper: ObjectMapper) : ToolSet {
    @Tool
    @LLMDescription("Sem parâmetros. Consulta a classificação candidata deste atendimento. Retorna JSON com cor, prioridade, tempo em minutos, alertas, regras, lacunas e versão.")
    fun consultarRisco(): String = mapper.writeValueAsString(risco)
}
