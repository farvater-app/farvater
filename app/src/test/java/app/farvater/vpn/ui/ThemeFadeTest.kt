package app.farvater.vpn.ui

import android.app.Application
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.farvater.vpn.data.Accent
import app.farvater.vpn.data.UiStyle
import app.farvater.vpn.ui.theme.FarvaterTheme
import app.farvater.vpn.ui.theme.Ios
import app.farvater.vpn.ui.theme.IosDark
import app.farvater.vpn.ui.theme.IosLight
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
            FarvaterTheme(darkTheme = false, style = UiStyle.IOS, accent = app.farvater.vpn.data.Accent.FOREST,
                font = app.farvater.vpn.data.AppFont.SERIF) {
                iosColor = Ios.colors.tint
                materialColor = androidx.compose.material3.MaterialTheme.colorScheme.primary
                iosFont = app.farvater.vpn.ui.theme.IosType.body.fontFamily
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
    fun sameBrightnessAccentColorsFade() {
        var accent by mutableStateOf(Accent.THEME)
        var tint = Color.Unspecified
        val destination = Color(0xFF006545)
        rule.mainClock.autoAdvance = false
        rule.setContent {
            FarvaterTheme(darkTheme = false, style = UiStyle.IOS, accent = accent) {
                val color = Ios.colors.tint
                SideEffect { tint = color }
            }
        }
        rule.mainClock.advanceTimeByFrame()
        rule.runOnIdle { assertEquals(IosLight.tint, tint) }
        rule.runOnIdle {
            accent = Accent.FOREST
            Snapshot.sendApplyNotifications()
        }
        rule.mainClock.advanceTimeBy(112)
        rule.runOnIdle {
            assertNotEquals(IosLight.tint, tint)
            assertNotEquals(destination, tint)
        }
        rule.mainClock.advanceTimeBy(400)
        rule.runOnIdle { assertEquals(destination, tint) }
    }
}
