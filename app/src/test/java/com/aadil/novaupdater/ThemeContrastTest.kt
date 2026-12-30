package com.aadil.novaupdater

import androidx.compose.ui.graphics.Color
import com.aadil.novaupdater.ui.*
import org.junit.Assert.*
import org.junit.Test

class ThemeContrastTest {
    @Test fun fixedPalettesHaveReadableNeutralTokens() {
        val palettes = listOf(NovaDarkPalette, NovaLightPalette, AmoledPalette,
            HyperLightPalette, HyperDarkPalette, HyperAmoledPalette)
        for (palette in palettes) {
            val surfaces = listOf(palette.bgTop, palette.bgBottom, palette.card, palette.cardHigh)
            for (foreground in listOf(palette.text, palette.textDim, palette.textFaint)) {
                val effective = readableText(foreground, surfaces)
                assertTrue(surfaces.all { textContrast(effective, it) >= 4.5f })
            }
        }
    }

    @Test fun lowContrastDarkLabelFallsBackToWhite() {
        val old = Color(0xFF5E5E5E)
        assertTrue(textContrast(old, Color(0xFF1E1E1E)) < 4.5f)
        assertEquals(Color.White, readableText(old, listOf(Color(0xFF1E1E1E))))
    }

    @Test fun lightButtonUsesDarkForegroundWhenNeeded() {
        assertEquals(Color.Black, readableText(Color.White, listOf(Color(0xFFFFB648))))
    }
}
