package com.obstetrics.telecare

import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.Size
import java.time.Instant
import java.time.LocalDate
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
    val encounterId: UUID? = null,
    val canJoinVideo: Boolean = false,
    val canRejoinVideo: Boolean = false,
    val hasPrescriptions: Boolean = false,
    val videoStatusUnavailable: Boolean = false,
    val consultationFinalized: Boolean = false
)

data class PatientConsultationSummary(
    val id: UUID,
    val unitId: UUID,
    val unitName: String,
    val status: TeleconsultationStatus,
    val requestedAt: OffsetDateTime,
    val hasPrescriptions: Boolean,
    val finishedAt: OffsetDateTime?,
    val physicianName: String?
)

data class PhysicianConsultationSummary(
    val id: UUID,
    val unitId: UUID,
    val unitName: String,
    val encounterId: UUID,
    val patientName: String,
    val status: TeleconsultationStatus,
    val requestedAt: OffsetDateTime,
    val finishedAt: OffsetDateTime?
)

data class ConsultationHistory<T>(val consultations: List<T>, val hasMore: Boolean)

internal data class PatientRoomAccess(
    val physicianPresent: Boolean = false,
    val patientPreviouslyJoined: Boolean = false
)

data class VideoAccess(val token: String, val roomSid: String, val expiresAt: Instant)

data class WaitingPatient(val id: UUID, val fullName: String, val birthDate: LocalDate, val requestedAt: OffsetDateTime)
data class PhysicianQueue(val waiting: Int, val patients: List<WaitingPatient>)
