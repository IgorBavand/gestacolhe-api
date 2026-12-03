package com.obstetrics.records

import com.obstetrics.api.dto.SbarResponse
import com.obstetrics.api.dto.TriageRequest
import com.obstetrics.api.dto.TriageResponse
import com.obstetrics.domain.enums.RiskClassification
import com.obstetrics.domain.protocol.ItemHistory
import jakarta.validation.Valid
import jakarta.validation.constraints.AssertTrue
import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.PastOrPresent
import jakarta.validation.constraints.PositiveOrZero
import jakarta.validation.constraints.Size
import java.time.LocalDate
import java.time.OffsetDateTime
import java.util.UUID

enum class UnitRole { ADMIN, CLINICIAN }
enum class EncounterStatus { WAITING, IN_TRIAGE, TRIAGED, CLOSED }

data class UnitAccess(val id: UUID, val name: String, val role: UnitRole, val canProvideTelecare: Boolean = false)
data class StaffIdentity(val id: UUID, val displayName: String)
data class SessionResponse(val professional: StaffIdentity, val units: List<UnitAccess>)
data class Professional(
    val id: UUID, val displayName: String, val council: String?, val registration: String?,
    val registrationRegion: String?, val role: UnitRole, val active: Boolean
)
data class CreateProfessional(
    @field:NotBlank @field:Size(max = 255) val identitySubject: String,
    @field:NotBlank @field:Size(max = 150) val displayName: String,
    @field:Size(max = 20) val council: String? = null,
    @field:Size(max = 40) val registration: String? = null,
    @field:Size(min = 2, max = 2) val registrationRegion: String? = null
)
data class UpdateMembership(val role: UnitRole, val active: Boolean)
data class Patient(val id: UUID, val fullName: String, val birthDate: LocalDate)
data class WritePatient(
    @field:NotBlank @field:Size(max = 150) val fullName: String,
    @field:PastOrPresent val birthDate: LocalDate
)
data class OpenEncounter(val patientId: UUID)
data class Encounter(
    val id: UUID, val patientId: UUID, val status: EncounterStatus, val assignedTo: UUID?,
    val version: Long, val openedAt: OffsetDateTime, val closedAt: OffsetDateTime?
)
data class RecordTriage(
    @field:Valid val clinicalData: TriageRequest,
    val prenatalCycleId: UUID? = null,
    val decision: RiskClassification? = null,
    @field:Size(max = 500) val decisionReason: String? = null
)
data class SavedTriage(
    val id: UUID, val professionalId: UUID, val result: TriageResponse, val decision: RiskClassification?,
    val decisionReason: String?, val createdAt: OffsetDateTime
)
data class EncounterDetails(val encounter: Encounter, val triages: List<SavedTriage>)
data class SbarDraft(
    val content: SbarResponse, val version: Long, val approvedBy: UUID?, val approvedAt: OffsetDateTime?
)
data class DraftContent(
    @field:NotBlank @field:Size(max = 1000) val situation: String,
    @field:NotBlank @field:Size(max = 1000) val background: String,
    @field:NotBlank @field:Size(max = 2000) val assessment: String,
    @field:NotBlank @field:Size(max = 2000) val recommendation: String
) {
    fun toSbar() = SbarResponse(situation, background, assessment, recommendation)
}
data class EditDraft(@field:PositiveOrZero val version: Long, @field:Valid val content: DraftContent)
data class ReviewDraft(
    @field:PositiveOrZero val version: Long,
    @field:AssertTrue val reviewed: Boolean = false
)
data class DraftVersion(@field:PositiveOrZero val version: Long)
data class UpdatePrenatalItem(val status: ItemHistory)
