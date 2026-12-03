package com.obstetrics.records

import com.fasterxml.jackson.databind.ObjectMapper
import com.fasterxml.jackson.module.kotlin.readValue
import com.obstetrics.agent.AgentContext
import com.obstetrics.agent.ObstetricAgentService
import com.obstetrics.api.dto.SbarResponse
import com.obstetrics.api.dto.TriageResponse
import com.obstetrics.application.TriageService
import com.obstetrics.domain.enums.RiskClassification
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.springframework.http.HttpStatus
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import org.springframework.transaction.support.TransactionTemplate
import org.springframework.web.server.ResponseStatusException
import java.sql.ResultSet
import java.time.OffsetDateTime
import java.util.UUID

@Service
class EncounterRecords(
    private val jdbc: JdbcClient,
    private val transactions: TransactionTemplate,
    private val mapper: ObjectMapper,
    private val staff: StaffDirectory,
    private val patients: PatientRecords,
    private val triage: TriageService,
    private val agent: ObstetricAgentService
) {
    @Transactional
    fun open(subject: String, unitId: UUID, patientId: UUID): Encounter {
        val actor = staff.requireRole(subject, unitId, UnitRole.ADMIN, UnitRole.CLINICIAN)
        patients.find(unitId, patientId)
        val id = UUID.randomUUID()
        jdbc.sql("""
            INSERT INTO encounter (unit_id, id, patient_id, opened_by, status)
            VALUES (:unit, :id, :patient, :actor, 'WAITING')
        """).param("unit", unitId).param("id", id).param("patient", patientId).param("actor", actor.id).update()
        staff.audit(unitId, actor.id, "ENCOUNTER_OPENED", id)
        return encounter(unitId, id)
    }

    @Transactional
    fun list(subject: String, unitId: UUID, status: EncounterStatus, limit: Int, offset: Int): List<Encounter> {
        val actor = staff.requireRole(subject, unitId, UnitRole.ADMIN, UnitRole.CLINICIAN)
        val encounters = jdbc.sql("""
            SELECT * FROM encounter WHERE unit_id = :unit AND status = :status
            ORDER BY opened_at, id LIMIT :limit OFFSET :offset
        """).param("unit", unitId).param("status", status.name).param("limit", limit).param("offset", offset)
            .query { rs, _ -> encounterRow(rs) }.list()
        staff.audit(unitId, actor.id, "ENCOUNTERS_LISTED", null)
        return encounters
    }

    @Transactional
    fun get(subject: String, unitId: UUID, id: UUID, limit: Int, offset: Int): EncounterDetails {
        val actor = staff.requireRole(subject, unitId, UnitRole.CLINICIAN)
        val encounter = encounter(unitId, id)
        val records = triageQuery(unitId, id, "ORDER BY created_at DESC, id LIMIT :limit OFFSET :offset")
            .param("limit", limit).param("offset", offset).query { rs, _ -> triageRow(rs) }.list()
        staff.audit(unitId, actor.id, "ENCOUNTER_VIEWED", id)
        return EncounterDetails(encounter, records)
    }

    @Transactional
    fun assessmentHistory(subject: String, unitId: UUID, id: UUID, limit: Int, offset: Int): List<SavedTriage> {
        val actor = staff.requireRole(subject, unitId, UnitRole.CLINICIAN)
        val current = encounter(unitId, id)
        val records = jdbc.sql("""
            SELECT t.* FROM encounter e
            JOIN triage_record t ON t.unit_id = e.unit_id AND t.encounter_id = e.id
            WHERE e.unit_id = :unit AND e.patient_id = :patient AND e.id <> :encounter
            ORDER BY t.created_at DESC, t.id LIMIT :limit OFFSET :offset
        """).param("unit", unitId).param("patient", current.patientId).param("encounter", id)
            .param("limit", limit).param("offset", offset).query { rs, _ -> triageRow(rs) }.list()
        staff.audit(unitId, actor.id, "ASSESSMENT_HISTORY_VIEWED", id)
        return records
    }

    fun searchMedicines(subject: String, unitId: UUID, id: UUID, search: String, limit: Int, offset: Int): CatalogPage {
        val actor = staff.requireRole(subject, unitId, UnitRole.CLINICIAN)
        requirePrescriber(encounter(unitId, id), unitId, actor.id)
        val page = jdbc.sql("""
            SELECT id, name FROM medication_catalog
            WHERE strpos(translate(lower(name), :accents, :plain), translate(lower(:search), :accents, :plain)) > 0
            ORDER BY lower(name), id LIMIT :limit OFFSET :offset
        """).param("search", search.trim()).param("limit", limit + 1).param("offset", offset)
            .param("accents", "áàâãäéèêëíìîïóòôõöúùûüç").param("plain", "aaaaaeeeeiiiiooooouuuuc")
            .query { rs, _ -> CatalogMedicine(rs.getLong("id"), rs.getString("name")) }.list()
        return CatalogPage(page.take(limit), page.size > limit)
    }

    fun prescriptionDraft(subject: String, unitId: UUID, id: UUID): PrescriptionDraft {
        val actor = staff.requireRole(subject, unitId, UnitRole.CLINICIAN)
        val current = encounter(unitId, id)
        requirePrescriber(current, unitId, actor.id)
        return readPrescriptionDraft(unitId, id)
    }

    @Transactional
    fun savePrescriptionDraft(subject: String, unitId: UUID, id: UUID, draft: PrescriptionDraft): PrescriptionDraft {
        val actor = staff.requireRole(subject, unitId, UnitRole.CLINICIAN)
        val current = encounter(unitId, id, lock = true)
        requirePrescriber(current, unitId, actor.id)
        requireAssignment(current, actor.id)
        val saved = readPrescriptionDraft(unitId, id)
        val medications = draft.medications.map { item ->
            if (item in saved.medications) item else normalizeMedication(item)
        }
        if (draft.version != saved.version) {
            if (draft.version == saved.version - 1 && medications == saved.medications) return saved
            conflict()
        }
        return writePrescriptionDraft(unitId, id, PrescriptionDraft(draft.version + 1, medications))
    }

    private fun normalizeMedication(item: PrescribeMedicine): PrescribeMedicine {
        val catalogId = requireNotNull(item.catalogId) { "Selecione um medicamento do catálogo." }
        val name = jdbc.sql("SELECT name FROM medication_catalog WHERE id = :id")
            .param("id", catalogId).query(String::class.java).optional().orElseThrow {
                ResponseStatusException(HttpStatus.BAD_REQUEST, "Medicamento não encontrado no catálogo.")
            }
        val dose = requireNotNull(item.doseValue).stripTrailingZeros()
        require(dose.signum() > 0 && dose.scale() <= 3 && dose < java.math.BigDecimal("1000000")) {
            "Informe uma dose positiva com até três casas decimais."
        }
        val duration = positiveMedicationInteger(item.durationValue)
        val durationUnit = requireNotNull(item.durationUnit)
        val quantity = positiveMedicationInteger(item.quantityValue)
        val doseUnit = item.doseUnit?.trim().orEmpty()
        val quantityUnit = item.quantityUnit?.trim().orEmpty()
        require(doseUnit.isNotEmpty() && quantityUnit.isNotEmpty()) { "Informe as unidades da dose e da quantidade." }
        val doseValue = dose.toPlainString()
        return item.copy(medicine = name, dose = "$doseValue $doseUnit", doseValue = doseValue.toBigDecimal(),
            doseUnit = doseUnit, durationValue = duration.toBigDecimal(), quantityValue = quantity.toBigDecimal(),
            duration = "$duration ${if (duration == 1) durationUnit.singular else durationUnit.plural}",
            quantity = "$quantity $quantityUnit", quantityUnit = quantityUnit)
    }

    private fun positiveMedicationInteger(value: java.math.BigDecimal?): Int {
        require(value != null && value.signum() > 0 && value < java.math.BigDecimal("1000000") &&
            value.stripTrailingZeros().scale() <= 0) { "Duração e quantidade precisam ser inteiros positivos." }
        return value.intValueExact()
    }

    private fun requirePrescriber(encounter: Encounter, unitId: UUID, physicianId: UUID) {
        if (encounter.assignedTo != physicianId) forbidden()
        val allowed = jdbc.sql("""
            SELECT EXISTS (SELECT 1 FROM professional d
                WHERE d.id = :actor AND d.active AND d.council = 'CRM'
                  AND d.registration IS NOT NULL AND d.registration_region IS NOT NULL)
                AND EXISTS (SELECT 1 FROM teleconsultation t
                    WHERE t.unit_id = :unit AND t.encounter_id = :encounter)
        """).param("actor", physicianId).param("unit", unitId).param("encounter", encounter.id)
            .query(Boolean::class.java).single()
        if (!allowed) forbidden()
    }

    private fun readPrescriptionDraft(unitId: UUID, id: UUID): PrescriptionDraft = jdbc.sql("""
        SELECT version, medications FROM prescription_draft WHERE unit_id = :unit AND encounter_id = :id
    """).param("unit", unitId).param("id", id).query { rs, _ ->
        PrescriptionDraft(rs.getLong("version"), mapper.readValue(rs.getString("medications")))
    }.optional().orElse(PrescriptionDraft())

    private fun writePrescriptionDraft(unitId: UUID, id: UUID, draft: PrescriptionDraft): PrescriptionDraft {
        jdbc.sql("""
            INSERT INTO prescription_draft (unit_id, encounter_id, version, medications)
            VALUES (:unit, :id, :version, CAST(:medications AS jsonb))
            ON CONFLICT (unit_id, encounter_id) DO UPDATE
            SET version = EXCLUDED.version, medications = EXCLUDED.medications
        """).param("unit", unitId).param("id", id).param("version", draft.version)
            .param("medications", mapper.writeValueAsString(draft.medications)).update()
        return draft
    }

    @Transactional
    fun prescribe(subject: String, unitId: UUID, id: UUID, operation: UUID, request: SendPrescription): Prescription {
        val actor = staff.requireRole(subject, unitId, UnitRole.CLINICIAN)
        val current = encounter(unitId, id, lock = true)
        requirePrescriber(current, unitId, actor.id)
        val existing = prescriptionQuery(unitId, id, "AND id = :operation")
            .param("operation", operation).query { rs, _ -> prescriptionRow(rs) }.optional().orElse(null)
        if (existing != null) {
            if (existing.draftVersion != request.draftVersion) conflict()
            return existing
        }
        requireAssignment(current, actor.id)
        val draft = readPrescriptionDraft(unitId, id)
        if (draft.version != request.draftVersion || draft.medications.isEmpty()) conflict()
        val issued = jdbc.sql("""
            INSERT INTO prescription (unit_id, encounter_id, id, physician_id, clinic_name,
                patient_name, physician_name, registration, registration_region, medication, draft_version)
            SELECT e.unit_id, e.id, :operation, d.id, u.name, p.full_name,
                d.display_name, d.registration, d.registration_region, CAST(:medication AS jsonb), :draftVersion
            FROM encounter e
            JOIN care_unit u ON u.id = e.unit_id
            JOIN patient p ON p.unit_id = e.unit_id AND p.id = e.patient_id
            JOIN professional d ON d.id = e.assigned_to
            WHERE e.unit_id = :unit AND e.id = :id AND d.id = :actor AND d.active AND d.council = 'CRM'
                AND d.registration IS NOT NULL AND d.registration_region IS NOT NULL
                AND EXISTS (SELECT 1 FROM teleconsultation t
                            WHERE t.unit_id = e.unit_id AND t.encounter_id = e.id)
            RETURNING *
        """).param("unit", unitId).param("id", id).param("operation", operation).param("actor", actor.id)
            .param("medication", mapper.writeValueAsString(draft.medications)).param("draftVersion", draft.version)
            .query { rs, _ -> prescriptionRow(rs) }.optional().orElse(null) ?: forbidden()
        writePrescriptionDraft(unitId, id, PrescriptionDraft(version = draft.version + 1))
        staff.audit(unitId, actor.id, "PRESCRIPTION_ISSUED", operation)
        return issued
    }

    @Transactional
    fun prescriptions(subject: String, unitId: UUID, id: UUID): List<Prescription> {
        val actor = staff.requireRole(subject, unitId, UnitRole.CLINICIAN)
        encounter(unitId, id)
        staff.audit(unitId, actor.id, "PRESCRIPTIONS_VIEWED", id)
        return prescriptionsForEncounter(unitId, id)
    }

    @Transactional
    fun prescription(subject: String, unitId: UUID, encounterId: UUID, prescriptionId: UUID): Prescription {
        val actor = staff.requireRole(subject, unitId, UnitRole.CLINICIAN)
        val prescription = prescriptionForEncounter(unitId, encounterId, prescriptionId)
        staff.audit(unitId, actor.id, "PRESCRIPTION_VIEWED", prescriptionId)
        return prescription
    }

    internal fun prescriptionForEncounter(unitId: UUID, encounterId: UUID, prescriptionId: UUID): Prescription =
        prescriptionQuery(unitId, encounterId, "AND id = :prescription")
            .param("prescription", prescriptionId).query { rs, _ -> prescriptionRow(rs) }.optional().orElse(null) ?: missing()

    internal fun isEncounterClosed(unitId: UUID, id: UUID): Boolean =
        encounter(unitId, id).status == EncounterStatus.CLOSED

    internal fun hasPrescriptions(unitId: UUID, id: UUID): Boolean =
        jdbc.sql("SELECT EXISTS (SELECT 1 FROM prescription WHERE unit_id = :unit AND encounter_id = :encounter)")
            .param("unit", unitId).param("encounter", id).query(Boolean::class.java).single()

    internal fun prescriptionsForEncounter(unitId: UUID, id: UUID): List<Prescription> =
        prescriptionQuery(unitId, id, "ORDER BY issued_at DESC, id").query { rs, _ -> prescriptionRow(rs) }.list()

    private fun prescriptionQuery(unitId: UUID, id: UUID, clause: String) =
        jdbc.sql("SELECT * FROM prescription WHERE unit_id = :unit AND encounter_id = :encounter $clause")
            .param("unit", unitId).param("encounter", id)

    private fun prescriptionRow(rs: ResultSet) = Prescription(
        rs.getObject("id", UUID::class.java), rs.getObject("issued_at", OffsetDateTime::class.java),
        rs.getString("clinic_name"), rs.getString("patient_name"), rs.getString("physician_name"),
        rs.getString("registration"), rs.getString("registration_region"),
        mapper.readValue(rs.getString("medication")), rs.getObject("draft_version", Long::class.javaObjectType)
    )

    @Transactional
    fun claim(subject: String, unitId: UUID, id: UUID): Encounter {
        val actor = staff.requireRole(subject, unitId, UnitRole.CLINICIAN)
        val current = encounter(unitId, id, lock = true)
        if (current.status == EncounterStatus.IN_TRIAGE && current.assignedTo == actor.id) return current
        if (current.status != EncounterStatus.WAITING) conflict()
        jdbc.sql("""
            UPDATE encounter SET status = 'IN_TRIAGE', assigned_to = :actor, version = version + 1
            WHERE unit_id = :unit AND id = :id
        """).param("actor", actor.id).param("unit", unitId).param("id", id).update()
        staff.audit(unitId, actor.id, "ENCOUNTER_CLAIMED", id)
        return encounter(unitId, id)
    }

    @Transactional
    fun close(subject: String, unitId: UUID, id: UUID): Encounter {
        val actor = staff.requireRole(subject, unitId, UnitRole.CLINICIAN)
        val current = encounter(unitId, id, lock = true)
        if (current.assignedTo != actor.id) forbidden()
        if (current.status == EncounterStatus.CLOSED) return current
        val videoStatus = jdbc.sql("""
            SELECT status FROM teleconsultation WHERE unit_id = :unit AND encounter_id = :id
        """).param("unit", unitId).param("id", id).query(String::class.java).optional().orElse(null)
        if (videoStatus == null) {
            if (current.status != EncounterStatus.TRIAGED) conflict()
        } else if (videoStatus != "CLOSED" || current.status !in setOf(EncounterStatus.IN_TRIAGE, EncounterStatus.TRIAGED)) {
            conflict()
        }
        jdbc.sql("""
            UPDATE encounter SET status = 'CLOSED', closed_at = now(), version = version + 1
            WHERE unit_id = :unit AND id = :id
        """).param("unit", unitId).param("id", id).update()
        staff.audit(unitId, actor.id, "ENCOUNTER_CLOSED", id)
        return encounter(unitId, id)
    }

    suspend fun record(subject: String, unitId: UUID, id: UUID, operationId: UUID, request: RecordTriage): SavedTriage {
        val snapshot = withContext(Dispatchers.IO) {
            val actor = staff.requireRole(subject, unitId, UnitRole.CLINICIAN)
            val current = encounter(unitId, id)
            val existing = replay(unitId, id, operationId, actor.id, request)
            if (existing != null) return@withContext Triple(current, request.clinicalData, existing)
            requireAssignment(current, actor.id)
            val history = request.prenatalCycleId?.let { patients.history(unitId, current.patientId, it) }
            val input = if (history == null) request.clinicalData else request.clinicalData.copy(prenatalHistory = history)
            Triple(current, input, null)
        }
        snapshot.third?.let { return it }
        val result = triage.triage(snapshot.second)
        val reason = request.decisionReason?.trim()?.takeIf(String::isNotEmpty)
        require(request.decision == null || request.decision == result.riskClassification.color || reason != null) {
            "Informe o motivo da divergência da classificação."
        }
        return withContext(Dispatchers.IO) {
            transactions.execute {
                val actor = staff.requireRole(subject, unitId, UnitRole.CLINICIAN)
                val current = encounter(unitId, id, lock = true)
                replay(unitId, id, operationId, actor.id, request)?.let { return@execute it }
                requireAssignment(current, actor.id)
                if (current.version != snapshot.first.version) conflict()
                val triageId = UUID.randomUUID()
                val saved = jdbc.sql("""
                    INSERT INTO triage_record (unit_id, encounter_id, id, professional_id, operation_id,
                                               clinical_input, result, decision, decision_reason)
                    VALUES (:unit, :encounter, :id, :actor, :operation, CAST(:input AS jsonb),
                            CAST(:result AS jsonb), :decision, :reason)
                    RETURNING *
                """).param("unit", unitId).param("encounter", id).param("id", triageId).param("actor", actor.id)
                    .param("operation", operationId).param("input", mapper.writeValueAsString(request))
                    .param("result", mapper.writeValueAsString(result)).param("decision", request.decision?.name)
                    .param("reason", reason).query { rs, _ -> triageRow(rs) }.single()
                jdbc.sql("""
                    INSERT INTO sbar_draft (unit_id, encounter_id, triage_id, content, updated_by)
                    VALUES (:unit, :encounter, :triage, CAST(:content AS jsonb), :actor)
                """).param("unit", unitId).param("encounter", id).param("triage", triageId)
                    .param("content", mapper.writeValueAsString(result.sbar)).param("actor", actor.id).update()
                jdbc.sql("""
                    UPDATE encounter SET status = 'TRIAGED', version = version + 1 WHERE unit_id = :unit AND id = :id
                """).param("unit", unitId).param("id", id).update()
                staff.audit(unitId, actor.id, "TRIAGE_RECORDED", triageId)
                saved
            } ?: error("Triage transaction did not produce a result.")
        }
    }

    @Transactional
    fun draft(subject: String, unitId: UUID, id: UUID, triageId: UUID): SbarDraft {
        val actor = staff.requireRole(subject, unitId, UnitRole.CLINICIAN)
        return draftRow(unitId, id, triageId).also { staff.audit(unitId, actor.id, "SBAR_VIEWED", triageId) }
    }

    @Transactional
    fun editDraft(subject: String, unitId: UUID, id: UUID, triageId: UUID, request: EditDraft): SbarDraft {
        val actor = staff.requireRole(subject, unitId, UnitRole.CLINICIAN)
        return updateDraft(unitId, id, triageId, actor.id, request.version, request.content.toSbar())
    }

    @Transactional
    fun approveDraft(subject: String, unitId: UUID, id: UUID, triageId: UUID, version: Long): SbarDraft {
        val actor = staff.requireRole(subject, unitId, UnitRole.CLINICIAN)
        return updateDraft(unitId, id, triageId, actor.id, version, null)
    }

    suspend fun generateDraft(subject: String, unitId: UUID, id: UUID, triageId: UUID, version: Long): SbarDraft {
        val (request, result, draft) = withContext(Dispatchers.IO) {
            staff.requireRole(subject, unitId, UnitRole.CLINICIAN)
            val draft = draftRow(unitId, id, triageId)
            if (draft.version != version || draft.approvedAt != null) conflict()
            triageQuery(unitId, id, "AND id = :id").param("id", triageId).query { rs, _ ->
                Triple(mapper.readValue(rs.getString("clinical_input"), RecordTriage::class.java).clinicalData,
                    triageRow(rs).result, draft)
            }.single()
        }
        val pressure = if (request.systolicBloodPressure == null && request.diastolicBloodPressure == null) null else
            "${request.systolicBloodPressure ?: "?"}/${request.diastolicBloodPressure ?: "?"} mmHg"
        val narrative = agent.generate(AgentContext(
            request.chiefComplaint.trim(), request.reportedSymptoms, pressure, request.heartRate,
            request.temperature, result.dating, result.riskClassification, result.prenatalChecklist,
            forClinicalReport = true
        )) ?: throw ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Geração por IA indisponível.")
        return withContext(Dispatchers.IO) {
            transactions.execute {
                val actor = staff.requireRole(subject, unitId, UnitRole.CLINICIAN)
                updateDraft(unitId, id, triageId, actor.id, version,
                    draft.content.copy(situation = narrative.situation, background = narrative.background))
            } ?: error("Draft transaction did not produce a result.")
        }
    }

    private fun updateDraft(unitId: UUID, id: UUID, triageId: UUID, actor: UUID, version: Long, content: SbarResponse?): SbarDraft {
        draftRow(unitId, id, triageId)
        val update = if (content == null) "approved_by = :actor, approved_at = now()"
            else "content = CAST(:content AS jsonb), updated_by = :actor"
        val query = jdbc.sql("""
            UPDATE sbar_draft SET $update, version = version + 1
            WHERE unit_id = :unit AND encounter_id = :encounter AND triage_id = :triage
              AND version = :version AND approved_at IS NULL
        """).param("unit", unitId).param("encounter", id).param("triage", triageId)
            .param("version", version).param("actor", actor)
        if (content != null) query.param("content", mapper.writeValueAsString(content))
        if (query.update() == 0) conflict()
        staff.audit(unitId, actor, if (content == null) "SBAR_APPROVED" else "SBAR_UPDATED", triageId)
        return draftRow(unitId, id, triageId)
    }

    private fun draftRow(unitId: UUID, id: UUID, triageId: UUID): SbarDraft = jdbc.sql("""
        SELECT * FROM sbar_draft WHERE unit_id = :unit AND encounter_id = :encounter AND triage_id = :triage
    """).param("unit", unitId).param("encounter", id).param("triage", triageId).query { rs, _ ->
        SbarDraft(mapper.readValue(rs.getString("content"), SbarResponse::class.java), rs.getLong("version"),
            rs.getObject("approved_by", UUID::class.java), rs.getObject("approved_at", OffsetDateTime::class.java))
    }.optional().orElse(null) ?: missing()

    private fun requireAssignment(encounter: Encounter, actor: UUID) {
        if (encounter.assignedTo != actor) forbidden()
        if (encounter.status !in setOf(EncounterStatus.IN_TRIAGE, EncounterStatus.TRIAGED)) conflict()
    }

    private fun encounter(unitId: UUID, id: UUID, lock: Boolean = false): Encounter {
        val locking = if (lock) "FOR UPDATE" else ""
        return jdbc.sql("SELECT * FROM encounter WHERE unit_id = :unit AND id = :id $locking")
            .param("unit", unitId).param("id", id).query { rs, _ -> encounterRow(rs) }.optional().orElse(null) ?: missing()
    }

    private fun encounterRow(rs: ResultSet) = Encounter(
        rs.getObject("id", UUID::class.java), rs.getObject("patient_id", UUID::class.java),
        EncounterStatus.valueOf(rs.getString("status")), rs.getObject("assigned_to", UUID::class.java),
        rs.getLong("version"), rs.getObject("opened_at", OffsetDateTime::class.java),
        rs.getObject("closed_at", OffsetDateTime::class.java)
    )

    private fun triageQuery(unitId: UUID, id: UUID, clause: String) =
        jdbc.sql("SELECT * FROM triage_record WHERE unit_id = :unit AND encounter_id = :encounter $clause")
            .param("unit", unitId).param("encounter", id)

    private fun replay(unitId: UUID, id: UUID, operationId: UUID, actor: UUID, request: RecordTriage): SavedTriage? =
        triageQuery(unitId, id, "AND operation_id = :operation").param("operation", operationId).query { rs, _ ->
            if (actor != rs.getObject("professional_id", UUID::class.java) ||
                request != mapper.readValue(rs.getString("clinical_input"), RecordTriage::class.java)
            ) conflict()
            triageRow(rs)
        }.optional().orElse(null)

    private fun triageRow(rs: ResultSet) = SavedTriage(
        rs.getObject("id", UUID::class.java), rs.getObject("professional_id", UUID::class.java),
        mapper.readValue(rs.getString("result"), TriageResponse::class.java),
        rs.getString("decision")?.let(RiskClassification::valueOf), rs.getString("decision_reason"),
        rs.getObject("created_at", OffsetDateTime::class.java)
    )
}
