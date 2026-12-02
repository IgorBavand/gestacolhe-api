package com.obstetrics.records

import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.Size
import java.time.OffsetDateTime
import java.util.UUID

data class PrescribeMedicine(
    @field:NotBlank @field:Size(max = 120) val medicine: String,
    @field:NotBlank @field:Size(max = 80) val strength: String,
    @field:NotBlank @field:Size(max = 80) val dose: String,
    @field:NotBlank @field:Size(max = 80) val route: String,
    @field:NotBlank @field:Size(max = 80) val frequency: String,
    @field:NotBlank @field:Size(max = 80) val duration: String,
    @field:NotBlank @field:Size(max = 80) val quantity: String,
    @field:Size(max = 400) val instructions: String = ""
)

data class Prescription(
    val id: UUID,
    val issuedAt: OffsetDateTime,
    val clinicName: String,
    val patientName: String,
    val physicianName: String,
    val registration: String,
    val registrationRegion: String,
    val medication: PrescribeMedicine
)
