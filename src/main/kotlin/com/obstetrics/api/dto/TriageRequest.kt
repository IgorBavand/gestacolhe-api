package com.obstetrics.api.dto

import com.fasterxml.jackson.annotation.JsonProperty
import com.obstetrics.domain.enums.ClinicalState
import com.obstetrics.domain.enums.EncounterType
import com.obstetrics.domain.model.ClinicalSign
import com.obstetrics.domain.protocol.ItemHistory
import io.swagger.v3.oas.annotations.media.Schema
import jakarta.validation.constraints.DecimalMax
import jakarta.validation.constraints.DecimalMin
import jakarta.validation.constraints.Max
import jakarta.validation.constraints.Min
import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.Size
import java.time.LocalDate

data class TriageRequest(
    @field:NotBlank @field:Size(max = 500)
    @field:Schema(description = "Queixa clínica sem dados pessoais identificáveis.")
    @get:JsonProperty("queixaPrincipal")
    @param:JsonProperty("queixaPrincipal")
    val chiefComplaint: String,
    @get:JsonProperty("dumIso")
    @param:JsonProperty("dumIso")
    val lastMenstrualPeriod: LocalDate? = null,
    @field:Min(0) @field:Max(45)
    @get:JsonProperty("igUltrassomSemanas")
    @param:JsonProperty("igUltrassomSemanas")
    val ultrasoundAgeWeeks: Int? = null,
    @field:Min(0) @field:Max(6)
    @get:JsonProperty("igUltrassomDias")
    @param:JsonProperty("igUltrassomDias")
    val ultrasoundAgeDays: Int? = null,
    @get:JsonProperty("dataUltrassomIso")
    @param:JsonProperty("dataUltrassomIso")
    val ultrasoundDate: LocalDate? = null,
    @field:Min(20) @field:Max(300)
    @get:JsonProperty("paSistolica")
    @param:JsonProperty("paSistolica")
    val systolicBloodPressure: Int? = null,
    @field:Min(10) @field:Max(250)
    @get:JsonProperty("paDiastolica")
    @param:JsonProperty("paDiastolica")
    val diastolicBloodPressure: Int? = null,
    @field:Min(0) @field:Max(300)
    @get:JsonProperty("frequenciaCardiaca")
    @param:JsonProperty("frequenciaCardiaca")
    val heartRate: Int? = null,
    @field:DecimalMin("20.0") @field:DecimalMax("46.0")
    @get:JsonProperty("temperatura")
    @param:JsonProperty("temperatura")
    val temperature: Double? = null,
    @field:Size(max = 12)
    @get:JsonProperty("sintomasRelatados")
    @param:JsonProperty("sintomasRelatados")
    val reportedSymptoms: List<String> = emptyList(),
    @field:Size(max = 1000)
    @get:JsonProperty("observacoes")
    @param:JsonProperty("observacoes")
    val notes: String? = null,
    @get:JsonProperty("sinaisClinicos")
    @param:JsonProperty("sinaisClinicos")
    val clinicalSigns: Map<ClinicalSign, ClinicalState> = emptyMap(),
    @get:JsonProperty("tipoDemanda")
    @param:JsonProperty("tipoDemanda")
    val encounterType: EncounterType? = null,
    @get:JsonProperty("primeiraConsultaPreNatal")
    @param:JsonProperty("primeiraConsultaPreNatal")
    val firstPrenatalVisit: Boolean? = null,
    @field:Size(max = 40)
    @get:JsonProperty("historicoPreNatal")
    @param:JsonProperty("historicoPreNatal")
    val prenatalHistory: Map<String, ItemHistory> = emptyMap()
)
