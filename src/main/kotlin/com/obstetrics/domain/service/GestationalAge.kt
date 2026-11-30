package com.obstetrics.domain.service

import com.fasterxml.jackson.annotation.JsonProperty
import java.time.Clock
import java.time.LocalDate
import java.time.temporal.ChronoUnit.DAYS

enum class DatingMethod(val wireName: String) {
    @JsonProperty("DUM") LMP("DUM"),
    @JsonProperty("ULTRASSOM") ULTRASOUND("ULTRASSOM")
}

data class GestationalAgeValue(
    @get:JsonProperty("semanas")
    @param:JsonProperty("semanas")
    val weeks: Long,
    @get:JsonProperty("dias")
    @param:JsonProperty("dias")
    val days: Long,
    @get:JsonProperty("metodo")
    @param:JsonProperty("metodo")
    val method: DatingMethod
)
data class DatingEstimate(
    @get:JsonProperty("idadeGestacional")
    @param:JsonProperty("idadeGestacional")
    val gestationalAge: GestationalAgeValue,
    @get:JsonProperty("dppIso")
    @param:JsonProperty("dppIso")
    val estimatedDueDate: LocalDate
)
data class GestationalDating(
    @get:JsonProperty("dum")
    @param:JsonProperty("dum")
    val lastMenstrualPeriod: DatingEstimate?,
    @get:JsonProperty("ultrassom")
    @param:JsonProperty("ultrassom")
    val ultrasound: DatingEstimate?,
    @get:JsonProperty("diferencaDias")
    @param:JsonProperty("diferencaDias")
    val differenceDays: Long?,
    @get:JsonProperty("requerRevisao")
    @param:JsonProperty("requerRevisao")
    val requiresReview: Boolean
) {
    // Preserve both estimates for review under the institutional dating protocol.
    @get:JsonProperty(value = "estimativa", access = JsonProperty.Access.READ_ONLY)
    val estimate: DatingEstimate? get() = if (requiresReview) null else lastMenstrualPeriod ?: ultrasound
}

class GestationalAge(private val clock: Clock) {
    fun calculate(lastMenstrualPeriod: LocalDate?, examDate: LocalDate?, weeks: Int?, days: Int?): GestationalDating {
        val reference = LocalDate.now(clock)
        val menstrualEstimate = lastMenstrualPeriod?.let {
            val total = daysSince(it, reference)
            estimate(total, it.plusDays(280), DatingMethod.LMP)
        }

        val ultrasoundComponents = listOf(examDate, weeks, days)
        require(ultrasoundComponents.all { it == null } || ultrasoundComponents.none { it == null }) {
            "Informe data, semanas e dias do ultrassom em conjunto."
        }
        val ultrasoundEstimate = if (examDate != null && weeks != null && days != null) {
            require(weeks in 0..45 && days in 0..6) { "Idade no ultrassom fora do intervalo aceito." }
            val daysAtExam = weeks * 7L + days
            val currentDays = daysAtExam + daysSince(examDate, reference)
            estimate(currentDays, examDate.plusDays(280 - daysAtExam), DatingMethod.ULTRASOUND)
        } else null

        val difference = if (menstrualEstimate != null && ultrasoundEstimate != null) {
            kotlin.math.abs(DAYS.between(menstrualEstimate.estimatedDueDate, ultrasoundEstimate.estimatedDueDate))
        } else null
        return GestationalDating(menstrualEstimate, ultrasoundEstimate, difference, difference != null && difference > 0)
    }

    private fun daysSince(date: LocalDate, reference: LocalDate): Long =
        DAYS.between(date, reference).also {
            require(it >= 0) { "DUM e data do ultrassom devem ser anteriores ou iguais à referência." }
        }

    private fun estimate(total: Long, dueDate: LocalDate, method: DatingMethod): DatingEstimate {
        require(total in 0..321) { "Idade gestacional fora do intervalo aceito pelo protótipo." }
        return DatingEstimate(GestationalAgeValue(total / 7, total % 7, method), dueDate)
    }
}
