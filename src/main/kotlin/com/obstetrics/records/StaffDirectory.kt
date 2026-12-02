package com.obstetrics.records

import org.springframework.boot.ApplicationRunner
import org.springframework.boot.context.properties.ConfigurationProperties
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.http.HttpStatus
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import org.springframework.web.server.ResponseStatusException
import java.util.Locale
import java.util.UUID

internal fun forbidden(): Nothing = throw ResponseStatusException(HttpStatus.FORBIDDEN)
internal fun missing(): Nothing = throw ResponseStatusException(HttpStatus.NOT_FOUND)
internal fun conflict(): Nothing = throw ResponseStatusException(HttpStatus.CONFLICT)

@Service
class StaffDirectory(private val jdbc: JdbcClient) {
    fun session(subject: String): SessionResponse {
        val actor = identity(subject)
        val units = jdbc.sql("""
            SELECT u.id, u.name, m.role,
                   (m.role = 'CLINICIAN' AND p.council = 'CRM' AND p.registration IS NOT NULL) AS telecare
            FROM care_unit u JOIN unit_membership m ON m.unit_id = u.id
            JOIN professional p ON p.id = m.professional_id
            WHERE m.professional_id = :actor AND m.active ORDER BY u.name, u.id
        """).param("actor", actor.id).query { rs, _ ->
            UnitAccess(rs.getObject("id", UUID::class.java), rs.getString("name"),
                UnitRole.valueOf(rs.getString("role")), rs.getBoolean("telecare"))
        }.list()
        return SessionResponse(actor, units)
    }

    fun requireClinician(subject: String) {
        if (session(subject).units.none { it.role == UnitRole.CLINICIAN }) forbidden()
    }

    internal fun requireRole(subject: String, unitId: UUID, vararg roles: UnitRole): StaffIdentity {
        val actor = identity(subject)
        val membership = jdbc.sql("""
            SELECT role FROM unit_membership WHERE unit_id = :unit AND professional_id = :actor AND active
        """).param("unit", unitId).param("actor", actor.id).query(String::class.java).optional().orElse(null)
        if (roles.none { it.name == membership }) forbidden()
        return actor
    }

    private fun identity(subject: String): StaffIdentity = jdbc.sql("""
        SELECT id, display_name FROM professional WHERE identity_subject = :subject AND active
    """).param("subject", subject).query { rs, _ ->
        StaffIdentity(rs.getObject("id", UUID::class.java), rs.getString("display_name"))
    }.optional().orElse(null) ?: forbidden()

    @Transactional
    fun create(subject: String, unitId: UUID, request: CreateProfessional): Professional {
        val actor = requireRole(subject, unitId, UnitRole.ADMIN)
        val identifiers = listOf(request.council, request.registration, request.registrationRegion)
        require(identifiers.all { it == null } || identifiers.all { !it.isNullOrBlank() })
        require(request.registrationRegion == null || request.registrationRegion.matches(Regex("[A-Za-z]{2}")))
        val id = UUID.randomUUID()
        val created = jdbc.sql("""
            INSERT INTO professional (id, identity_subject, display_name, council, registration, registration_region, active)
            VALUES (:id, :subject, :name, :council, :registration, :region, true) ON CONFLICT DO NOTHING
        """).param("id", id).param("subject", request.identitySubject).param("name", request.displayName.trim())
            .param("council", request.council?.trim()?.uppercase(Locale.ROOT))
            .param("registration", request.registration?.trim()?.uppercase(Locale.ROOT))
            .param("region", request.registrationRegion?.uppercase(Locale.ROOT)).update()
        if (created != 1) conflict()
        jdbc.sql("""
            INSERT INTO unit_membership (unit_id, professional_id, role) VALUES (:unit, :id, 'CLINICIAN')
        """).param("unit", unitId).param("id", id).update()
        audit(unitId, actor.id, "PROFESSIONAL_CREATED", id)
        return professionals(unitId, id, 1, 0).single()
    }

    @Transactional
    fun list(subject: String, unitId: UUID, limit: Int, offset: Int): List<Professional> {
        val actor = requireRole(subject, unitId, UnitRole.ADMIN)
        audit(unitId, actor.id, "PROFESSIONALS_LISTED", null)
        return professionals(unitId, null, limit, offset)
    }

    @Transactional
    fun updateMembership(subject: String, unitId: UUID, id: UUID, request: UpdateMembership): Professional {
        val actor = requireRole(subject, unitId, UnitRole.ADMIN)
        if (actor.id == id) conflict()
        val professional = professionals(unitId, id, 1, 0).singleOrNull() ?: missing()
        if (request.active && request.role == UnitRole.CLINICIAN && professional.registration == null) conflict()
        jdbc.sql("""
            UPDATE unit_membership SET role = :role, active = :active WHERE unit_id = :unit AND professional_id = :id
        """).param("role", request.role.name).param("active", request.active)
            .param("unit", unitId).param("id", id).update()
        audit(unitId, actor.id, "MEMBERSHIP_UPDATED", id)
        return professionals(unitId, id, 1, 0).single()
    }

    private fun professionals(unitId: UUID, id: UUID?, limit: Int, offset: Int): List<Professional> {
        val filter = if (id == null) "" else "AND p.id = :id"
        val query = jdbc.sql("""
            SELECT p.id, p.display_name, p.council, p.registration, p.registration_region, m.role,
                   (m.active AND p.active) AS active
            FROM professional p JOIN unit_membership m ON m.professional_id = p.id
            WHERE m.unit_id = :unit $filter ORDER BY p.display_name, p.id LIMIT :limit OFFSET :offset
        """).param("unit", unitId).param("limit", limit).param("offset", offset)
        if (id != null) query.param("id", id)
        return query.query { rs, _ ->
            Professional(rs.getObject("id", UUID::class.java), rs.getString("display_name"),
                rs.getString("council"), rs.getString("registration"), rs.getString("registration_region"),
                UnitRole.valueOf(rs.getString("role")), rs.getBoolean("active"))
        }.list()
    }

    internal fun audit(unitId: UUID, actor: UUID, action: String, entity: UUID?) {
        jdbc.sql("""
            INSERT INTO access_audit (unit_id, actor_id, action, entity_id) VALUES (:unit, :actor, :action, :entity)
        """).param("unit", unitId).param("actor", actor).param("action", action)
            .param("entity", entity, java.sql.Types.OTHER).update()
    }

    @Transactional
    fun bootstrap(properties: BootstrapProperties) {
        if (properties.adminSubject.isBlank()) return
        val unit = properties.unitId
        val created = jdbc.sql("INSERT INTO care_unit (id, name) VALUES (:id, :name) ON CONFLICT DO NOTHING")
            .param("id", unit).param("name", properties.unitName).update()
        if (created == 0) return
        val id = UUID.randomUUID()
        jdbc.sql("""
            INSERT INTO professional (id, identity_subject, display_name, active)
            VALUES (:id, :subject, 'Administrador inicial', true)
        """).param("id", id).param("subject", properties.adminSubject).update()
        jdbc.sql("""
            INSERT INTO unit_membership (unit_id, professional_id, role, active) VALUES (:unit, :id, 'ADMIN', true)
        """).param("unit", unit).param("id", id).update()
        audit(unit, id, "UNIT_BOOTSTRAPPED", unit)
    }
}

@ConfigurationProperties("app.bootstrap")
data class BootstrapProperties(val adminSubject: String, val unitId: UUID, val unitName: String)

@Configuration(proxyBeanMethods = false)
class RecordsBootstrap {
    @Bean
    fun bootstrapRecords(staff: StaffDirectory, properties: BootstrapProperties) =
        ApplicationRunner { staff.bootstrap(properties) }
}
