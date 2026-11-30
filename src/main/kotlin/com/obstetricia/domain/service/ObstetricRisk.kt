package com.obstetricia.domain.service

import com.obstetricia.domain.enums.ClassificacaoRisco
import com.obstetricia.domain.enums.ClassificacaoRisco.*
import com.obstetricia.domain.enums.EstadoClinico
import com.obstetricia.domain.enums.TipoDemanda
import com.obstetricia.domain.model.DadosClinicos
import com.obstetricia.domain.model.Sinal
import com.obstetricia.domain.model.Sinal.*

data class RegraAcionada(val id: String, val cor: ClassificacaoRisco, val descricao: String)
data class ResultadoRisco(
    val cor: ClassificacaoRisco?,
    val justificativa: String,
    val sinaisAlerta: List<String>,
    val regrasAcionadas: List<RegraAcionada>,
    val dadosClinicosAusentes: List<String>,
    val versaoProtocolo: String
) {
    val status: String get() = if (cor == null) "INCONCLUSIVA" else "SUGERIDA"
    val prioridade: Int? get() = cor?.prioridade
    val descricao: String? get() = cor?.descricao
    val tempoAlvoMinutos: Int? get() = cor?.tempoAlvoMinutos
}

class ObstetricRisk(
    private val versao: String,
    private val febreCelsius: Double
) {
    fun classificar(dados: DadosClinicos): ResultadoRisco {
        val presentes = Sinal.entries.filter { dados.sinais[it] == EstadoClinico.PRESENTE }
        val ausentes = buildList {
            if (dados.paSistolica == null) add("paSistolica")
            if (dados.paDiastolica == null) add("paDiastolica")
            if (dados.frequenciaCardiaca == null) add("frequenciaCardiaca")
            if (dados.temperatura == null) add("temperatura")
            Sinal.entries.filter { dados.sinais[it] == null || dados.sinais[it] == EstadoClinico.DESCONHECIDO }
                .forEach { add("sinaisClinicos.${it.name}") }
        }
        val sistolica = dados.paSistolica ?: 0
        val diastolica = dados.paDiastolica ?: 0
        val hipertensao = sistolica >= 140 || diastolica >= 90
        val grave = sistolica >= 160 || diastolica >= 110
        val sintomasHipertensivos = listOf(CEFALEIA_INTENSA, ALTERACOES_VISUAIS, DOR_EPIGASTRICA)
            .filter { it in presentes }
        val febreMedida = dados.temperatura?.let { it >= febreCelsius } == true
        val regras = buildList {
            presentes.forEach { sinal ->
                val cor = when (sinal) {
                    CONVULSAO_OU_ECLAMPSIA, INSTABILIDADE_HEMODINAMICA, HEMORRAGIA_GRAVE,
                    PROLAPSO_CORDAO, BRADICARDIA_FETAL_GRAVE -> VERMELHO
                    IMINENCIA_ECLAMPSIA, SANGRAMENTO_MODERADO_OU_INTENSO, REDUCAO_MOVIMENTOS_FETAIS_RELEVANTE -> LARANJA
                    SUSPEITA_PERDA_LIQUIDO, TRABALHO_PARTO_ATIVO, FEBRE_RELEVANTE -> AMARELO
                    CEFALEIA_INTENSA, ALTERACOES_VISUAIS, DOR_EPIGASTRICA -> null
                }
                if (cor != null) add(RegraAcionada(sinal.name, cor, sinal.descricao))
            }
            if (grave) add(RegraAcionada("PA_GRAVE", LARANJA, "Pressão arterial em faixa grave"))
            if (hipertensao && sintomasHipertensivos.isNotEmpty()) {
                add(RegraAcionada("PA_COM_SINTOMAS", LARANJA, "Hipertensão associada a sintomas de alerta"))
            }
            if (hipertensao && !grave) add(RegraAcionada("PA_ELEVADA", AMARELO, "Pressão arterial elevada"))
            if (febreMedida) add(RegraAcionada("FEBRE_MEDIDA", AMARELO, "Temperatura elevada no limiar candidato"))
            if (isEmpty() && ausentes.isEmpty() && presentes.isEmpty()) {
                when (dados.tipoDemanda) {
                    TipoDemanda.QUEIXA_LEVE_ESTAVEL -> add(RegraAcionada("QUEIXA_LEVE", VERDE, "Queixa leve e estável avaliada"))
                    TipoDemanda.ADMINISTRATIVA, TipoDemanda.ROTINA_SEM_QUEIXA_AGUDA ->
                        add(RegraAcionada("ROTINA", AZUL, "Demanda administrativa ou de rotina avaliada"))
                    else -> Unit
                }
            }
        }.sortedBy { it.cor.prioridade }
        val alertas = buildList {
            if (hipertensao) add("Pressão arterial elevada")
            if (febreMedida) add("Temperatura elevada")
            addAll(presentes.map { it.descricao })
        }
        val primeira = regras.firstOrNull()
        return ResultadoRisco(
            primeira?.cor, primeira?.descricao ?: "Dados insuficientes ou contexto requer avaliação presencial.",
            alertas, regras, ausentes + if (dados.tipoDemanda == null) listOf("tipoDemanda") else emptyList(), versao
        )
    }
}
