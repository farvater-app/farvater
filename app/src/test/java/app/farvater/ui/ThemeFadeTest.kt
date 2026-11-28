package app.zefy.ui

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.zefy.data.UiStyle
import app.zefy.ui.theme.FarvaterTheme
import app.zefy.ui.theme.Ios
import app.zefy.ui.theme.IosDark
import app.zefy.ui.theme.IosLight
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [35], application = Application::class, qualifiers = "ru")
class ThemeFadeTest {
    @get:Rule val rule = createComposeRule()

    @Test fun lightOrangeActionTextUsesAReadableColorOnBothSurfaces() {
        assertEquals(IosLight.label, IosLight.accentTextOn(IosLight.cell))
        assertEquals(IosLight.label, IosLight.accentTextOn(IosLight.fill))
        assertEquals(IosDark.tint, IosDark.accentTextOn(IosDark.cell))
    }

    @Test fun customAccentAndFontReachBothIosAndMaterialControls() {
        var iosColor = Color.Unspecified
        var materialColor = Color.Unspecified
        var iosFont: androidx.compose.ui.text.font.FontFamily? = null
        var materialFont: androidx.compose.ui.text.font.FontFamily? = null
        rule.setContent {
            FarvaterTheme(darkTheme = false, style = UiStyle.IOS, accent = app.zefy.data.Accent.FOREST,
                font = app.zefy.data.AppFont.SERIF) {
                iosColor = Ios.colors.tint
                materialColor = androidx.compose.material3.MaterialTheme.colorScheme.primary
                iosFont = app.zefy.ui.theme.IosType.body.fontFamily
                materialFont = androidx.compose.material3.MaterialTheme.typography.bodyLarge.fontFamily
            }
        }
        rule.runOnIdle {
            assertNotEquals(IosLight.tint, iosColor)
            assertEquals(iosColor, materialColor)
            assertEquals(androidx.compose.ui.text.font.FontFamily.Serif, iosFont)
            assertEquals(iosFont, materialFont)
        }
    }

    @Test
    fun colorsFadeBetweenThemes() {
        var dark by mutableStateOf(false)
        var background = Color.Unspecified
        rule.mainClock.autoAdvance = false
        rule.setContent {
            FarvaterTheme(darkTheme = dark, style = UiStyle.IOS) { background = Ios.colors.background }
        }
        rule.mainClock.advanceTimeByFrame()
        assertEquals(IosLight.background, background)

        dark = true
        Snapshot.sendApplyNotifications()
        rule.mainClock.advanceTimeBy(170)
        assertNotEquals(IosLight.background, background)
        assertNotEquals(IosDark.background, background)

        rule.mainClock.advanceTimeBy(400)
        assertEquals(IosDark.background, background)
    }
}
