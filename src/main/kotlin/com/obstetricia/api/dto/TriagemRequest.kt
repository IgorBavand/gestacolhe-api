package com.obstetricia.api.dto

import com.obstetricia.domain.enums.EstadoClinico
import com.obstetricia.domain.enums.TipoDemanda
import com.obstetricia.domain.model.Sinal
import com.obstetricia.domain.protocol.HistoricoItem
import io.swagger.v3.oas.annotations.media.Schema
import jakarta.validation.constraints.DecimalMax
import jakarta.validation.constraints.DecimalMin
import jakarta.validation.constraints.Max
import jakarta.validation.constraints.Min
import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.Size
import java.time.LocalDate

data class TriagemRequest(
    @field:NotBlank @field:Size(max = 500)
    @field:Schema(description = "Queixa clínica sem dados pessoais identificáveis.")
    val queixaPrincipal: String,
    val dumIso: LocalDate? = null,
    @field:Min(0) @field:Max(45)
    val igUltrassomSemanas: Int? = null,
    @field:Min(0) @field:Max(6)
    val igUltrassomDias: Int? = null,
    val dataUltrassomIso: LocalDate? = null,
    @field:Min(20) @field:Max(300)
    val paSistolica: Int? = null,
    @field:Min(10) @field:Max(250)
    val paDiastolica: Int? = null,
    @field:Min(0) @field:Max(300)
    val frequenciaCardiaca: Int? = null,
    @field:DecimalMin("20.0") @field:DecimalMax("46.0")
    val temperatura: Double? = null,
    @field:Size(max = 12)
    val sintomasRelatados: List<String> = emptyList(),
    @field:Size(max = 1000)
    val observacoes: String? = null,
    val sinaisClinicos: Map<Sinal, EstadoClinico> = emptyMap(),
    val tipoDemanda: TipoDemanda? = null,
    val primeiraConsultaPreNatal: Boolean? = null,
    @field:Size(max = 40)
    val historicoPreNatal: Map<String, HistoricoItem> = emptyMap()
)
