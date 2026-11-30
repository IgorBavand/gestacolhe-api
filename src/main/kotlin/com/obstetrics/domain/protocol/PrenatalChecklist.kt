package com.obstetrics.domain.protocol

import com.fasterxml.jackson.annotation.JsonProperty

enum class ChecklistCategory {
    @JsonProperty("EXAME") TEST,
    @JsonProperty("IMUNIZACAO") IMMUNIZATION
}

enum class ItemHistory {
    @JsonProperty("REALIZADO") COMPLETED,
    @JsonProperty("NAO_REALIZADO") NOT_COMPLETED,
    @JsonProperty("DESCONHECIDO") UNKNOWN
}

enum class ChecklistStatus {
    @JsonProperty("REALIZADO_INFORMADO") REPORTED_COMPLETED,
    @JsonProperty("PENDENTE_CONFIRMADO") CONFIRMED_PENDING,
    @JsonProperty("HISTORICO_DESCONHECIDO") UNKNOWN_HISTORY,
    @JsonProperty("AVALIAR_INDICACAO") REVIEW_INDICATION
}

data class ProtocolItem(
    val id: String,
    @get:JsonProperty("nome")
    @param:JsonProperty("nome")
    val name: String,
    @get:JsonProperty("categoria")
    @param:JsonProperty("categoria")
    val category: ChecklistCategory,
    @get:JsonProperty("periodoGestacional")
    @param:JsonProperty("periodoGestacional")
    val gestationalPeriod: String,
    @get:JsonProperty("descricao")
    @param:JsonProperty("descricao")
    val description: String,
    @get:JsonProperty("condicoesIndicacao")
    @param:JsonProperty("condicoesIndicacao")
    val indicationConditions: String,
    @get:JsonProperty("referencia")
    @param:JsonProperty("referencia")
    val reference: String,
    @get:JsonProperty("semanaInicial")
    @param:JsonProperty("semanaInicial")
    val startWeek: Long? = null,
    @get:JsonProperty("semanaFinal")
    @param:JsonProperty("semanaFinal")
    val endWeek: Long? = null,
    @get:JsonProperty("primeiraConsulta")
    @param:JsonProperty("primeiraConsulta")
    val firstVisit: Boolean = false,
    @get:JsonProperty("requerConfirmacaoIndicacao")
    @param:JsonProperty("requerConfirmacaoIndicacao")
    val requiresIndicationConfirmation: Boolean = false
)

data class PrenatalProtocol(
    @get:JsonProperty("versao")
    @param:JsonProperty("versao")
    val version: String,
    @get:JsonProperty("itens")
    @param:JsonProperty("itens")
    val items: List<ProtocolItem>
) {
    init {
        require(version.isNotBlank() && items.isNotEmpty())
        require(items.map { it.id }.distinct().size == items.size)
        require(items.all {
            (it.startWeek ?: 0) in 0..45 &&
                (it.endWeek ?: 45) in (it.startWeek ?: 0)..45
        })
    }
}

data class ChecklistItem(
    val item: ProtocolItem,
    @get:JsonProperty("situacao")
    @param:JsonProperty("situacao")
    val situation: ChecklistStatus,
    @get:JsonProperty("versaoProtocolo")
    @param:JsonProperty("versaoProtocolo")
    val protocolVersion: String
)

class PrenatalChecklist(private val protocol: PrenatalProtocol) {
    fun generate(weeks: Set<Long>, firstVisit: Boolean?, history: Map<String, ItemHistory>): List<ChecklistItem> =
        protocol.items.filter { item ->
            val hasWeekRange = item.startWeek != null || item.endWeek != null
            (item.firstVisit && firstVisit == true) ||
                (!hasWeekRange && !item.firstVisit) ||
                (hasWeekRange && weeks.isNotEmpty() && weeks.all {
                    it in (item.startWeek ?: 0)..(item.endWeek ?: 45)
                })
        }.map { item ->
            val situation = when {
                history[item.id] == ItemHistory.COMPLETED -> ChecklistStatus.REPORTED_COMPLETED
                item.requiresIndicationConfirmation -> ChecklistStatus.REVIEW_INDICATION
                history[item.id] == ItemHistory.NOT_COMPLETED -> ChecklistStatus.CONFIRMED_PENDING
                else -> ChecklistStatus.UNKNOWN_HISTORY
            }
            ChecklistItem(item, situation, protocol.version)
        }
}
