package com.obstetricia.domain

import com.obstetricia.domain.enums.ClassificacaoRisco
import com.obstetricia.domain.enums.ClassificacaoRisco.*
import com.obstetricia.domain.enums.EstadoClinico.*
import com.obstetricia.domain.enums.TipoDemanda
import com.obstetricia.domain.model.DadosClinicos
import com.obstetricia.domain.model.Sinal
import com.obstetricia.domain.model.Sinal.*
import com.obstetricia.domain.service.ObstetricRisk
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource

class ObstetricRiskTest {
    private val classificador = ObstetricRisk("candidato-teste", 38.0)
    private val dados = DadosClinicos(
        120, 80, 90, 36.7, Sinal.entries.associateWith { AUSENTE }, TipoDemanda.QUEIXA_LEVE_ESTAVEL
    )

    @ParameterizedTest
    @CsvSource("139,89,VERDE", "140,89,AMARELO", "159,89,AMARELO", "160,89,LARANJA",
        "139,90,AMARELO", "139,109,AMARELO", "139,110,LARANJA")
    fun limiares(sistolica: Int, diastolica: Int, cor: ClassificacaoRisco) {
        assertEquals(cor, classificador.classificar(dados.copy(paSistolica = sistolica, paDiastolica = diastolica)).cor)
    }

    @Test
    fun `rotina com sinais explicitamente ausentes pode ser azul`() {
        assertEquals(AZUL, classificador.classificar(dados.copy(tipoDemanda = TipoDemanda.ADMINISTRATIVA)).cor)
    }

    @Test
    fun `alteracao visual com hipertensao eleva prioridade`() {
        val risco = classificador.classificar(
            dados.copy(paSistolica = 150, sinais = dados.sinais + (ALTERACOES_VISUAIS to PRESENTE))
        )
        assertEquals(LARANJA, risco.cor)
        assertEquals(listOf("PA_COM_SINTOMAS", "PA_ELEVADA"), risco.regrasAcionadas.map { it.id })
    }

    @Test
    fun `prevalece a regra mais grave e os alertas sao preservados`() {
        val risco = classificador.classificar(dados.copy(paSistolica = 160, sinais = mapOf(
            CONVULSAO_OU_ECLAMPSIA to PRESENTE, SUSPEITA_PERDA_LIQUIDO to PRESENTE
        )))
        assertEquals(VERMELHO, risco.cor)
        assertEquals(0, risco.tempoAlvoMinutos)
        assertEquals(listOf(VERMELHO, LARANJA, AMARELO), risco.regrasAcionadas.map { it.cor })
        assertTrue(risco.sinaisAlerta.contains(SUSPEITA_PERDA_LIQUIDO.descricao))
    }

    @Test
    fun `ausencia de dados e desconhecimento impedem baixa prioridade`() {
        for (demanda in listOf(TipoDemanda.ADMINISTRATIVA, TipoDemanda.QUEIXA_LEVE_ESTAVEL)) {
            val risco = classificador.classificar(dados.copy(
                tipoDemanda = demanda, frequenciaCardiaca = null, sinais = mapOf(PROLAPSO_CORDAO to DESCONHECIDO)
            ))
            assertNull(risco.cor)
            assertEquals("INCONCLUSIVA", risco.status)
            assertTrue("frequenciaCardiaca" in risco.dadosClinicosAusentes)
            assertTrue("sinaisClinicos.PROLAPSO_CORDAO" in risco.dadosClinicosAusentes)
        }
    }

    @Test
    fun `febre medida ou contextualizada e perda de liquido sao criterios candidatos`() {
        assertEquals(AMARELO, classificador.classificar(dados.copy(temperatura = 38.0)).cor)
        assertEquals(AMARELO, classificador.classificar(dados.copy(
            temperatura = null, sinais = mapOf(FEBRE_RELEVANTE to PRESENTE, SUSPEITA_PERDA_LIQUIDO to PRESENTE)
        )).cor)
    }
}
