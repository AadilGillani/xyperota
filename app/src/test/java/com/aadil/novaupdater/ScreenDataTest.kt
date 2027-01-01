package com.aadil.novaupdater

import com.aadil.novaupdater.ui.capacityHighlight
import org.junit.Assert.*
import org.junit.Test

class ScreenDataTest {
    @Test fun modelCapacityHasPriority() {
        assertEquals("5030 mAh", capacityHighlight(5030, "4800 mAh (device)", 70)?.second)
        assertEquals("5000 mAh", capacityHighlight(5000, null, null)?.second)
    }
    @Test fun liveChargeIsNeverPresentedAsDesignOrHealth() {
        assertEquals("Charge now" to "40%", capacityHighlight(null, "Not reported", 40))
        assertEquals("Design capacity" to "5100 mAh", capacityHighlight(null, "5100 mAh (device)", 40))
        assertNull(capacityHighlight(null, "Not reported", null))
        assertNull(capacityHighlight(null, "Unknown", -1))
    }
}
