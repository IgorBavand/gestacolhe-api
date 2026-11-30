package com.obstetrics.agent.tools

import ai.koog.agents.core.tools.annotations.LLMDescription
import ai.koog.agents.core.tools.annotations.Tool
import ai.koog.agents.core.tools.reflect.ToolSet
import com.fasterxml.jackson.databind.ObjectMapper
import com.obstetrics.domain.service.GestationalDating

class GestationalAgeTools(private val dating: GestationalDating, private val mapper: ObjectMapper) : ToolSet {
    @Tool
    @LLMDescription("Sem parâmetros. Consulta a datação calculada para este atendimento. Retorna JSON com IG em semanas e dias, DPP ISO e divergência em dias.")
    fun getGestationalDating(): String = mapper.writeValueAsString(dating)
}
