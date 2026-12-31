package com.aadil.novaupdater.community

import org.junit.Assert.*
import org.junit.Test

class HiddenPostPolicyTest {
    @Test fun accountKeysAreDistinctAndNonRevealing() {
        assertNotEquals(HiddenPostPolicy.key(null), HiddenPostPolicy.key("account-a"))
        assertNotEquals(HiddenPostPolicy.key("account-a"), HiddenPostPolicy.key("account-b"))
        assertFalse(HiddenPostPolicy.key("account-a").contains("account-a"))
    }
    @Test fun hideRestoreOnlyChangesSelectedId() {
        val hidden = HiddenPostPolicy.hide(setOf(1L), 2L)!!
        assertEquals(setOf(1L,2L), hidden)
        assertEquals(setOf(1L), HiddenPostPolicy.restore(hidden, 2L))
        assertNull(HiddenPostPolicy.hide(hidden, -1))
    }
    @Test fun malformedStoredValuesDoNotBecomePostIds() {
        assertEquals(setOf(3L), HiddenPostPolicy.parse(setOf("x", "0", "-99", "3")))
    }
    @Test fun boundedListRemainsReversible() {
        val full = (1L..HiddenPostPolicy.LIMIT.toLong()).toSet()
        assertNull(HiddenPostPolicy.hide(full, 10001L))
        assertEquals(full, HiddenPostPolicy.hide(full, 1))
        assertNotNull(HiddenPostPolicy.hide(HiddenPostPolicy.restore(full, 1), 10001L))
    }
}
