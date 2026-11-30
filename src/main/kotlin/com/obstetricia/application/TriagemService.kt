package com.obstetricia.application

import com.obstetricia.agent.AgentContext
import com.obstetricia.agent.ObstetricAgentService
import com.obstetricia.api.dto.SbarResponse
import com.obstetricia.api.dto.StatusProcessamentoIa
import com.obstetricia.api.dto.TriagemRequest
import com.obstetricia.api.dto.TriagemResponse
import com.obstetricia.domain.enums.ClassificacaoRisco
import com.obstetricia.domain.enums.EstadoClinico
import com.obstetricia.domain.model.DadosClinicos
import com.obstetricia.domain.model.Sinal
import com.obstetricia.domain.protocol.PrenatalChecklist
import com.obstetricia.domain.service.GestationalAge
import com.obstetricia.domain.service.ObstetricRisk
import org.springframework.stereotype.Service

@Service
class TriagemService(
    private val calculadora: GestationalAge,
    private val classificador: ObstetricRisk,
    private val checklist: PrenatalChecklist,
    private val agente: ObstetricAgentService
) {
    suspend fun triar(request: TriagemRequest): TriagemResponse {
        val sistolica = request.paSistolica
        val diastolica = request.paDiastolica
        require(sistolica == null || diastolica == null || sistolica > diastolica) {
            "Pressão sistólica deve ser maior que a diastólica."
        }
        require(request.sintomasRelatados.all { it.isNotBlank() && it.length <= 200 }) {
            "Cada sintoma relatado deve conter entre 1 e 200 caracteres."
        }
        val datacao = calculadora.calcular(
            request.dumIso, request.dataUltrassomIso, request.igUltrassomSemanas, request.igUltrassomDias
        )
        val dados = DadosClinicos(
            sistolica, diastolica, request.frequenciaCardiaca, request.temperatura,
            Sinal.entries.associateWith { request.sinaisClinicos[it] ?: EstadoClinico.DESCONHECIDO },
            request.tipoDemanda
        )
        val risco = classificador.classificar(dados)
        val semanas = listOfNotNull(datacao.dum, datacao.ultrassom).map { it.idadeGestacional.semanas }.toSet()
        val itens = checklist.gerar(semanas, request.primeiraConsultaPreNatal, request.historicoPreNatal)
        val ig = datacao.estimativa?.idadeGestacional
        val altaPrioridade = risco.cor == ClassificacaoRisco.VERMELHO || risco.cor == ClassificacaoRisco.LARANJA
        val pa = if (sistolica == null && diastolica == null) null else
            "${sistolica ?: "?"}/${diastolica ?: "?"} mmHg"
        val respostaIa = if (altaPrioridade) null else agente.gerar(
            AgentContext(
                request.queixaPrincipal.trim(), request.sintomasRelatados.map(String::trim), pa,
                dados.frequenciaCardiaca, dados.temperatura, datacao, risco, itens
            )
        )
        val status = when {
            altaPrioridade -> StatusProcessamentoIa.DISPENSADO_POR_PRIORIDADE
            respostaIa != null -> StatusProcessamentoIa.CONCLUIDO
            else -> StatusProcessamentoIa.INDISPONIVEL
        }
        val avaliacao = buildList {
            add("Classificação candidata: ${risco.cor?.name ?: risco.status}.")
            if (pa != null) add("PA $pa.")
            dados.frequenciaCardiaca?.let { add("FC $it bpm.") }
            dados.temperatura?.let { add("Temperatura $it °C.") }
            ig?.let { add("IG ${it.semanas} semanas e ${it.dias} dias por ${it.metodo}.") }
            if (datacao.requerRevisao) add("Datação divergente. Revisar ambas as estimativas.")
            if (risco.sinaisAlerta.isNotEmpty()) add("Alertas: ${risco.sinaisAlerta.joinToString()}.")
            if (risco.dadosClinicosAusentes.isNotEmpty()) add("Há dados clínicos a confirmar.")
        }.joinToString(" ")
        val recomendacao = when (risco.cor) {
            ClassificacaoRisco.VERMELHO -> "Sinalizar imediatamente à equipe presencial e seguir o fluxo institucional."
            ClassificacaoRisco.LARANJA -> "Priorizar avaliação presencial e sinalizar os alertas à equipe."
            null -> "Completar avaliação presencial e esclarecer dados clínicos pendentes."
            else -> "Revisar a prioridade sugerida com a equipe conforme o protocolo institucional."
        }
        return TriagemResponse(
            ig, datacao.estimativa?.dppIso, datacao, risco, risco.sinaisAlerta, itens,
            respostaIa?.perguntasComplementares.orEmpty(),
            SbarResponse(
                respostaIa?.situacao ?: "Motivo relatado: ${request.queixaPrincipal.trim()}",
                respostaIa?.breveHistorico ?: when {
                    datacao.requerRevisao -> "Há duas estimativas gestacionais divergentes."
                    ig != null -> "Datação disponível pelo método ${ig.metodo}."
                    else -> "Datação gestacional não informada."
                },
                avaliacao, recomendacao
            ),
            status,
            when (status) {
                StatusProcessamentoIa.INDISPONIVEL -> "Geração por IA indisponível."
                StatusProcessamentoIa.DISPENSADO_POR_PRIORIDADE -> "Resultados imediatos por prioridade clínica."
                else -> null
            },
            "Protótipo de apoio à decisão. Não substitui avaliação presencial, protocolos institucionais ou julgamento profissional."
        )
    }
}
