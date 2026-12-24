package app.farvater.vpn.ui.theme

import android.app.Application
import androidx.compose.material3.Text
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.test.junit4.createComposeRule
import app.farvater.vpn.data.UiStyle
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
        rule.setContent {
            ZefyTheme(darkTheme = dark.value, style = style.value, dynamicColor = false) {
                val colors = Ios.colors
                SideEffect { observed = colors }
                Text("Тема")
            }
        }
        for (ui in listOf(UiStyle.IOS, UiStyle.CONTOUR)) {
            rule.runOnIdle { style.value = ui; dark.value = false }
            rule.waitForIdle()
            rule.mainClock.autoAdvance = false
            rule.runOnIdle { dark.value = true }
            rule.mainClock.advanceTimeByFrame()
            rule.runOnIdle {
                assertTrue("$ui should switch directly to dark colors", observed.dark)
                assertTrue("$ui primary text", contrast(observed.label, observed.background) >= 4.5f)
            }
            rule.mainClock.autoAdvance = true
        }
    }
}
