package com.obstetrics.records

import com.obstetrics.domain.protocol.ItemHistory
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.sql.ResultSet
import java.time.LocalDate
import java.util.UUID

@Service
class PatientRecords(private val jdbc: JdbcClient, private val staff: StaffDirectory) {
    @Transactional
    fun create(subject: String, unitId: UUID, request: WritePatient): Patient {
        val actor = staff.requireRole(subject, unitId, UnitRole.ADMIN, UnitRole.CLINICIAN)
        val id = UUID.randomUUID()
        jdbc.sql("INSERT INTO patient (unit_id, id, full_name, birth_date) VALUES (:unit, :id, :name, :birth)")
            .param("unit", unitId).param("id", id).param("name", request.fullName.trim())
            .param("birth", request.birthDate).update()
        staff.audit(unitId, actor.id, "PATIENT_CREATED", id)
        return find(unitId, id)
    }

    @Transactional
    fun get(subject: String, unitId: UUID, patientId: UUID): Patient {
        val actor = staff.requireRole(subject, unitId, UnitRole.ADMIN, UnitRole.CLINICIAN)
        return find(unitId, patientId).also { staff.audit(unitId, actor.id, "PATIENT_VIEWED", patientId) }
    }

    @Transactional
    fun update(subject: String, unitId: UUID, patientId: UUID, request: WritePatient): Patient {
        val actor = staff.requireRole(subject, unitId, UnitRole.ADMIN, UnitRole.CLINICIAN)
        val changed = jdbc.sql("""
            UPDATE patient SET full_name = :name, birth_date = :birth WHERE unit_id = :unit AND id = :id
        """).param("unit", unitId).param("id", patientId).param("name", request.fullName.trim())
            .param("birth", request.birthDate).update()
        if (changed == 0) missing()
        staff.audit(unitId, actor.id, "PATIENT_UPDATED", patientId)
        return find(unitId, patientId)
    }

    @Transactional
    fun list(subject: String, unitId: UUID, search: String, limit: Int, offset: Int): List<Patient> {
        val actor = staff.requireRole(subject, unitId, UnitRole.ADMIN, UnitRole.CLINICIAN)
        val patients = jdbc.sql("""
            SELECT id, full_name, birth_date FROM patient WHERE unit_id = :unit
              AND strpos(lower(full_name), lower(:search)) > 0
            ORDER BY lower(full_name), id LIMIT :limit OFFSET :offset
        """).param("unit", unitId).param("search", search.trim().take(150))
            .param("limit", limit).param("offset", offset).query { rs, _ -> patient(rs) }.list()
        staff.audit(unitId, actor.id, "PATIENTS_LISTED", null)
        return patients
    }

    @Transactional
    fun updateHistory(subject: String, unitId: UUID, patientId: UUID, cycleId: UUID, itemId: String, status: ItemHistory) {
        val actor = staff.requireRole(subject, unitId, UnitRole.CLINICIAN)
        require(itemId.matches(Regex("[a-z0-9-]{1,80}")))
        find(unitId, patientId)
        jdbc.sql("""
            INSERT INTO prenatal_history (unit_id, patient_id, cycle_id, item_id, status, updated_by)
            VALUES (:unit, :patient, :cycle, :item, :status, :actor)
            ON CONFLICT (unit_id, patient_id, cycle_id, item_id) DO UPDATE
            SET status = EXCLUDED.status, updated_by = EXCLUDED.updated_by, updated_at = now()
        """).param("unit", unitId).param("patient", patientId).param("cycle", cycleId).param("item", itemId)
            .param("status", status.name).param("actor", actor.id).update()
        staff.audit(unitId, actor.id, "PRENATAL_HISTORY_UPDATED", patientId)
    }

    @Transactional
    fun getHistory(subject: String, unitId: UUID, patientId: UUID, cycleId: UUID): Map<String, ItemHistory> {
        val actor = staff.requireRole(subject, unitId, UnitRole.CLINICIAN)
        find(unitId, patientId)
        return history(unitId, patientId, cycleId).also { staff.audit(unitId, actor.id, "PRENATAL_HISTORY_VIEWED", patientId) }
    }

    internal fun history(unitId: UUID, patientId: UUID, cycleId: UUID): Map<String, ItemHistory> = jdbc.sql("""
        SELECT item_id, status FROM prenatal_history
        WHERE unit_id = :unit AND patient_id = :patient AND cycle_id = :cycle ORDER BY item_id
    """).param("unit", unitId).param("patient", patientId).param("cycle", cycleId)
        .query { rs, _ -> rs.getString("item_id") to ItemHistory.valueOf(rs.getString("status")) }.list().toMap()

    internal fun find(unitId: UUID, id: UUID): Patient = jdbc.sql("""
        SELECT id, full_name, birth_date FROM patient WHERE unit_id = :unit AND id = :id
    """).param("unit", unitId).param("id", id).query { rs, _ -> patient(rs) }.optional().orElse(null) ?: missing()

    private fun patient(rs: ResultSet) =
        Patient(rs.getObject("id", UUID::class.java), rs.getString("full_name"), rs.getObject("birth_date", LocalDate::class.java))
}
