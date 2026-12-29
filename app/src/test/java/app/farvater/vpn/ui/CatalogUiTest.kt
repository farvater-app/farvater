package app.farvater.vpn.ui

import android.app.Application
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import app.farvater.vpn.data.AppSettings
import app.farvater.vpn.ui.screens.SourcesScreen
import app.farvater.vpn.ui.theme.FarvaterTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "ru-w393dp-h852dp", application = Application::class)
class CatalogUiTest {
    @get:Rule val rule = createComposeRule()

    @Test fun refreshErrorIsVisibleEvenOutsideTheCurrentMode() {
        val source = SourceUi("public", "Example", "Author", "", "https://example.test/", description = "",
            community = true, enabled = true, nodeCount = 0, updatedAt = 0, error = "HTTP 429",
            loading = false, inMode = false)
        rule.setContent { FarvaterTheme(dynamicColor = false) {
            SourcesScreen(UiState(settings = AppSettings(communityEnabled = true), sources = listOf(source)), {}, { _, _ -> }, {}, {}, {}, {})
        } }
        rule.onNode(hasScrollToIndexAction()).performScrollToNode(hasText("HTTP 429", substring = true))
        rule.onNodeWithText("HTTP 429", substring = true).assertIsDisplayed()
    }

    @Test fun failedCatalogueOffersOwnSubscription() {
        val source = SourceUi("public", "Example", "Author", "", "https://example.test/", description = "",
            community = true, enabled = true, nodeCount = 0, updatedAt = 0,
            error = "Unavailable", loading = false, networkUnavailable = true)
        rule.setContent { FarvaterTheme(dynamicColor = false) {
            SourcesScreen(UiState(settings = AppSettings(communityEnabled = true), sources = listOf(source)), {}, { _, _ -> }, {}, {}, {}, {})
        } }
        rule.onNodeWithText("Каталог рассчитан на Россию").performClick()
        rule.onNodeWithText("Вставьте ссылку, которую дал ваш провайдер или автор подписки.").assertExists()
    }

    @Test
    @Config(qualifiers = "en-w393dp-h852dp")
    fun englishExplainsCatalogueEvenBeforeFirstDownload() {
        rule.setContent { FarvaterTheme(dynamicColor = false) { SourcesScreen(UiState(), {}, { _, _ -> }, {}, {}, {}, {}) } }
        rule.onNodeWithText("This catalogue is intended for Russia").assertExists()
    }
}
