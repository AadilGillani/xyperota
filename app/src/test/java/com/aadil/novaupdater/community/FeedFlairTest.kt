package com.aadil.novaupdater.community

import org.junit.Assert.*
import org.junit.Test

class FeedFlairTest {
    @Test fun nullMeansAllFlairs() = assertNull(flairFilter(null))
    @Test fun everyDeclaredFlairIsPreserved() {
        assertTrue(FLAIRS.isNotEmpty())
        FLAIRS.forEach { assertEquals(it, flairFilter(it)) }
    }
    @Test fun unsupportedTagCannotBecomeQuerySyntax() {
        assertTrue(runCatching { flairFilter("x&or=(id.gt.0)") }.isFailure)
    }
    @Test fun blankIsNotWildcard() {
        assertTrue(runCatching { flairFilter("") }.isFailure)
    }
}
