package com.aadil.novaupdater

import androidx.compose.ui.graphics.Color
import com.aadil.novaupdater.ui.*
import org.junit.Assert.*
import org.junit.Test

class XyperBrandTest {
    @Test fun defaultDoesNotOverrideAnExplicitChoice() {
        assertEquals(Accent.XYPER, Accent.fromSetting(null))
        assertEquals(Accent.XYPER, Accent.fromSetting("unknown"))
        for (choice in Accent.entries) assertEquals(choice, Accent.fromSetting(choice.name))
    }

    @Test fun textAndActionsAreReadableInBothLayouts() {
        for (base in listOf(NovaLightPalette, NovaDarkPalette, HyperLightPalette, HyperDarkPalette,
            AmoledPalette, HyperAmoledPalette)) {
            val p = xyperPalette(base, base.bgTop == Color.Black)
            assertEquals(base.light, p.light)
            assertEquals(base.hyper, p.hyper)
            for (bg in listOf(p.bgTop, p.bgBottom, p.card, p.cardHigh) + p.hero) {
                for (text in listOf(p.text, p.textDim, p.textFaint, p.accent, p.accent2))
                    assertTrue("Contrast $text on $bg", textContrast(text, bg) >= 4.5f)
            }
            val ink = accentInk(p.accent, p.accent2)
            for (bg in listOf(p.accent, p.accent2)) assertTrue(textContrast(ink, bg) >= 4.5f)
        }
    }

    @Test fun blackPageAndCardSettingsArePreserved() {
        for (base in listOf(AmoledPalette, HyperAmoledPalette)) {
            val p = xyperPalette(base, true)
            assertEquals(Color.Black, p.bgTop)
            assertEquals(Color.Black, p.bgBottom)
            assertEquals(base.card, p.card)
            assertEquals(base.cardHigh, p.cardHigh)
        }
    }
}
