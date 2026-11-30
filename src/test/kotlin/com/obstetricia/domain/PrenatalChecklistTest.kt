package com.obstetricia.domain

import com.obstetricia.domain.protocol.*
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class PrenatalChecklistTest {
    private val item = ItemProtocolo("vsr", "VSR", CategoriaChecklist.IMUNIZACAO,
        "A partir de 28 semanas", "Dose por gestação", "Revisar histórico", "referência de teste", 28)
    private val checklist = PrenatalChecklist(ProtocoloPreNatal("teste", listOf(item)))

    @Test
    fun `historico ausente nunca cria pendencia`() {
        assertEquals(SituacaoItem.HISTORICO_DESCONHECIDO, checklist.gerar(setOf(28), null, emptyMap()).single().situacao)
        assertEquals(SituacaoItem.PENDENTE_CONFIRMADO,
            checklist.gerar(setOf(28), null, mapOf("vsr" to HistoricoItem.NAO_REALIZADO)).single().situacao)
    }

    @Test
    fun `divergencia que cruza janela evita sugestao prematura`() {
        assertEquals(emptyList<ItemChecklist>(), checklist.gerar(setOf(27, 28), null, emptyMap()))
        assertEquals(1, checklist.gerar(setOf(28, 29), null, emptyMap()).size)
    }
}
