package com.obstetricia.api.dto

import com.obstetricia.domain.protocol.ItemChecklist
import com.obstetricia.domain.service.Datacao
import com.obstetricia.domain.service.IdadeGestacional
import com.obstetricia.domain.service.ResultadoRisco
import java.time.LocalDate

enum class StatusProcessamentoIa { CONCLUIDO, INDISPONIVEL, DISPENSADO_POR_PRIORIDADE }

data class TriagemResponse(
    val idadeGestacional: IdadeGestacional?,
    val dppIso: LocalDate?,
    val datacao: Datacao,
    val classificacaoRisco: ResultadoRisco,
    val sinaisAlerta: List<String>,
    val checklistPreNatal: List<ItemChecklist>,
    val perguntasComplementares: List<String>,
    val evolucaoSbar: SbarResponse,
    val statusProcessamentoIa: StatusProcessamentoIa,
    val avisoProcessamentoIa: String?,
    val avisoClinico: String
)
