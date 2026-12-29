package app.farvater.vpn.ui

import android.app.Application
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import app.farvater.vpn.ui.theme.FarvaterTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "ru-w393dp-h852dp", application = Application::class)
class TabTransitionTest {
    @get:Rule val rule = createComposeRule()

    @Test fun tabsRestoreIndependentStateAfterNavigation() {
        val selected = mutableStateOf(Tab.Home)
        rule.setContent {
            FarvaterTheme {
                TabTransition(selected.value) { current ->
                    var clicks by rememberSaveable { mutableIntStateOf(0) }
                    TextButton(onClick = { clicks++ }) { Text("${current.name}:$clicks") }
                }
            }
        }
        rule.onNodeWithText("Home:0").performClick()
        rule.runOnIdle { selected.value = Tab.Servers }
        rule.onNodeWithText("Servers:0").performClick()
        rule.onNodeWithText("Servers:1").performClick()
        rule.runOnIdle { selected.value = Tab.Home }
        rule.onNodeWithText("Home:1").assertIsDisplayed()
        rule.runOnIdle { selected.value = Tab.Servers }
        rule.onNodeWithText("Servers:2").assertIsDisplayed()
    }

    @Test fun reducedMotionStillRestoresTheSelectedTab() {
        val selected = mutableStateOf(Tab.Home)
        rule.setContent {
            FarvaterTheme {
                TabTransition(selected.value, reducedMotion = true) { current ->
                    var clicks by rememberSaveable { mutableIntStateOf(0) }
                    TextButton(onClick = { clicks++ }) { Text("${current.name}:$clicks") }
                }
            }
        }
        rule.onNodeWithText("Home:0").performClick()
        rule.runOnIdle { selected.value = Tab.Settings }
        rule.onNodeWithText("Settings:0").assertIsDisplayed()
        rule.runOnIdle { selected.value = Tab.Home }
        rule.onNodeWithText("Home:1").assertIsDisplayed()
    }
}
