package com.aadil.novaupdater.community

import org.junit.Assert.*
import org.junit.Test

class DraftTemplateTest {
    @Test fun fourUsableEditableTemplates() {
        assertEquals(4, DraftTemplate.entries.size)
        DraftTemplate.entries.forEach { assertFalse(it.addTo("").isNullOrBlank()) }
    }
    @Test fun preservesExistingUserText() = assertTrue(DraftTemplate.BUG.addTo("My own notes")!!.startsWith("My own notes\n\n"))
    @Test fun doesNotTruncateExistingText() = assertNull(DraftTemplate.GUIDE.addTo("a".repeat(10_000)))
    @Test fun deviceFieldsRemainOptional() {
        assertTrue(DraftTemplate.UPDATE.text.contains("(optional)"))
        assertFalse(DraftTemplate.BUG.text.contains("IMEI"))
    }
}
