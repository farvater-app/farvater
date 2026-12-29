package app.farvater.vpn.ui

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.farvater.vpn.core.parser.LinkParser
import app.farvater.vpn.data.Prefs
import app.farvater.vpn.data.UiStyle
import app.farvater.vpn.engine.TestMethod
import app.farvater.vpn.engine.TestResult
import app.farvater.vpn.ui.screens.ServersScreen
import app.farvater.vpn.ui.theme.FarvaterTheme
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [35], qualifiers = "ru-w393dp-h852dp", application = Application::class)
class FavoritesTest {
    @get:Rule val rule = createComposeRule()

    private val first = LinkParser.parse("trojan://test@example.com:443#Первый")!!
    private val second = LinkParser.parse("trojan://test@example.org:443#Второй")!!

    @Test fun starDoesNotConnectAndFilterShowsOnlyFavorites() {
        var selected = 0
        rule.setContent {
            var settings by remember { mutableStateOf(app.farvater.vpn.data.AppSettings()) }
            FarvaterTheme(style = UiStyle.IOS) {
                ServersScreen(
                    state = UiState(settings = settings, nodes = listOf(first, second)),
                    onSelect = { selected++ }, onTestAll = {}, onCancelTest = {}, onDeleteManual = {}, onCopied = {},
                    onToggleFavorite = { id -> settings = settings.copy(favoriteNodeIds = settings.favoriteNodeIds + id) },
                )
            }
        }
        rule.onNodeWithContentDescription("В избранное: Первый").performClick()
        rule.onNodeWithContentDescription("Убрать из избранного: Первый").assertIsOn()
        rule.onNodeWithText("Избранные").performClick().assertIsOn()
        rule.onNodeWithText("Первый").assertIsDisplayed()
        rule.onNodeWithText("Второй").assertDoesNotExist()
        assertEquals(0, selected)
    }

    @Test fun bestBadgeFollowsSearchResultsWhenChecksFinish() {
        val results = mutableStateOf(mapOf(first.id to TestResult(first.id, 10, TestMethod.REAL)))
        rule.setContent {
            FarvaterTheme(style = UiStyle.IOS) {
                ServersScreen(
                    state = UiState(nodes = listOf(first, second), results = results.value),
                    onSelect = {}, onTestAll = {}, onCancelTest = {}, onDeleteManual = {}, onCopied = {},
                )
            }
        }
        rule.onNode(hasSetTextAction()).performTextInput("Второй")
        rule.onNodeWithText("Первый").assertDoesNotExist()
        rule.onNodeWithText("Лучший").assertDoesNotExist()
        rule.runOnIdle { results.value = results.value + (second.id to TestResult(second.id, 100, TestMethod.REAL)) }
        rule.onNodeWithText("Лучший").assertIsDisplayed()
    }

    @Test fun favoritesSurviveRestartAndSubscriptionRename() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        context.getSharedPreferences("farvater", 0).edit().clear().commit()
        val prefs = Prefs(context)
        assertTrue(prefs.settings.favoriteNodeIds.isEmpty())
        prefs.settings = prefs.settings.copy(favoriteNodeIds = setOf(first.id))
        val renamed = LinkParser.parse("trojan://test@example.com:443#Новое имя")!!
        assertEquals(first.id, renamed.id)
        assertTrue(renamed.id in Prefs(context).settings.favoriteNodeIds)
    }
}
