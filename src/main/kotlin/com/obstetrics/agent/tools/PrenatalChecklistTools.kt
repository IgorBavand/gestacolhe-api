package com.obstetrics.agent.tools

import ai.koog.agents.core.tools.annotations.LLMDescription
import ai.koog.agents.core.tools.annotations.Tool
import ai.koog.agents.core.tools.reflect.ToolSet
import com.fasterxml.jackson.databind.ObjectMapper
import com.obstetrics.domain.protocol.ChecklistItem

class PrenatalChecklistTools(private val checklist: List<ChecklistItem>, private val mapper: ObjectMapper) : ToolSet {
    @Tool
    @LLMDescription("Sem parâmetros. Consulta o checklist calculado para este atendimento. Retorna array JSON com períodos em semanas, condições, referência, versão e situação dos itens.")
    fun getPrenatalChecklist(): String = mapper.writeValueAsString(checklist)
}
