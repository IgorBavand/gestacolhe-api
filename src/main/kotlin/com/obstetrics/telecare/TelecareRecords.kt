package com.obstetrics.telecare

import com.obstetrics.records.StaffDirectory
import com.obstetrics.records.UnitRole
import com.obstetrics.records.conflict
import com.obstetrics.records.forbidden
import com.obstetrics.records.missing
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.sql.ResultSet
import java.time.OffsetDateTime
import java.util.UUID

@Service
class TelecareRecords(private val jdbc: JdbcClient, private val staff: StaffDirectory) {
    @Transactional
    fun bindIdentity(subject: String, unitId: UUID, patientId: UUID, identity: String) {
        val administrator = staff.requireRole(subject, unitId, UnitRole.ADMIN)
        require(identity == identity.trim())
        val exists = jdbc.sql("SELECT EXISTS (SELECT 1 FROM patient WHERE unit_id = :unit AND id = :patient)")
            .param("unit", unitId).param("patient", patientId).query(Boolean::class.java).single()
        if (!exists) missing()
        val inserted = jdbc.sql("""
            INSERT INTO patient_identity (unit_id, patient_id, subject) VALUES (:unit, :patient, :identity)
            ON CONFLICT DO NOTHING
        """).param("unit", unitId).param("patient", patientId).param("identity", identity).update()
        if (inserted == 0 && patientId != patientIdentity(identity, unitId)) conflict()
        staff.audit(unitId, administrator.id, "PATIENT_IDENTITY_BOUND", patientId)
    }

    fun patientUnits(subject: String): List<TelecareUnit> = jdbc.sql("""
        SELECT u.id, u.name FROM care_unit u JOIN patient_identity p ON p.unit_id = u.id
        WHERE p.subject = :subject ORDER BY u.name, u.id
    """).param("subject", subject).query { rs, _ ->
        TelecareUnit(rs.getObject("id", UUID::class.java), rs.getString("name"))
    }.list()

    @Transactional
    fun enterQueue(subject: String, unitId: UUID): Teleconsultation {
        val patientId = patientIdentity(subject, unitId) ?: forbidden()
        val id = UUID.randomUUID()
        jdbc.sql("""
            INSERT INTO teleconsultation (id, unit_id, patient_id, status)
            VALUES (:id, :unit, :patient, 'WAITING') ON CONFLICT DO NOTHING
        """).param("id", id).param("unit", unitId).param("patient", patientId).update()
        return patientActive(subject, unitId) ?: conflict()
    }

    fun patientHistory(subject: String, limit: Int, offset: Int): ConsultationHistory<PatientConsultationSummary> {
        val consultations = jdbc.sql("""
            SELECT t.id, t.unit_id, u.name AS unit_name, t.status, t.requested_at, t.finished_at,
                   d.display_name AS physician_name,
                   EXISTS (SELECT 1 FROM prescription rx
                           WHERE rx.unit_id = t.unit_id AND rx.encounter_id = t.encounter_id) AS has_prescriptions
            FROM patient_identity p
            JOIN teleconsultation t ON t.unit_id = p.unit_id AND t.patient_id = p.patient_id
            JOIN care_unit u ON u.id = t.unit_id
            LEFT JOIN professional d ON d.id = t.physician_id
            WHERE p.subject = :subject AND t.status IN ('CLOSED', 'CANCELLED')
            ORDER BY t.requested_at DESC, t.id DESC
            LIMIT :limit OFFSET :offset
        """).param("subject", subject).param("limit", limit + 1).param("offset", offset)
            .query { rs, _ ->
                PatientConsultationSummary(rs.getObject("id", UUID::class.java), rs.getObject("unit_id", UUID::class.java),
                    rs.getString("unit_name"), TeleconsultationStatus.valueOf(rs.getString("status")),
                    rs.getObject("requested_at", OffsetDateTime::class.java), rs.getBoolean("has_prescriptions"),
                    rs.getObject("finished_at", OffsetDateTime::class.java), rs.getString("physician_name"))
            }.list()
        return ConsultationHistory(consultations.take(limit), consultations.size > limit)
    }

    fun physicianHistory(subject: String, unitId: UUID, limit: Int, offset: Int): ConsultationHistory<PhysicianConsultationSummary> {
        val physicianId = physician(subject, unitId)
        val consultations = jdbc.sql("""
            SELECT t.id, t.unit_id, u.name AS unit_name, t.encounter_id, p.full_name,
                   t.status, t.requested_at, t.finished_at
            FROM teleconsultation t
            JOIN care_unit u ON u.id = t.unit_id
            JOIN patient p ON p.unit_id = t.unit_id AND p.id = t.patient_id
            WHERE t.unit_id = :unit AND t.physician_id = :physician AND t.status = 'CLOSED'
            ORDER BY t.requested_at DESC, t.id DESC
            LIMIT :limit OFFSET :offset
        """).param("unit", unitId).param("physician", physicianId).param("limit", limit + 1).param("offset", offset)
            .query { rs, _ ->
                PhysicianConsultationSummary(rs.getObject("id", UUID::class.java), rs.getObject("unit_id", UUID::class.java),
                    rs.getString("unit_name"), rs.getObject("encounter_id", UUID::class.java), rs.getString("full_name"),
                    TeleconsultationStatus.valueOf(rs.getString("status")),
                    rs.getObject("requested_at", OffsetDateTime::class.java),
                    rs.getObject("finished_at", OffsetDateTime::class.java))
            }.list()
        return ConsultationHistory(consultations.take(limit), consultations.size > limit)
    }

    fun patientActive(subject: String, unitId: UUID): Teleconsultation? =
        patientActiveRecord(subject, unitId)?.patientView()

    fun patientActiveRecord(subject: String, unitId: UUID): TelecareRecord? {
        val patientId = patientIdentity(subject, unitId) ?: forbidden()
        return jdbc.sql("""
            SELECT * FROM teleconsultation WHERE unit_id = :unit AND patient_id = :patient
            AND status IN ('WAITING', 'PREPARING', 'READY', 'CLOSING')
        """).param("unit", unitId).param("patient", patientId).query { rs, _ -> row(rs) }
            .optional().orElse(null)
    }

    fun patientConsultation(subject: String, unitId: UUID, id: UUID): Teleconsultation =
        patientRecord(subject, unitId, id).patientView()

    @Transactional
    fun cancel(subject: String, unitId: UUID, id: UUID): TelecareRecord {
        val record = patientRecord(subject, unitId, id, lock = true)
        if (record.status == TeleconsultationStatus.CANCELLED || record.status == TeleconsultationStatus.CLOSED) return record
        val status = if (record.view.encounterId == null) TeleconsultationStatus.CANCELLED else TeleconsultationStatus.CLOSED
        return jdbc.sql("""
            UPDATE teleconsultation SET status = :status, finished_at = now()
            WHERE id = :id AND unit_id = :unit RETURNING *
        """).param("status", status.name).param("id", id).param("unit", unitId)
            .query { rs, _ -> row(rs) }.single()
    }

    fun physicianQueue(subject: String, unitId: UUID): PhysicianQueue {
        physician(subject, unitId)
        val patients = jdbc.sql("""
            SELECT t.id, patient.full_name, patient.birth_date, t.requested_at
            FROM teleconsultation t
            JOIN patient_identity p ON p.unit_id = t.unit_id AND p.patient_id = t.patient_id
            JOIN patient ON patient.unit_id = t.unit_id AND patient.id = t.patient_id
            WHERE t.unit_id = :unit AND t.status = 'WAITING' AND p.subject <> :subject
            ORDER BY t.requested_at, t.id
        """).param("unit", unitId).param("subject", subject).query { rs, _ ->
            WaitingPatient(rs.getObject("id", UUID::class.java), rs.getString("full_name"),
                rs.getObject("birth_date", java.time.LocalDate::class.java),
                rs.getObject("requested_at", OffsetDateTime::class.java))
        }.list()
        return PhysicianQueue(patients.size, patients)
    }

    fun physicianActiveRecord(subject: String, unitId: UUID): TelecareRecord? =
        physicianActiveRecord(physician(subject, unitId))?.takeIf { it.unitId == unitId }

    @Transactional
    fun recordCompletedRoom(record: TelecareRecord): TelecareRecord {
        val closed = jdbc.sql("""
            UPDATE teleconsultation SET status = 'CLOSED', finished_at = now()
            WHERE unit_id = :unit AND id = :id AND room_sid = :sid AND status IN ('READY', 'CLOSING')
            RETURNING *
        """).param("unit", record.unitId).param("id", record.id).param("sid", record.roomSid)
            .query { rs, _ -> row(rs) }.optional().orElse(null)
        if (closed != null) {
            staff.audit(closed.unitId, closed.physicianId!!, "TELECONSULTATION_ROOM_COMPLETED", closed.id)
            return closed
        }
        return find(record.unitId, record.id)
    }

    @Transactional
    fun claimNext(subject: String, unitId: UUID, selected: UUID? = null): Teleconsultation? {
        val physicianId = physician(subject, unitId, lock = true)
        physicianActiveRecord(physicianId)?.let { existing ->
            if (existing.unitId != unitId || (selected != null && existing.id != selected)) conflict()
            return existing.view
        }
        val selection = if (selected == null) "" else "AND t.id = :selected"
        val query = jdbc.sql("""
            SELECT t.* FROM teleconsultation t JOIN patient_identity p
                ON p.unit_id = t.unit_id AND p.patient_id = t.patient_id
            WHERE t.unit_id = :unit AND t.status = 'WAITING' AND p.subject <> :subject $selection
            ORDER BY t.requested_at, t.id LIMIT 1 FOR UPDATE OF t SKIP LOCKED
        """).param("unit", unitId).param("subject", subject)
        if (selected != null) query.param("selected", selected)
        val next = query.query { rs, _ -> row(rs) }.optional().orElse(null) ?: return null
        jdbc.sql("""
            UPDATE teleconsultation SET physician_id = :actor, status = 'PREPARING'
            WHERE id = :id AND unit_id = :unit
        """).param("actor", physicianId).param("id", next.id).param("unit", unitId).update()
        staff.audit(unitId, physicianId, "TELECONSULTATION_CLAIMED", next.id)
        return next.view.copy(status = TeleconsultationStatus.PREPARING)
    }

    @Transactional
    fun abandon(subject: String, unitId: UUID, id: UUID): Teleconsultation {
        val record = assignedRecord(subject, unitId, id, lock = true)
        if (record.status == TeleconsultationStatus.CANCELLED) return record.view
        if (record.status != TeleconsultationStatus.PREPARING) conflict()
        val updated = jdbc.sql("""
            UPDATE teleconsultation SET status = 'CANCELLED', finished_at = now()
            WHERE id = :id AND unit_id = :unit RETURNING *
        """).param("id", id).param("unit", unitId).query { rs, _ -> row(rs) }.single()
        staff.audit(unitId, record.physicianId!!, "TELECONSULTATION_CANCELLED", id)
        return updated.view
    }

    @Transactional
    fun markReady(subject: String, unitId: UUID, id: UUID, sid: String): Teleconsultation {
        val record = assignedRecord(subject, unitId, id, lock = true)
        if (record.status == TeleconsultationStatus.READY && record.roomSid == sid) return record.view
        if (record.status != TeleconsultationStatus.PREPARING) conflict()
        val encounter = UUID.randomUUID()
        val physicianId = record.physicianId!!
        jdbc.sql("""
            INSERT INTO encounter (unit_id, id, patient_id, opened_by, assigned_to, status)
            VALUES (:unit, :id, :patient, :actor, :actor, 'IN_TRIAGE')
        """).param("unit", unitId).param("id", encounter).param("patient", record.patientId)
            .param("actor", physicianId).update()
        jdbc.sql("""
            UPDATE teleconsultation SET room_sid = :sid, encounter_id = :encounter, status = 'READY'
            WHERE id = :id AND unit_id = :unit
        """).param("sid", sid).param("encounter", encounter).param("id", id).param("unit", unitId).update()
        staff.audit(unitId, physicianId, "TELECONSULTATION_READY", id)
        return record.view.copy(status = TeleconsultationStatus.READY, encounterId = encounter)
    }

    @Transactional
    fun beginClose(subject: String, unitId: UUID, id: UUID): TelecareRecord {
        val record = assignedRecord(subject, unitId, id, lock = true)
        if (record.status == TeleconsultationStatus.CLOSED || record.status == TeleconsultationStatus.CLOSING) return record
        if (record.status != TeleconsultationStatus.READY) conflict()
        jdbc.sql("UPDATE teleconsultation SET status = 'CLOSING' WHERE id = :id AND unit_id = :unit")
            .param("id", id).param("unit", unitId).update()
        return record.copy(view = record.view.copy(status = TeleconsultationStatus.CLOSING))
    }

    @Transactional
    fun finishClose(subject: String, unitId: UUID, id: UUID): Teleconsultation {
        val record = assignedRecord(subject, unitId, id, lock = true)
        if (record.status == TeleconsultationStatus.CLOSED) return record.view
        if (record.status != TeleconsultationStatus.CLOSING) conflict()
        val updated = jdbc.sql("""
            UPDATE teleconsultation SET status = 'CLOSED', finished_at = now()
            WHERE id = :id AND unit_id = :unit RETURNING *
        """).param("id", id).param("unit", unitId).query { rs, _ -> row(rs) }.single()
        staff.audit(unitId, record.physicianId!!, "TELECONSULTATION_CLOSED", id)
        return updated.view
    }

    fun patientRecord(subject: String, unitId: UUID, id: UUID, lock: Boolean = false): TelecareRecord {
        val patientId = patientIdentity(subject, unitId) ?: forbidden()
        return jdbc.sql("""
            SELECT * FROM teleconsultation
            WHERE unit_id = :unit AND id = :id AND patient_id = :patient
            ${if (lock) "FOR UPDATE" else ""}
        """).param("unit", unitId).param("id", id).param("patient", patientId)
            .query { rs, _ -> row(rs) }.optional().orElse(null) ?: missing()
    }

    fun assignedRecord(subject: String, unitId: UUID, id: UUID, lock: Boolean = false): TelecareRecord {
        val physicianId = physician(subject, unitId, lock)
        return find(unitId, id, lock).takeIf { it.physicianId == physicianId } ?: missing()
    }

    private fun physician(subject: String, unitId: UUID, lock: Boolean = false): UUID {
        val clause = if (lock) "FOR UPDATE OF p FOR SHARE OF m" else ""
        return jdbc.sql("""
            SELECT p.id FROM professional p JOIN unit_membership m ON m.professional_id = p.id
            WHERE p.identity_subject = :subject AND p.active AND p.council = 'CRM'
              AND p.registration IS NOT NULL AND m.unit_id = :unit AND m.active AND m.role = 'CLINICIAN'
            $clause
        """).param("subject", subject).param("unit", unitId).query(UUID::class.java).optional().orElse(null)
            ?: forbidden()
    }

    private fun patientIdentity(subject: String, unitId: UUID): UUID? = jdbc.sql("""
        SELECT patient_id FROM patient_identity WHERE subject = :subject AND unit_id = :unit
    """).param("subject", subject).param("unit", unitId).query(UUID::class.java).optional().orElse(null)

    private fun physicianActiveRecord(id: UUID): TelecareRecord? = jdbc.sql("""
        SELECT * FROM teleconsultation WHERE physician_id = :id AND status IN ('PREPARING', 'READY', 'CLOSING')
    """).param("id", id).query { rs, _ -> row(rs) }.optional().orElse(null)

    private fun find(unitId: UUID, id: UUID, lock: Boolean = false): TelecareRecord {
        val clause = if (lock) "FOR UPDATE" else ""
        return jdbc.sql("SELECT * FROM teleconsultation WHERE id = :id AND unit_id = :unit $clause")
            .param("id", id).param("unit", unitId).query { rs, _ -> row(rs) }.optional().orElse(null) ?: missing()
    }

    private fun row(rs: ResultSet) = TelecareRecord(
        rs.getObject("unit_id", UUID::class.java),
        rs.getObject("patient_id", UUID::class.java),
        rs.getObject("physician_id", UUID::class.java),
        rs.getString("room_sid"),
        Teleconsultation(rs.getObject("id", UUID::class.java),
            TeleconsultationStatus.valueOf(rs.getString("status")),
            rs.getObject("requested_at", OffsetDateTime::class.java),
            rs.getObject("finished_at", OffsetDateTime::class.java),
            rs.getObject("encounter_id", UUID::class.java))
    )
}

data class TelecareRecord(
    val unitId: UUID,
    val patientId: UUID,
    val physicianId: UUID?,
    val roomSid: String?,
    val view: Teleconsultation
) {
    val id get() = view.id
    val status get() = view.status
    fun patientView() = view.copy(encounterId = null)
}
