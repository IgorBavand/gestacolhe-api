package com.obstetricia.domain.service

import java.time.Clock
import java.time.LocalDate
import java.time.temporal.ChronoUnit.DAYS

enum class MetodoDatacao { DUM, ULTRASSOM }

data class IdadeGestacional(val semanas: Long, val dias: Long, val metodo: MetodoDatacao)
data class Estimativa(val idadeGestacional: IdadeGestacional, val dppIso: LocalDate)
data class Datacao(
    val dum: Estimativa?,
    val ultrassom: Estimativa?,
    val diferencaDias: Long?,
    val requerRevisao: Boolean
) {
    // Preserva ambas as estimativas e deixa a seleção clínica para o protocolo institucional.
    val estimativa: Estimativa? get() = if (requerRevisao) null else dum ?: ultrassom
}

class GestationalAge(private val clock: Clock) {
    fun calcular(dum: LocalDate?, exame: LocalDate?, semanas: Int?, dias: Int?): Datacao {
        val referencia = LocalDate.now(clock)
        val pelaDum = dum?.let {
            val total = diasDesde(it, referencia)
            estimativa(total, it.plusDays(280), MetodoDatacao.DUM)
        }

        val componentes = listOf(exame, semanas, dias)
        require(componentes.all { it == null } || componentes.none { it == null }) {
            "Informe data, semanas e dias do ultrassom em conjunto."
        }
        val peloExame = if (exame != null && semanas != null && dias != null) {
            require(semanas in 0..45 && dias in 0..6) { "Idade no ultrassom fora do intervalo aceito." }
            val totalNoExame = semanas * 7L + dias
            val totalAtual = totalNoExame + diasDesde(exame, referencia)
            estimativa(totalAtual, exame.plusDays(280 - totalNoExame), MetodoDatacao.ULTRASSOM)
        } else null

        val diferenca = if (pelaDum != null && peloExame != null) {
            kotlin.math.abs(DAYS.between(pelaDum.dppIso, peloExame.dppIso))
        } else null
        return Datacao(pelaDum, peloExame, diferenca, diferenca != null && diferenca > 0)
    }

    private fun diasDesde(data: LocalDate, referencia: LocalDate): Long =
        DAYS.between(data, referencia).also {
            require(it >= 0) { "DUM e data do ultrassom devem ser anteriores ou iguais à referência." }
        }

    private fun estimativa(total: Long, dpp: LocalDate, metodo: MetodoDatacao): Estimativa {
        require(total in 0..321) { "Idade gestacional fora do intervalo aceito pelo protótipo." }
        return Estimativa(IdadeGestacional(total / 7, total % 7, metodo), dpp)
    }
}
