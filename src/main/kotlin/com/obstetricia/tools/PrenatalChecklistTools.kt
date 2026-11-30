package com.obstetricia.tools

import ai.koog.agents.core.tools.annotations.LLMDescription
import ai.koog.agents.core.tools.annotations.Tool
import ai.koog.agents.core.tools.reflect.ToolSet
import com.fasterxml.jackson.databind.ObjectMapper
import com.obstetricia.domain.protocol.ItemChecklist

class PrenatalChecklistTools(private val checklist: List<ItemChecklist>, private val mapper: ObjectMapper) : ToolSet {
    @Tool
    @LLMDescription("Sem parâmetros. Consulta o checklist calculado para este atendimento. Retorna array JSON com períodos em semanas, condições, referência, versão e situação dos itens.")
    fun consultarChecklist(): String = mapper.writeValueAsString(checklist)
}
