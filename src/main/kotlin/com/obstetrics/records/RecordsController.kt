package com.obstetrics.records

import jakarta.validation.Valid
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.springframework.http.HttpStatus
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.security.oauth2.jwt.Jwt
import org.springframework.web.bind.annotation.*
import java.util.UUID

@RestController
@RequestMapping("/api/v1")
class RecordsController(
    private val staff: StaffDirectory,
    private val patients: PatientRecords,
    private val encounters: EncounterRecords,
    private val prescriptionPdf: PrescriptionPdf
) {
    @GetMapping("/me")
    suspend fun me(@AuthenticationPrincipal jwt: Jwt) = onDatabase { staff.session(jwt.subject) }

    @GetMapping("/units")
    suspend fun units(@AuthenticationPrincipal jwt: Jwt) = onDatabase { staff.session(jwt.subject).units }

    @PostMapping("/units/{unitId}/professionals")
    @ResponseStatus(HttpStatus.CREATED)
    suspend fun createProfessional(@AuthenticationPrincipal jwt: Jwt, @PathVariable unitId: UUID,
        @Valid @RequestBody request: CreateProfessional) =
        onDatabase { staff.create(jwt.subject, unitId, request) }

    @GetMapping("/units/{unitId}/professionals")
    suspend fun professionals(@AuthenticationPrincipal jwt: Jwt, @PathVariable unitId: UUID,
        @RequestParam(defaultValue = "20") limit: Int, @RequestParam(defaultValue = "0") offset: Int) =
        onDatabase { validatePagination(limit, offset); staff.list(jwt.subject, unitId, limit, offset) }

    @PutMapping("/units/{unitId}/professionals/{professionalId}/membership")
    suspend fun updateMembership(@AuthenticationPrincipal jwt: Jwt, @PathVariable unitId: UUID,
        @PathVariable professionalId: UUID, @RequestBody request: UpdateMembership) =
        onDatabase { staff.updateMembership(jwt.subject, unitId, professionalId, request) }

    @PostMapping("/units/{unitId}/patients")
    @ResponseStatus(HttpStatus.CREATED)
    suspend fun createPatient(@AuthenticationPrincipal jwt: Jwt, @PathVariable unitId: UUID,
        @Valid @RequestBody request: WritePatient) =
        onDatabase { patients.create(jwt.subject, unitId, request) }

    @GetMapping("/units/{unitId}/patients")
    suspend fun patients(@AuthenticationPrincipal jwt: Jwt, @PathVariable unitId: UUID,
        @RequestParam(defaultValue = "") search: String, @RequestParam(defaultValue = "20") limit: Int,
        @RequestParam(defaultValue = "0") offset: Int) =
        onDatabase {
            validatePagination(limit, offset)
            patients.list(jwt.subject, unitId, search, limit, offset)
        }

    @GetMapping("/units/{unitId}/patients/{patientId}")
    suspend fun patient(@AuthenticationPrincipal jwt: Jwt, @PathVariable unitId: UUID, @PathVariable patientId: UUID) =
        onDatabase { patients.get(jwt.subject, unitId, patientId) }

    @PutMapping("/units/{unitId}/patients/{patientId}")
    suspend fun updatePatient(@AuthenticationPrincipal jwt: Jwt, @PathVariable unitId: UUID,
        @PathVariable patientId: UUID, @Valid @RequestBody request: WritePatient) =
        onDatabase { patients.update(jwt.subject, unitId, patientId, request) }

    @PutMapping("/units/{unitId}/patients/{patientId}/prenatal-cycles/{cycleId}/items/{itemId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    suspend fun updatePrenatalItem(@AuthenticationPrincipal jwt: Jwt, @PathVariable unitId: UUID,
        @PathVariable patientId: UUID, @PathVariable cycleId: UUID, @PathVariable itemId: String,
        @RequestBody request: UpdatePrenatalItem) {
        onDatabase { patients.updateHistory(jwt.subject, unitId, patientId, cycleId, itemId, request.status) }
    }

    @GetMapping("/units/{unitId}/patients/{patientId}/prenatal-cycles/{cycleId}/items")
    suspend fun prenatalItems(@AuthenticationPrincipal jwt: Jwt, @PathVariable unitId: UUID,
        @PathVariable patientId: UUID, @PathVariable cycleId: UUID) =
        onDatabase { patients.getHistory(jwt.subject, unitId, patientId, cycleId) }

    @PostMapping("/units/{unitId}/encounters")
    @ResponseStatus(HttpStatus.CREATED)
    suspend fun openEncounter(@AuthenticationPrincipal jwt: Jwt, @PathVariable unitId: UUID,
        @RequestBody request: OpenEncounter) =
        onDatabase { encounters.open(jwt.subject, unitId, request.patientId) }

    @GetMapping("/units/{unitId}/encounters")
    suspend fun queue(@AuthenticationPrincipal jwt: Jwt, @PathVariable unitId: UUID,
        @RequestParam(defaultValue = "WAITING") status: EncounterStatus,
        @RequestParam(defaultValue = "20") limit: Int, @RequestParam(defaultValue = "0") offset: Int) =
        onDatabase { validatePagination(limit, offset); encounters.list(jwt.subject, unitId, status, limit, offset) }

    @GetMapping("/units/{unitId}/encounters/{encounterId}")
    suspend fun encounter(@AuthenticationPrincipal jwt: Jwt, @PathVariable unitId: UUID, @PathVariable encounterId: UUID,
        @RequestParam(defaultValue = "20") limit: Int, @RequestParam(defaultValue = "0") offset: Int) =
        onDatabase { validatePagination(limit, offset); encounters.get(jwt.subject, unitId, encounterId, limit, offset) }

    @GetMapping("/units/{unitId}/encounters/{encounterId}/assessment-history")
    suspend fun assessmentHistory(@AuthenticationPrincipal jwt: Jwt, @PathVariable unitId: UUID,
        @PathVariable encounterId: UUID, @RequestParam(defaultValue = "20") limit: Int,
        @RequestParam(defaultValue = "0") offset: Int) = onDatabase {
        validatePagination(limit, offset)
        encounters.assessmentHistory(jwt.subject, unitId, encounterId, limit, offset)
    }

    @GetMapping("/units/{unitId}/encounters/{encounterId}/prescriptions")
    suspend fun prescriptions(@AuthenticationPrincipal jwt: Jwt, @PathVariable unitId: UUID, @PathVariable encounterId: UUID) =
        onDatabase { encounters.prescriptions(jwt.subject, unitId, encounterId) }

    @GetMapping("/units/{unitId}/encounters/{encounterId}/prescriptions/{prescriptionId}/pdf", produces = ["application/pdf"])
    suspend fun prescriptionPdf(@AuthenticationPrincipal jwt: Jwt, @PathVariable unitId: UUID,
        @PathVariable encounterId: UUID, @PathVariable prescriptionId: UUID) =
        prescriptionPdf.download(onDatabase { encounters.prescription(jwt.subject, unitId, encounterId, prescriptionId) })

    @GetMapping("/units/{unitId}/encounters/{encounterId}/prescriptions/medications")
    suspend fun searchMedicines(@AuthenticationPrincipal jwt: Jwt, @PathVariable unitId: UUID, @PathVariable encounterId: UUID,
        @RequestParam(defaultValue = "") search: String, @RequestParam(defaultValue = "10") limit: Int,
        @RequestParam(defaultValue = "0") offset: Int) = onDatabase {
            validatePagination(limit, offset)
            require(search.length <= 120) { "Termo de busca muito longo." }
            encounters.searchMedicines(jwt.subject, unitId, encounterId, search, limit, offset)
        }

    @GetMapping("/units/{unitId}/encounters/{encounterId}/prescriptions/draft")
    suspend fun prescriptionDraft(@AuthenticationPrincipal jwt: Jwt, @PathVariable unitId: UUID, @PathVariable encounterId: UUID) =
        onDatabase { encounters.prescriptionDraft(jwt.subject, unitId, encounterId) }

    @PutMapping("/units/{unitId}/encounters/{encounterId}/prescriptions/draft")
    suspend fun savePrescriptionDraft(@AuthenticationPrincipal jwt: Jwt, @PathVariable unitId: UUID, @PathVariable encounterId: UUID,
        @Valid @RequestBody draft: PrescriptionDraft) =
        onDatabase { encounters.savePrescriptionDraft(jwt.subject, unitId, encounterId, draft) }

    @PostMapping("/units/{unitId}/encounters/{encounterId}/prescriptions")
    @ResponseStatus(HttpStatus.CREATED)
    suspend fun prescribe(@AuthenticationPrincipal jwt: Jwt, @PathVariable unitId: UUID, @PathVariable encounterId: UUID,
        @RequestHeader("Idempotency-Key") operation: UUID, @Valid @RequestBody request: SendPrescription) =
        onDatabase { encounters.prescribe(jwt.subject, unitId, encounterId, operation, request) }

    @PostMapping("/units/{unitId}/encounters/{encounterId}/claim")
    suspend fun claim(@AuthenticationPrincipal jwt: Jwt, @PathVariable unitId: UUID, @PathVariable encounterId: UUID) =
        onDatabase { encounters.claim(jwt.subject, unitId, encounterId) }

    @PostMapping("/units/{unitId}/encounters/{encounterId}/close")
    suspend fun close(@AuthenticationPrincipal jwt: Jwt, @PathVariable unitId: UUID, @PathVariable encounterId: UUID) =
        onDatabase { encounters.close(jwt.subject, unitId, encounterId) }

    @PostMapping("/units/{unitId}/encounters/{encounterId}/triages")
    @ResponseStatus(HttpStatus.CREATED)
    suspend fun recordTriage(@AuthenticationPrincipal jwt: Jwt, @PathVariable unitId: UUID,
        @PathVariable encounterId: UUID, @RequestHeader("Idempotency-Key") operationId: UUID,
        @Valid @RequestBody request: RecordTriage) =
        encounters.record(jwt.subject, unitId, encounterId, operationId, request)

    @GetMapping("/units/{unitId}/encounters/{encounterId}/triages/{triageId}/sbar")
    suspend fun draft(@AuthenticationPrincipal jwt: Jwt, @PathVariable unitId: UUID,
        @PathVariable encounterId: UUID, @PathVariable triageId: UUID) =
        onDatabase { encounters.draft(jwt.subject, unitId, encounterId, triageId) }

    @PutMapping("/units/{unitId}/encounters/{encounterId}/triages/{triageId}/sbar")
    suspend fun editDraft(@AuthenticationPrincipal jwt: Jwt, @PathVariable unitId: UUID,
        @PathVariable encounterId: UUID, @PathVariable triageId: UUID, @Valid @RequestBody request: EditDraft) =
        onDatabase { encounters.editDraft(jwt.subject, unitId, encounterId, triageId, request) }

    @PostMapping("/units/{unitId}/encounters/{encounterId}/triages/{triageId}/sbar/approve")
    suspend fun approveDraft(@AuthenticationPrincipal jwt: Jwt, @PathVariable unitId: UUID,
        @PathVariable encounterId: UUID, @PathVariable triageId: UUID, @Valid @RequestBody request: DraftVersion) =
        onDatabase { encounters.approveDraft(jwt.subject, unitId, encounterId, triageId, request.version) }

    @PostMapping("/units/{unitId}/encounters/{encounterId}/triages/{triageId}/sbar/generate")
    suspend fun generateDraft(@AuthenticationPrincipal jwt: Jwt, @PathVariable unitId: UUID,
        @PathVariable encounterId: UUID, @PathVariable triageId: UUID, @Valid @RequestBody request: DraftVersion) =
        encounters.generateDraft(jwt.subject, unitId, encounterId, triageId, request.version)

    private fun validatePagination(limit: Int, offset: Int) {
        require(limit in 1..100 && offset >= 0) { "Paginação inválida." }
    }

    private suspend fun <T> onDatabase(block: () -> T): T = withContext(Dispatchers.IO) { block() }
}
