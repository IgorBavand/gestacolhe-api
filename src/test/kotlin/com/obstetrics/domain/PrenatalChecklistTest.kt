package com.obstetrics.domain

import com.obstetrics.domain.protocol.*
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class PrenatalChecklistTest {
    private val item = ProtocolItem("vsr", "VSR", ChecklistCategory.IMMUNIZATION,
        "A partir de 28 semanas", "Dose por gestação", "Revisar histórico", "referência de teste", 28)
    private val checklist = PrenatalChecklist(PrenatalProtocol("teste", listOf(item)))

    @Test
    fun `distinguishes unknown history from confirmed pending items`() {
        assertEquals(ChecklistStatus.UNKNOWN_HISTORY, checklist.generate(setOf(28), null, emptyMap()).single().situation)
        assertEquals(ChecklistStatus.CONFIRMED_PENDING,
            checklist.generate(setOf(28), null, mapOf("vsr" to ItemHistory.NOT_COMPLETED)).single().situation)
    }

    @Test
    fun `requires both dating estimates to match the recommendation window`() {
        assertEquals(emptyList<ChecklistItem>(), checklist.generate(setOf(27, 28), null, emptyMap()))
        assertEquals(1, checklist.generate(setOf(28, 29), null, emptyMap()).size)
    }
}
