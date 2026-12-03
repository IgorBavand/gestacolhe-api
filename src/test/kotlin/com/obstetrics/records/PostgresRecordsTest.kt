package com.obstetrics.records

import com.obstetrics.api.dto.TriageRequest
import com.obstetrics.domain.enums.RiskClassification
import com.obstetrics.domain.protocol.ItemHistory
import com.obstetrics.telecare.TelecareController
import com.obstetrics.telecare.TelecareRecords
import com.obstetrics.telecare.TeleconsultationStatus
import com.obstetrics.telecare.TwilioVideo
import com.obstetrics.telecare.TwilioVideoProperties
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.http.MediaType
import org.springframework.security.oauth2.jwt.Jwt
import org.springframework.test.context.DynamicPropertyRegistry
import org.springframework.test.context.DynamicPropertySource
import org.springframework.web.reactive.function.client.WebClient
import org.springframework.web.server.ResponseStatusException
import java.time.Clock
import java.time.LocalDate
import java.util.UUID

@SpringBootTest(properties = ["llm.openai-api-key=", "app.bootstrap.admin-subject="])
@EnabledIfEnvironmentVariable(named = "TEST_DATABASE_URL", matches = "jdbc:postgresql:.*")
class PostgresRecordsTest @Autowired constructor(
    private val staff: StaffDirectory,
    private val patients: PatientRecords,
    private val encounters: EncounterRecords,
    private val telecare: TelecareRecords,
    private val telecareController: TelecareController,
    private val prescriptionPdf: PrescriptionPdf,
    private val recordsController: RecordsController
) {
    @Test
    fun `registers staff and runs an isolated patient encounter with replay and SBAR approval`() = runBlocking {
        val unit = UUID.randomUUID()
        val otherUnit = UUID.randomUUID()
        val admin = "test-admin-$unit"
        val otherAdmin = "test-admin-$otherUnit"
        val clinician = "test-clinician-$unit"
        staff.bootstrap(BootstrapProperties(admin, unit, "Unidade sintética A"))
        staff.bootstrap(BootstrapProperties(otherAdmin, otherUnit, "Unidade sintética B"))
        val professional = staff.create(admin, unit, CreateProfessional(
            clinician, "Profissional sintético", "COREN", unit.toString(), "CE"
        ))
        assertFalse(professional.active)
        assertTrue(staff.session(clinician).units.isEmpty())
        staff.updateMembership(admin, unit, professional.id, UpdateMembership(UnitRole.CLINICIAN, true))

        val patient = patients.create(admin, unit, WritePatient("Paciente sintética", LocalDate.of(1995, 1, 1)))
        assertEquals(patient, patients.list(clinician, unit, "sintética", 20, 0).single())
        assertEquals(403, assertThrows(ResponseStatusException::class.java) {
            patients.get(clinician, otherUnit, patient.id)
        }.statusCode.value())
        assertEquals(404, assertThrows(ResponseStatusException::class.java) {
            patients.get(otherAdmin, otherUnit, patient.id)
        }.statusCode.value())

        val cycle = UUID.randomUUID()
        patients.updateHistory(clinician, unit, patient.id, cycle, "influenza", ItemHistory.COMPLETED)
        val encounter = encounters.open(admin, unit, patient.id)
        assertEquals(EncounterStatus.WAITING, encounter.status)
        assertEquals(EncounterStatus.IN_TRIAGE, encounters.claim(clinician, unit, encounter.id).status)
        val operation = UUID.randomUUID()
        val request = RecordTriage(
            TriageRequest("Caso sintético", systolicBloodPressure = 145, diastolicBloodPressure = 92), cycle
        )
        val saved = encounters.record(clinician, unit, encounter.id, operation, request)
        assertEquals(RiskClassification.YELLOW, saved.result.riskClassification.color)
        assertEquals(saved, encounters.record(clinician, unit, encounter.id, operation, request))
        assertEquals(1, encounters.get(clinician, unit, encounter.id, 20, 0).triages.size)
        assertEquals(
            professional.id,
            encounters.approveDraft(clinician, unit, encounter.id, saved.id, 0).approvedBy
        )
        assertEquals(EncounterStatus.CLOSED, encounters.close(clinician, unit, encounter.id).status)
        val nextEncounter = encounters.open(admin, unit, patient.id)
        assertTrue(encounters.get(clinician, unit, nextEncounter.id, 20, 0).triages.isEmpty())
        assertEquals(listOf(saved), encounters.assessmentHistory(clinician, unit, nextEncounter.id, 20, 0))
        assertTrue(encounters.assessmentHistory(clinician, unit, nextEncounter.id, 20, 1).isEmpty())
        assertTrue(encounters.assessmentHistory(clinician, unit, encounter.id, 20, 0).isEmpty())
        val anotherPatient = patients.create(admin, unit, WritePatient("Outra paciente", LocalDate.of(1996, 2, 2)))
        val unrelated = encounters.open(admin, unit, anotherPatient.id)
        assertTrue(encounters.assessmentHistory(clinician, unit, unrelated.id, 20, 0).isEmpty())
        assertEquals(403, assertThrows(ResponseStatusException::class.java) {
            encounters.assessmentHistory(clinician, otherUnit, nextEncounter.id, 20, 0)
        }.statusCode.value())
    }

    @Test
    fun `restricts reservations to assigned physicians and links a room to the clinical encounter`() {
        val unit = UUID.randomUUID()
        val admin = "telecare-admin-$unit"
        val physician = "telecare-physician-$unit"
        val nurse = "telecare-nurse-$unit"
        val patient = "telecare-patient-$unit"
        staff.bootstrap(BootstrapProperties(admin, unit, "Unidade de vídeo sintética"))
        val doctor = staff.create(admin, unit, CreateProfessional(physician, "Médico sintético", "CRM", unit.toString(), "CE"))
        val clinician = staff.create(admin, unit, CreateProfessional(nurse, "Enfermagem sintética", "COREN", unit.toString(), "CE"))
        staff.updateMembership(admin, unit, doctor.id, UpdateMembership(UnitRole.CLINICIAN, true))
        staff.updateMembership(admin, unit, clinician.id, UpdateMembership(UnitRole.CLINICIAN, true))
        val patientRecord = patients.create(admin, unit, WritePatient("Paciente sintética", LocalDate.of(1995, 1, 1)))
        telecare.bindIdentity(admin, unit, patientRecord.id, patient)
        val firstSubject = "telecare-first-$unit"
        val firstPatient = patients.create(admin, unit, WritePatient("Primeira paciente sintética", LocalDate.of(1997, 4, 1)))
        telecare.bindIdentity(admin, unit, firstPatient.id, firstSubject)
        val first = telecare.enterQueue(firstSubject, unit)
        val waiting = telecare.enterQueue(patient, unit)
        assertEquals(waiting, telecare.enterQueue(patient, unit))
        assertThrows(ResponseStatusException::class.java) { telecare.claimNext(nurse, unit) }
        assertThrows(ResponseStatusException::class.java) { telecare.physicianQueue(nurse, unit) }
        val queued = telecare.physicianQueue(physician, unit)
        assertEquals(2, queued.waiting)
        assertEquals(listOf(first.id, waiting.id), queued.patients.map { it.id })
        val claim = telecare.claimNext(physician, unit, waiting.id)!!
        assertEquals(listOf(first.id), telecare.physicianQueue(physician, unit).patients.map { it.id })
        assertThrows(ResponseStatusException::class.java) { telecare.claimNext(physician, unit, first.id) }
        assertEquals(waiting.id, claim.id)
        assertEquals(TeleconsultationStatus.PREPARING, claim.status)
        assertEquals(claim, telecare.claimNext(physician, unit))
        val ready = telecare.markReady(physician, unit, claim.id, "RM" + "a".repeat(32))
        assertNotNull(ready.encounterId)
        assertNull(telecare.patientConsultation(patient, unit, claim.id).encounterId)
        assertEquals(EncounterStatus.IN_TRIAGE, encounters.get(physician, unit, ready.encounterId!!, 20, 0).encounter.status)
        val catalog = encounters.searchMedicines(physician, unit, ready.encounterId, "acido", 1, 0)
        assertTrue(catalog.hasMore)
        val nextMedicine = encounters.searchMedicines(physician, unit, ready.encounterId, "ácido", 1, 1).items.single()
        assertNotEquals(catalog.items.single().id, nextMedicine.id)
        assertEquals("Ácido fólico",
            encounters.searchMedicines(physician, unit, ready.encounterId, "ACIDO FOLICO", 10, 0).items.single().name)
        val prescriptionRequest = PrescribeMedicine(
            medicine = "Nome enviado pelo cliente", strength = "Apresentação de teste",
            route = "Via de teste", frequency = "Frequência de teste", catalogId = catalog.items.single().id,
            doseValue = "0.5".toBigDecimal(), doseUnit = "unidade", durationValue = 2.toBigDecimal(),
            durationUnit = MedicationDurationUnit.DAYS, quantityValue = 3.toBigDecimal(), quantityUnit = "unidades"
        )
        assertThrows(IllegalArgumentException::class.java) {
            encounters.savePrescriptionDraft(physician, unit, ready.encounterId, PrescriptionDraft(
                medications = listOf(prescriptionRequest.copy(quantityValue = "1.5".toBigDecimal()))
            ))
        }
        val prescriptionKey = UUID.randomUUID()
        assertEquals(409, assertThrows(ResponseStatusException::class.java) {
            encounters.prescribe(physician, unit, ready.encounterId, prescriptionKey, SendPrescription(0))
        }.statusCode.value())
        val draft = encounters.savePrescriptionDraft(physician, unit, ready.encounterId, PrescriptionDraft(
            medications = listOf(prescriptionRequest, prescriptionRequest.copy(catalogId = nextMedicine.id))
        ))
        assertEquals(draft, encounters.prescriptionDraft(physician, unit, ready.encounterId))
        assertEquals(draft, encounters.savePrescriptionDraft(physician, unit, ready.encounterId, draft.copy(version = 0)))
        assertEquals(409, assertThrows(ResponseStatusException::class.java) {
            encounters.savePrescriptionDraft(physician, unit, ready.encounterId, PrescriptionDraft())
        }.statusCode.value())
        assertTrue(encounters.prescriptions(physician, unit, ready.encounterId).isEmpty())
        val draftPatient = Jwt.withTokenValue("synthetic").header("alg", "RS256").subject(patient).build()
        assertTrue(runBlocking { telecareController.patientPrescriptions(draftPatient, unit, ready.id) }.isEmpty())
        val send = SendPrescription(draft.version)
        val prescription = encounters.prescribe(physician, unit, ready.encounterId, prescriptionKey, send)
        assertEquals(draft.medications, prescription.medications)
        assertEquals(catalog.items.single().name, prescription.medications.first().medicine)
        assertEquals("0.5 unidade", prescription.medications.first().dose)
        assertEquals("2 dias", prescription.medications.first().duration)
        assertEquals("3 unidades", prescription.medications.first().quantity)
        assertTrue(encounters.prescriptionDraft(physician, unit, ready.encounterId).medications.isEmpty())
        assertEquals("Unidade de vídeo sintética", prescription.clinicName)
        assertEquals("Médico sintético", prescription.physicianName)
        assertEquals("CE", prescription.registrationRegion)
        assertEquals(patientRecord.fullName, prescription.patientName)
        assertEquals(prescription, encounters.prescribe(physician, unit, ready.encounterId, prescriptionKey, send))
        assertEquals(listOf(prescription), encounters.prescriptions(physician, unit, ready.encounterId))
        assertEquals(409, assertThrows(ResponseStatusException::class.java) {
            encounters.prescribe(physician, unit, ready.encounterId, prescriptionKey, SendPrescription(draft.version + 1))
        }.statusCode.value())
        val nurseEncounter = encounters.open(admin, unit, patientRecord.id)
        encounters.claim(nurse, unit, nurseEncounter.id)
        assertEquals(403, assertThrows(ResponseStatusException::class.java) {
            encounters.prescribe(nurse, unit, nurseEncounter.id, UUID.randomUUID(), send)
        }.statusCode.value())
        val patientJwt = Jwt.withTokenValue("synthetic").header("alg", "RS256").subject(patient).build()
        val otherJwt = Jwt.withTokenValue("synthetic").header("alg", "RS256").subject(firstSubject).build()
        assertEquals(listOf(prescription), runBlocking { telecareController.patientPrescriptions(patientJwt, unit, ready.id) })
        assertEquals(404, assertThrows(ResponseStatusException::class.java) {
            runBlocking { telecareController.patientPrescriptions(otherJwt, unit, ready.id) }
        }.statusCode.value())
        assertEquals(409, assertThrows(ResponseStatusException::class.java) {
            encounters.close(physician, unit, ready.encounterId)
        }.statusCode.value())
        assertEquals(TeleconsultationStatus.CLOSING, telecare.beginClose(physician, unit, claim.id).status)
        assertEquals(TeleconsultationStatus.CLOSED, telecare.finishClose(physician, unit, claim.id).status)
        assertEquals(EncounterStatus.IN_TRIAGE, encounters.get(physician, unit, ready.encounterId, 20, 0).encounter.status)
        assertFalse(runBlocking { telecareController.patientStatus(patientJwt, unit, ready.id) }.consultationFinalized)
        assertEquals(EncounterStatus.CLOSED, encounters.close(physician, unit, ready.encounterId).status)
        assertTrue(runBlocking { telecareController.patientStatus(patientJwt, unit, ready.id) }.consultationFinalized)
        val patientHistory = telecare.patientHistory(patient, 10, 0).consultations.single()
        assertTrue(patientHistory.hasPrescriptions)
        assertEquals("Médico sintético", patientHistory.physicianName)
        assertNotNull(patientHistory.finishedAt)
        val physicianHistory = telecare.physicianHistory(physician, unit, 10, 0).consultations.single()
        assertEquals(ready.id, physicianHistory.id)
        assertEquals(ready.encounterId, physicianHistory.encounterId)
        assertEquals(patientRecord.fullName, physicianHistory.patientName)
        assertNotNull(physicianHistory.finishedAt)
        val otherPhysician = "history-other-physician-$unit"
        val otherDoctor = staff.create(admin, unit, CreateProfessional(otherPhysician, "Outro médico", "CRM", "other-" + unit.toString().take(30), "CE"))
        staff.updateMembership(admin, unit, otherDoctor.id, UpdateMembership(UnitRole.CLINICIAN, true))
        assertTrue(telecare.physicianHistory(otherPhysician, unit, 10, 0).consultations.isEmpty())
        assertTrue(telecare.patientHistory(firstSubject, 10, 0).consultations.isEmpty())
        assertEquals(403, assertThrows(ResponseStatusException::class.java) {
            telecare.physicianHistory(nurse, unit, 10, 0)
        }.statusCode.value())
        assertEquals(listOf(prescription), runBlocking { telecareController.patientPrescriptions(patientJwt, unit, ready.id) })
        val patientPdf = runBlocking { telecareController.patientPrescriptionPdf(patientJwt, unit, ready.id, prescription.id) }
        assertEquals(MediaType.APPLICATION_PDF, patientPdf.headers.contentType)
        assertEquals("receita-${prescription.id}.pdf", patientPdf.headers.contentDisposition.filename)
        assertEquals("no-store", patientPdf.headers.cacheControl)
        val pdfData = patientPdf.body!!.toString(Charsets.ISO_8859_1)
        assertTrue(pdfData.startsWith("%PDF-"))
        assertTrue(pdfData.contains("/Subtype /Image"))
        val doctorJwt = Jwt.withTokenValue("synthetic").header("alg", "RS256").subject(physician).build()
        val doctorPdf = runBlocking { recordsController.prescriptionPdf(doctorJwt, unit, ready.encounterId, prescription.id) }
        assertEquals(MediaType.APPLICATION_PDF, doctorPdf.headers.contentType)
        assertEquals(404, assertThrows(ResponseStatusException::class.java) {
            runBlocking { telecareController.patientPrescriptionPdf(otherJwt, unit, ready.id, prescription.id) }
        }.statusCode.value())
        assertEquals(404, assertThrows(ResponseStatusException::class.java) {
            runBlocking { telecareController.patientPrescriptionPdf(patientJwt, unit, ready.id, UUID.randomUUID()) }
        }.statusCode.value())
        assertNull(telecare.patientActive(patient, unit))
        val reopened = telecare.enterQueue(patient, unit)
        telecare.claimNext(physician, unit, reopened.id)
        val secondReady = telecare.markReady(physician, unit, reopened.id, "RM" + "b".repeat(32))
        val stale = telecare.patientActiveRecord(patient, unit)!!
        val reconciled = telecare.recordCompletedRoom(stale)
        assertEquals(TeleconsultationStatus.CLOSED, reconciled.status)
        assertEquals(reconciled, telecare.recordCompletedRoom(stale))
        assertEquals(secondReady.encounterId, reconciled.view.encounterId)
        assertEquals(EncounterStatus.IN_TRIAGE, encounters.get(physician, unit, secondReady.encounterId!!, 20, 0).encounter.status)
        assertNull(telecare.patientActive(patient, unit))
        assertNull(telecare.physicianActiveRecord(physician, unit))
        assertEquals(listOf(first.id), telecare.physicianQueue(physician, unit).patients.map { it.id })
        val newRequest = telecare.enterQueue(patient, unit)
        assertNotEquals(reopened.id, newRequest.id)
        assertEquals(listOf(first.id, newRequest.id), telecare.physicianQueue(physician, unit).patients.map { it.id })

        val preparing = telecare.claimNext(physician, unit, newRequest.id)!!
        assertEquals(TeleconsultationStatus.PREPARING, preparing.status)
        assertEquals(TeleconsultationStatus.CANCELLED, telecare.cancel(patient, unit, preparing.id).status)
        assertNull(telecare.physicianActiveRecord(physician, unit))
        val abandoned = telecare.enterQueue(patient, unit)
        telecare.claimNext(physician, unit, abandoned.id)
        val abandonedRoom = telecare.markReady(physician, unit, abandoned.id, "RM" + "c".repeat(32))
        val unavailableVideo = TwilioVideo(TwilioVideoProperties(), Clock.systemUTC(), WebClient.builder())
        val unavailableController = TelecareController(telecare, unavailableVideo, encounters, prescriptionPdf)
        val patientView = runBlocking { unavailableController.patientStatus(patientJwt, unit, abandoned.id) }
        assertEquals(TeleconsultationStatus.READY, patientView.status)
        assertTrue(patientView.videoStatusUnavailable)
        assertFalse(patientView.canJoinVideo)
        assertEquals(404, assertThrows(ResponseStatusException::class.java) {
            runBlocking { unavailableController.cancel(otherJwt, unit, abandoned.id) }
        }.statusCode.value())
        assertEquals(TeleconsultationStatus.CLOSED,
            runBlocking { unavailableController.cancel(patientJwt, unit, abandoned.id) }.status)
        assertNull(telecare.patientActive(patient, unit))
        assertNull(telecare.physicianActiveRecord(physician, unit))
        assertEquals(EncounterStatus.IN_TRIAGE,
            encounters.get(physician, unit, abandonedRoom.encounterId!!, 20, 0).encounter.status)
        val replacement = telecare.enterQueue(patient, unit)
        assertEquals(TeleconsultationStatus.CLOSED,
            runBlocking { unavailableController.cancel(patientJwt, unit, abandoned.id) }.status)
        assertEquals(listOf(first.id, replacement.id), telecare.physicianQueue(physician, unit).patients.map { it.id })
    }

    @Test
    fun `paginates patient consultation history across linked units without exposing other patients`() {
        val firstUnit = UUID.randomUUID()
        val secondUnit = UUID.randomUUID()
        val subject = "history-patient-$firstUnit"
        val encounters = listOf(firstUnit, secondUnit).mapIndexed { index, unit ->
            val admin = "history-admin-$unit"
            staff.bootstrap(BootstrapProperties(admin, unit, "Unidade sintética ${index + 1}"))
            val patient = patients.create(admin, unit, WritePatient("Paciente sintética", LocalDate.of(1995, 1, 1)))
            telecare.bindIdentity(admin, unit, patient.id, subject)
            val completed = telecare.enterQueue(subject, unit)
            telecare.cancel(subject, unit, completed.id)
            telecare.enterQueue(subject, unit)
            completed.id
        }
        val firstPage = telecare.patientHistory(subject, 1, 0)
        assertTrue(firstPage.hasMore)
        val secondPage = telecare.patientHistory(subject, 1, 1)
        assertFalse(secondPage.hasMore)
        assertEquals(encounters.toSet(), (firstPage.consultations + secondPage.consultations).map { it.id }.toSet())
        assertTrue((firstPage.consultations + secondPage.consultations).all { it.status == TeleconsultationStatus.CANCELLED })
        assertTrue(telecare.patientHistory("unlinked-$subject", 10, 0).consultations.isEmpty())
    }

    companion object {
        @JvmStatic
        @DynamicPropertySource
        fun database(registry: DynamicPropertyRegistry) {
            registry.add("spring.datasource.url") { System.getenv("TEST_DATABASE_URL") }
            registry.add("spring.datasource.username") { System.getenv("TEST_DATABASE_USER") ?: "gestacolhe" }
            registry.add("spring.datasource.password") { System.getenv("TEST_DATABASE_PASSWORD") ?: "" }
        }
    }
}
