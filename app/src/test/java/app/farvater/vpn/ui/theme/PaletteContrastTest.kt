package app.farvater.vpn.ui.theme

import android.app.Application
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import app.farvater.vpn.data.Palette
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class PaletteContrastTest {
    private fun contrast(a: Color, b: Color): Float {
        val la = a.luminance()
        val lb = b.luminance()
        return (maxOf(la, lb) + 0.05f) / (minOf(la, lb) + 0.05f)
    }

    private fun assertAa(label: String, foreground: Color, background: Color) {
        val ratio = contrast(foreground, background)
        assertTrue("$label contrast=$ratio", ratio >= 4.5f)
    }

    @Test fun darkPaletteTintsMeetAaOnBlack() {
        val background = Color(0xFF000000)
        listOf(Palette.OCEAN, Palette.FOREST, Palette.BERRY, Palette.MIDNIGHT).forEach { palette ->
            assertAa("$palette tint/dark", paletteTint(palette, true)!!, background)
            assertAa("$palette green/dark", paletteGreen(palette, true)!!, background)
        }
    }

    @Test fun lightPaletteTintsMeetAaOnWhite() {
        val background = Color(0xFFFFFFFF)
        listOf(Palette.OCEAN, Palette.FOREST, Palette.BERRY, Palette.MIDNIGHT).forEach { palette ->
            assertAa("$palette tint/light", paletteTint(palette, false)!!, background)
            assertAa("$palette green/light", paletteGreen(palette, false)!!, background)
        }
    }

    @Test fun paletteTintsMeetAaOnAmoledSurfaces() {
        val surfaces = listOf(
            PaletteTokens.AmoledBlack,
            PaletteTokens.AmoledSurface,
            PaletteTokens.AmoledRaised,
            PaletteTokens.AmoledFill,
        )
        listOf(Palette.OCEAN, Palette.FOREST, Palette.BERRY, Palette.MIDNIGHT).forEach { palette ->
            val tint = paletteTint(palette, true)!!
            val green = paletteGreen(palette, true)!!
            surfaces.forEachIndexed { index, surface ->
                assertAa("$palette tint/amoled$index", tint, surface)
                assertAa("$palette green/amoled$index", green, surface)
            }
        }
    }

    @Test fun themePaletteKeepsExistingBehavior() {
        assertTrue(paletteTint(Palette.THEME, true) == null)
        assertTrue(paletteTint(Palette.THEME, false) == null)
        assertTrue(paletteGreen(Palette.THEME, true) == null)
        assertTrue(paletteGreen(Palette.THEME, false) == null)
    }
}
