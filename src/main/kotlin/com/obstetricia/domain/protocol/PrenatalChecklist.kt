package com.obstetricia.domain.protocol

enum class CategoriaChecklist { EXAME, IMUNIZACAO }
enum class HistoricoItem { REALIZADO, NAO_REALIZADO, DESCONHECIDO }
enum class SituacaoItem { REALIZADO_INFORMADO, PENDENTE_CONFIRMADO, HISTORICO_DESCONHECIDO, AVALIAR_INDICACAO }

data class ItemProtocolo(
    val id: String,
    val nome: String,
    val categoria: CategoriaChecklist,
    val periodoGestacional: String,
    val descricao: String,
    val condicoesIndicacao: String,
    val referencia: String,
    val semanaInicial: Long? = null,
    val semanaFinal: Long? = null,
    val primeiraConsulta: Boolean = false,
    val requerConfirmacaoIndicacao: Boolean = false
)

data class ProtocoloPreNatal(val versao: String, val itens: List<ItemProtocolo>) {
    init {
        require(versao.isNotBlank() && itens.isNotEmpty())
        require(itens.map { it.id }.distinct().size == itens.size)
        require(itens.all {
            (it.semanaInicial ?: 0) in 0..45 &&
                (it.semanaFinal ?: 45) in (it.semanaInicial ?: 0)..45
        })
    }
}

data class ItemChecklist(val item: ItemProtocolo, val situacao: SituacaoItem, val versaoProtocolo: String)

class PrenatalChecklist(private val protocolo: ProtocoloPreNatal) {
    fun gerar(semanas: Set<Long>, primeiraConsulta: Boolean?, historico: Map<String, HistoricoItem>): List<ItemChecklist> =
        protocolo.itens.filter { item ->
            val temJanela = item.semanaInicial != null || item.semanaFinal != null
            (item.primeiraConsulta && primeiraConsulta == true) ||
                (!temJanela && !item.primeiraConsulta) ||
                (temJanela && semanas.isNotEmpty() && semanas.all {
                    it in (item.semanaInicial ?: 0)..(item.semanaFinal ?: 45)
                })
        }.map { item ->
            val situacao = when {
                historico[item.id] == HistoricoItem.REALIZADO -> SituacaoItem.REALIZADO_INFORMADO
                item.requerConfirmacaoIndicacao -> SituacaoItem.AVALIAR_INDICACAO
                historico[item.id] == HistoricoItem.NAO_REALIZADO -> SituacaoItem.PENDENTE_CONFIRMADO
                else -> SituacaoItem.HISTORICO_DESCONHECIDO
            }
            ItemChecklist(item, situacao, protocolo.versao)
        }
}
