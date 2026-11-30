package com.obstetricia.agent

import com.obstetricia.domain.protocol.ItemChecklist
import com.obstetricia.domain.service.Datacao
import com.obstetricia.domain.service.ResultadoRisco

data class AgentResponse(
    val situacao: String,
    val breveHistorico: String,
    val perguntasComplementares: List<String>
) {
    init {
        require(situacao.isNotBlank() && situacao.length <= 600)
        require(breveHistorico.isNotBlank() && breveHistorico.length <= 600)
        require(perguntasComplementares.size <= 5)
    }
}

data class AgentContext(
    val queixa: String,
    val sintomas: List<String>,
    val pressaoMmHg: String?,
    val frequenciaCardiacaBpm: Int?,
    val temperaturaCelsius: Double?,
    val datacao: Datacao,
    val risco: ResultadoRisco,
    val checklist: List<ItemChecklist>
)
