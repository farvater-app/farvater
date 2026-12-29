package app.farvater.vpn.ui.theme

import android.app.Application
import androidx.compose.material3.Text
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.test.junit4.createComposeRule
import app.farvater.vpn.data.UiStyle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class)
class ThemeTransitionTest {
    @get:Rule val rule = createComposeRule()

    private fun contrast(a: Color, b: Color): Float =
        (maxOf(a.luminance(), b.luminance()) + 0.05f) / (minOf(a.luminance(), b.luminance()) + 0.05f)

    @Test fun changingBrightnessDoesNotBlendOppositeForegroundAndBackground() {
        val dark = mutableStateOf(false)
        val style = mutableStateOf(UiStyle.IOS)
        var observed = IosLight
        val frames = mutableListOf<IosColors>()
        rule.setContent {
            FarvaterTheme(darkTheme = dark.value, style = style.value, dynamicColor = false) {
                val colors = Ios.colors
                SideEffect { observed = colors; frames += colors }
                Text("Тема")
            }
        }
        for (ui in listOf(UiStyle.IOS, UiStyle.CONTOUR)) {
            rule.runOnIdle { style.value = ui; dark.value = false }
            rule.waitForIdle()
            rule.mainClock.autoAdvance = false
            var light = IosLight
            rule.runOnIdle {
                light = observed
                frames.clear()
                dark.value = true
                Snapshot.sendApplyNotifications()
            }
            repeat(5) { rule.mainClock.advanceTimeByFrame() }
            var early = IosLight
            rule.runOnIdle {
                early = observed
                assertTrue("$ui should switch directly to dark colors", early.dark)
            }
            rule.mainClock.advanceTimeBy(400)
            rule.runOnIdle {
                assertEquals("$ui dark palette must already be final", early, observed)
                assertTrue("$ui must publish a dark palette", frames.any { it.dark })
                for (frame in frames) {
                    assertEquals("$ui must not mix light and dark colors", if (frame.dark) observed else light, frame)
                    assertTrue("$ui primary text", contrast(frame.label, frame.background) >= 4.5f)
                }
            }
            rule.mainClock.autoAdvance = true
        }
    }
}
