package com.obstetrics.telecare

import com.obstetrics.records.EncounterRecords
import com.obstetrics.records.PrescriptionPdf
import com.obstetrics.records.conflict
import com.obstetrics.records.missing
import jakarta.validation.Valid
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.springframework.http.HttpStatus
import org.springframework.http.ResponseEntity
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.security.oauth2.jwt.Jwt
import org.springframework.web.bind.annotation.*
import org.springframework.web.server.ResponseStatusException
import java.util.UUID

@RestController
@RequestMapping("/api/v1")
class TelecareController(
    private val records: TelecareRecords, private val video: TwilioVideo, private val encounters: EncounterRecords,
    private val prescriptionPdf: PrescriptionPdf
) {
    @PutMapping("/units/{unitId}/patients/{patientId}/telecare-identity")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    suspend fun bind(
        @AuthenticationPrincipal jwt: Jwt, @PathVariable unitId: UUID,
        @PathVariable patientId: UUID, @Valid @RequestBody request: BindPatientIdentity
    ) {
        database { records.bindIdentity(jwt.subject, unitId, patientId, request.subject) }
    }

    @GetMapping("/telecare/patient/units")
    suspend fun units(@AuthenticationPrincipal jwt: Jwt) = database { records.patientUnits(jwt.subject) }

    @GetMapping("/telecare/patient/history")
    suspend fun patientHistory(@AuthenticationPrincipal jwt: Jwt,
        @RequestParam(defaultValue = "10") limit: Int, @RequestParam(defaultValue = "0") offset: Int) =
        database {
            require(limit in 1..50 && offset >= 0) { "Paginação inválida." }
            records.patientHistory(jwt.subject, limit, offset)
        }

    @GetMapping("/units/{unitId}/telecare/patient/{id}/prescriptions")
    suspend fun patientPrescriptions(@AuthenticationPrincipal jwt: Jwt, @PathVariable unitId: UUID, @PathVariable id: UUID) =
        database {
            val record = records.patientRecord(jwt.subject, unitId, id)
            record.view.encounterId?.let { encounters.prescriptionsForEncounter(unitId, it) }.orEmpty()
        }

    @GetMapping("/units/{unitId}/telecare/patient/{id}/prescriptions/{prescriptionId}/pdf", produces = ["application/pdf"])
    suspend fun patientPrescriptionPdf(@AuthenticationPrincipal jwt: Jwt, @PathVariable unitId: UUID,
        @PathVariable id: UUID, @PathVariable prescriptionId: UUID) =
        prescriptionPdf.download(database {
            val record = records.patientRecord(jwt.subject, unitId, id)
            val encounterId = record.view.encounterId ?: missing()
            encounters.prescriptionForEncounter(unitId, encounterId, prescriptionId)
        })

    @PostMapping("/units/{unitId}/telecare/patient/queue")
    suspend fun enter(@AuthenticationPrincipal jwt: Jwt, @PathVariable unitId: UUID): Teleconsultation {
        database { records.patientActiveRecord(jwt.subject, unitId) }?.let { reconcileCompletedRoom(it) }
        return database { records.enterQueue(jwt.subject, unitId) }
    }

    @GetMapping("/units/{unitId}/telecare/patient/active")
    suspend fun patientActive(@AuthenticationPrincipal jwt: Jwt, @PathVariable unitId: UUID) =
        response(database { records.patientActiveRecord(jwt.subject, unitId) }?.let { patientView(it) })

    @GetMapping("/units/{unitId}/telecare/patient/{id}")
    suspend fun patientStatus(@AuthenticationPrincipal jwt: Jwt, @PathVariable unitId: UUID, @PathVariable id: UUID) =
        patientView(database { records.patientRecord(jwt.subject, unitId, id) })

    @PostMapping("/units/{unitId}/telecare/patient/{id}/cancel")
    suspend fun cancel(@AuthenticationPrincipal jwt: Jwt, @PathVariable unitId: UUID, @PathVariable id: UUID): Teleconsultation {
        val record = database { records.cancel(jwt.subject, unitId, id) }
        record.roomSid?.let { completeRoomIfAvailable(it) }
        return record.patientView()
    }

    private suspend fun completeRoomIfAvailable(sid: String) {
        try {
            video.complete(sid)
        } catch (error: ResponseStatusException) {
            if (error.statusCode != HttpStatus.SERVICE_UNAVAILABLE) throw error
            // The local consultation is already closed. The provider enforces its room timeout.
        }
    }

    @PostMapping("/units/{unitId}/telecare/patient/{id}/video-token")
    suspend fun patientToken(@AuthenticationPrincipal jwt: Jwt, @PathVariable unitId: UUID, @PathVariable id: UUID): VideoAccess {
        val record = reconcileCompletedRoom(database { records.patientRecord(jwt.subject, unitId, id) })
        val access = patientRoomAccess(record)
        if (!access.physicianPresent && !access.patientPreviouslyJoined) conflict()
        return token(database { records.patientRecord(jwt.subject, unitId, id) }, "patient")
    }

    private suspend fun patientView(record: TelecareRecord): Teleconsultation {
        val hasPrescriptions = record.view.encounterId?.let { id ->
            database { encounters.hasPrescriptions(record.unitId, id) }
        } ?: false
        return try {
            val current = reconcileCompletedRoom(record)
            val access = patientRoomAccess(current)
            val finalized = if (current.status == TeleconsultationStatus.CLOSED) {
                current.view.encounterId?.let { id -> database { encounters.isEncounterClosed(current.unitId, id) } } ?: false
            } else false
            current.patientView().copy(canJoinVideo = access.physicianPresent,
                canRejoinVideo = access.patientPreviouslyJoined, hasPrescriptions = hasPrescriptions,
                consultationFinalized = finalized)
        } catch (error: ResponseStatusException) {
            if (error.statusCode != HttpStatus.SERVICE_UNAVAILABLE) throw error
            record.patientView().copy(hasPrescriptions = hasPrescriptions, videoStatusUnavailable = true)
        }
    }

    private suspend fun reconcileCompletedRoom(record: TelecareRecord): TelecareRecord {
        val sid = record.roomSid ?: return record
        if (record.status != TeleconsultationStatus.READY && record.status != TeleconsultationStatus.CLOSING) return record
        return if (video.isRoomCompleted(sid)) database { records.recordCompletedRoom(record) } else record
    }

    private suspend fun patientRoomAccess(record: TelecareRecord): PatientRoomAccess =
        if (record.status == TeleconsultationStatus.READY)
            video.patientRoomAccess(record.roomSid!!, "physician-${record.id}", "patient-${record.id}")
        else PatientRoomAccess()

    @GetMapping("/units/{unitId}/telecare/physician/history")
    suspend fun physicianHistory(@AuthenticationPrincipal jwt: Jwt, @PathVariable unitId: UUID,
        @RequestParam(defaultValue = "10") limit: Int, @RequestParam(defaultValue = "0") offset: Int) =
        database {
            require(limit in 1..50 && offset >= 0) { "Paginação inválida." }
            records.physicianHistory(jwt.subject, unitId, limit, offset)
        }

    @GetMapping("/units/{unitId}/telecare/physician/queue")
    suspend fun waiting(@AuthenticationPrincipal jwt: Jwt, @PathVariable unitId: UUID) =
        database { records.physicianQueue(jwt.subject, unitId) }

    @GetMapping("/units/{unitId}/telecare/physician/active")
    suspend fun physicianActive(@AuthenticationPrincipal jwt: Jwt, @PathVariable unitId: UUID) =
        response(database { records.physicianActiveRecord(jwt.subject, unitId) }
            ?.let { reconcileCompletedRoom(it).view })

    @PostMapping("/units/{unitId}/telecare/physician/claim-next")
    suspend fun claim(@AuthenticationPrincipal jwt: Jwt, @PathVariable unitId: UUID): ResponseEntity<Teleconsultation> {
        val consultation = database { records.claimNext(jwt.subject, unitId) }
        return response(consultation)
    }

    @PostMapping("/units/{unitId}/telecare/physician/{id}/claim")
    suspend fun claimPatient(@AuthenticationPrincipal jwt: Jwt, @PathVariable unitId: UUID, @PathVariable id: UUID): Teleconsultation =
        database { records.claimNext(jwt.subject, unitId, id) ?: conflict() }

    @PostMapping("/units/{unitId}/telecare/physician/{id}/start")
    suspend fun start(@AuthenticationPrincipal jwt: Jwt, @PathVariable unitId: UUID, @PathVariable id: UUID): Teleconsultation {
        val record = database { records.assignedRecord(jwt.subject, unitId, id) }
        if (record.status == TeleconsultationStatus.READY) return record.view
        if (record.status != TeleconsultationStatus.PREPARING) conflict()
        val sid = video.createOrRecover("gestacolhe-$id")
        return try {
            database { records.markReady(jwt.subject, unitId, id, sid) }
        } catch (error: ResponseStatusException) {
            if (error.statusCode == HttpStatus.CONFLICT) completeRoomIfAvailable(sid)
            throw error
        }
    }

    @PostMapping("/units/{unitId}/telecare/physician/{id}/cancel")
    suspend fun abandon(@AuthenticationPrincipal jwt: Jwt, @PathVariable unitId: UUID, @PathVariable id: UUID) =
        database { records.abandon(jwt.subject, unitId, id) }

    @PostMapping("/units/{unitId}/telecare/physician/{id}/video-token")
    suspend fun physicianToken(@AuthenticationPrincipal jwt: Jwt, @PathVariable unitId: UUID, @PathVariable id: UUID) =
        token(database { records.assignedRecord(jwt.subject, unitId, id) }, "physician")

    @PostMapping("/units/{unitId}/telecare/physician/{id}/close")
    suspend fun close(@AuthenticationPrincipal jwt: Jwt, @PathVariable unitId: UUID, @PathVariable id: UUID): Teleconsultation {
        val record = database { records.beginClose(jwt.subject, unitId, id) }
        if (record.status == TeleconsultationStatus.CLOSED) return record.view
        video.complete(record.roomSid!!)
        return database { records.finishClose(jwt.subject, unitId, id) }
    }

    private fun token(record: TelecareRecord, role: String): VideoAccess {
        if (record.status != TeleconsultationStatus.READY) conflict()
        return video.access(record.roomSid!!, "$role-${record.id}")
    }

    private fun response(value: Teleconsultation?): ResponseEntity<Teleconsultation> =
        if (value == null) ResponseEntity.noContent().build() else ResponseEntity.ok(value)

    private suspend fun <T> database(operation: () -> T): T = withContext(Dispatchers.IO) { operation() }
}
