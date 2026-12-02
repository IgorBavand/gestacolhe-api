package com.obstetrics.telecare

import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.Size
import java.time.Instant
import java.time.OffsetDateTime
import java.util.UUID

data class BindPatientIdentity(@field:NotBlank @field:Size(max = 255) val subject: String)

data class TelecareUnit(val id: UUID, val name: String)
enum class TeleconsultationStatus { WAITING, PREPARING, READY, CLOSING, CLOSED, CANCELLED }

data class Teleconsultation(
    val id: UUID,
    val status: TeleconsultationStatus,
    val requestedAt: OffsetDateTime,
    val finishedAt: OffsetDateTime?,
    val encounterId: UUID? = null
)

data class VideoAccess(val token: String, val roomSid: String, val expiresAt: Instant)
