package app.farvater.vpn.ui

import android.app.Application
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import app.farvater.vpn.core.parser.LinkParser
import app.farvater.vpn.data.*
import app.farvater.vpn.ui.screens.ServiceSettings
import app.farvater.vpn.ui.screens.ServersScreen
import app.farvater.vpn.ui.theme.FarvaterTheme
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "ru-w393dp-h852dp", application = Application::class)
class ServiceUiTest {
    @get:Rule val rule = createComposeRule()

    @Test
    fun groupEditorPresentsBuiltInsFirstAndOptimizationAboveIntervals() {
        rule.setContent { FarvaterTheme(dynamicColor = false) {
            app.farvater.vpn.ui.screens.GalsSettingsPage(AppSettings(), emptyList()) {}
        } }
        rule.onNodeWithText("Добавить").performClick()
        fun order(first: String, second: String) {
            val matches = rule.onAllNodes(hasText(first) or hasText(second)).fetchSemanticsNodes()
            assertEquals(2, matches.size)
            assertEquals(first, matches.first().config[androidx.compose.ui.semantics.SemanticsProperties.Text].first().text)
        }
        order("TikTok", "Свой адрес")
        order("Искать лучший узел во время работы VPN", "30 с")
    }

    @Test
    fun untestedServiceFilterExplainsHowToGetResults() {
        val node = LinkParser.parse("vless://test@untested.example.test:443?security=tls#Untested")!!
        val target = ServiceChecks.builtIn.first { it.kind == ServiceKind.YOUTUBE }
        val state = mutableStateOf(UiState(nodes = listOf(node), settings = AppSettings(serviceChecksEnabled = true,
            probeMethod = ProbeMethod.TCP, checkedServices = setOf(ServiceKind.YOUTUBE))))
        var serviceChecks = 0
        var ordinaryChecks = 0
        rule.setContent { FarvaterTheme(dynamicColor = false) {
            ServersScreen(state.value, {}, { ordinaryChecks++ }, {}, {}, {}, onTestForServices = { serviceChecks++ })
        } }
        rule.onNodeWithText("Подходит для…").performClick()
        rule.onNodeWithText("YouTube").performClick()
        rule.onNodeWithText("Нет результатов проверки").assertExists()
        rule.onNodeWithText("Ничего не нашлось").assertDoesNotExist()
        rule.onNodeWithText("Проверить все узлы").performScrollTo().performClick()
        assertEquals(1, serviceChecks)
        assertEquals(0, ordinaryChecks)
        rule.runOnIdle {
            state.value = state.value.copy(serviceChecks = mapOf(ServiceChecks.key("ANY", node.id, target) to
                ServiceCheck(ServiceVerdict.RESPONDED, ServiceReason.PAGE, System.currentTimeMillis() - ServiceChecks.TTL_MS)))
        }
        rule.onNodeWithText("Нет результатов проверки").assertExists()
        rule.runOnIdle {
            state.value = state.value.copy(serviceChecks = mapOf(ServiceChecks.key("ANY", node.id, target) to
                ServiceCheck(ServiceVerdict.RESPONDED, ServiceReason.PAGE, System.currentTimeMillis())))
        }
        rule.onNodeWithText("Нет результатов проверки").assertDoesNotExist()
        rule.onNodeWithText("Untested").assertExists()
    }

    @Test
    fun servicesAreOptInAndCustomUrlRejectsLocalAddresses() {
        val settings = mutableStateOf(AppSettings())
        rule.setContent { FarvaterTheme(dynamicColor = false) { ServiceSettings(settings.value) { settings.value = it(settings.value) } } }
        rule.onNodeWithText("ChatGPT").assertDoesNotExist()
        rule.onNodeWithText("Проверять страницы сервисов").performClick()
        assertTrue(settings.value.serviceChecksEnabled)
        rule.onNodeWithText("ChatGPT").performClick()
        assertEquals(setOf(ServiceKind.TELEGRAM, ServiceKind.CHATGPT), settings.value.checkedServices)
        rule.onNodeWithText("Добавить или изменить адрес").performClick()
        rule.onAllNodes(hasSetTextAction())[0].performTextInput("https://router.lan/")
        rule.onNodeWithText("Сохранить").performClick()
        rule.onNodeWithText("Проверьте HTTPS-адрес", substring = true).assertExists()
        assertEquals("", settings.value.serviceCustomUrl)
        rule.onNode(hasSetTextAction() and hasText("https://router.lan/")).performTextReplacement("https://service.example.test/status")
        rule.onNodeWithText("Сохранить").performClick()
        assertEquals("https://service.example.test/status", settings.value.serviceCustomUrl)
        assertTrue(ServiceKind.CUSTOM in settings.value.checkedServices)
    }

    @Test
    fun deletingCustomAddressPreservesOtherServicesAndSurvivesReload() {
        val app = androidx.test.core.app.ApplicationProvider.getApplicationContext<Application>()
        val prefs = Prefs(app)
        prefs.settings = AppSettings(serviceChecksEnabled = true,
            serviceCustomUrl = "https://service.example.test/status", serviceExpectedCode = 204,
            checkedServices = setOf(ServiceKind.CUSTOM, ServiceKind.YOUTUBE))
        val settings = mutableStateOf(prefs.settings)
        rule.setContent { FarvaterTheme(dynamicColor = false) {
            ServiceSettings(settings.value) { update ->
                prefs.settings = update(settings.value)
                settings.value = prefs.settings
            }
        } }
        rule.onNodeWithText("Добавить или изменить адрес").performClick()
        rule.onNodeWithText("Удалить").performClick()
        val restored = Prefs(app).settings
        assertEquals("", restored.serviceCustomUrl)
        assertEquals(200, restored.serviceExpectedCode)
        assertEquals(setOf(ServiceKind.YOUTUBE), restored.checkedServices)
        assertEquals(listOf(ServiceKind.YOUTUBE), ServiceChecks.targets(restored).map { it.kind })
        rule.onNodeWithText("Добавить или изменить адрес").performClick()
        rule.onNode(hasSetTextAction() and hasContentDescription("HTTPS-адрес")).assertTextContains("")
        rule.onNodeWithText("Удалить").assertDoesNotExist()
    }

    @Test
    fun filledCustomFieldsKeepAccessibleNames() {
        rule.setContent { FarvaterTheme(dynamicColor = false) {
            ServiceSettings(AppSettings(serviceChecksEnabled = true, serviceCustomUrl = "https://service.example.test/status")) {}
        } }
        rule.onNodeWithText("Добавить или изменить адрес").performClick()
        rule.onNode(hasSetTextAction() and hasContentDescription("HTTPS-адрес")).assertTextContains("https://service.example.test/status")
        rule.onNode(hasSetTextAction() and hasContentDescription("Код ответа: 200–599")).assertTextContains("200")
    }

    @Test
    fun customAddressWithoutSchemeAndChangedStatusSurviveReopeningAndPrefsReload() {
        val app = androidx.test.core.app.ApplicationProvider.getApplicationContext<Application>()
        val prefs = Prefs(app)
        prefs.settings = AppSettings(serviceChecksEnabled = true)
        val settings = mutableStateOf(prefs.settings)
        rule.setContent { FarvaterTheme(dynamicColor = false) {
            ServiceSettings(settings.value) { update ->
                prefs.settings = update(settings.value)
                settings.value = prefs.settings
            }
        } }
        rule.onNodeWithText("Добавить или изменить адрес").performClick()
        rule.onNode(hasSetTextAction() and hasContentDescription("HTTPS-адрес"))
            .performTextReplacement("service.example.test/status")
        rule.onNodeWithText("Сохранить").performClick()
        assertEquals("https://service.example.test/status", Prefs(app).settings.serviceCustomUrl)
        assertEquals(200, Prefs(app).settings.serviceExpectedCode)
        val firstKey = ServiceChecks.targets(Prefs(app).settings).single { it.kind == ServiceKind.CUSTOM }.key
        rule.onNodeWithText("Добавить или изменить адрес").performClick()
        rule.onNode(hasSetTextAction() and hasContentDescription("HTTPS-адрес"))
            .assertTextContains("https://service.example.test/status")
        for (status in listOf("199", "600")) {
            rule.onNode(hasSetTextAction() and hasContentDescription("Код ответа: 200–599"))
                .performTextReplacement(status)
            rule.onNodeWithText("Сохранить").performClick()
            rule.onNodeWithText("Проверьте HTTPS-адрес", substring = true).assertExists()
            assertEquals(200, Prefs(app).settings.serviceExpectedCode)
        }
        rule.onNode(hasSetTextAction() and hasContentDescription("Код ответа: 200–599"))
            .performTextReplacement("204")
        rule.onNodeWithText("Сохранить").performClick()
        val restored = Prefs(app).settings
        assertEquals("https://service.example.test/status", restored.serviceCustomUrl)
        assertEquals(204, restored.serviceExpectedCode)
        assertEquals(setOf(ServiceKind.TELEGRAM, ServiceKind.CUSTOM), restored.checkedServices)
        assertNotEquals(firstKey, ServiceChecks.targets(restored).single { it.kind == ServiceKind.CUSTOM }.key)
        rule.onNodeWithText("Добавить или изменить адрес").performClick()
        rule.onNode(hasSetTextAction() and hasContentDescription("Код ответа: 200–599"))
            .assertTextContains("204")
    }

    @Test
    @Config(qualifiers = "fa-w393dp-h852dp")
    fun customDialogKeepsPersianActionsCompleteAtDoubleFontSize() {
        org.robolectric.RuntimeEnvironment.setFontScale(2f)
        try {
            rule.setContent { FarvaterTheme(dynamicColor = false) {
                ServiceSettings(AppSettings(serviceChecksEnabled = true, serviceCustomUrl = "https://service.example.test/status")) {}
            } }
            rule.onNodeWithText("افزودن یا ویرایش نشانی").performClick()
            listOf("ذخیره", "لغو").forEach { label ->
                val layouts = mutableListOf<androidx.compose.ui.text.TextLayoutResult>()
                rule.onNodeWithText(label).assertIsDisplayed().performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.GetTextLayoutResult) { it(layouts) }
                assertFalse(label, layouts.single().hasVisualOverflow)
                assertEquals(label, 1, layouts.single().lineCount)
            }
            rule.onNode(hasSetTextAction() and hasContentDescription("کد پاسخ: ۲۰۰ تا ۵۹۹")).performScrollTo().assertIsDisplayed()
        } finally { org.robolectric.RuntimeEnvironment.setFontScale(1f) }
    }

    @Test
    fun resetClearsSearchAndFavoriteFilterTogether() {
        val nodes = listOf("First", "Second").mapIndexed { index, name ->
            LinkParser.parse("vless://test@reset$index.example.test:443?security=tls#$name")!!
        }
        val state = UiState(nodes = nodes, settings = AppSettings(favoriteNodeIds = setOf(nodes.first().id)))
        rule.setContent { FarvaterTheme(dynamicColor = false) { ServersScreen(state, {}, {}, {}, {}, {}) } }
        rule.onNodeWithText("Избранные").performClick()
        rule.onNode(hasSetTextAction()).performTextInput("No matching node")
        rule.onNodeWithText("Сбросить фильтры списка").performClick()
        rule.onNodeWithText("First").assertExists()
        rule.onNodeWithText("Second").assertExists()
    }

    @Test
    fun emptyFavoritesOffersAllNodes() {
        val node = LinkParser.parse("vless://test@favorites.example.test:443?security=tls#Available")!!
        rule.setContent { FarvaterTheme(dynamicColor = false) {
            ServersScreen(UiState(nodes = listOf(node)), {}, {}, {}, {}, {})
        } }
        rule.onNodeWithText("Избранные").performClick()
        rule.onNodeWithText("Available").assertDoesNotExist()
        rule.onNodeWithText("Сбросить фильтры списка").assertDoesNotExist()
        rule.onNodeWithText("Показать все узлы").performScrollTo().performClick()
        rule.onNodeWithText("Available").assertExists()
    }

    @Test
    fun newlyReceivedResultAppearsBeforeMinuteTimerTicks() {
        val node = LinkParser.parse("vless://test@fresh.example.test:443?security=tls#Fresh")!!
        val target = ServiceChecks.builtIn.first { it.kind == ServiceKind.CHATGPT }
        val state = mutableStateOf(UiState(nodes = listOf(node), settings = AppSettings(serviceChecksEnabled = true,
            checkedServices = setOf(ServiceKind.CHATGPT))))
        rule.setContent { FarvaterTheme(dynamicColor = false) { ServersScreen(state.value, {}, {}, {}, {}, {}) } }
        rule.waitForIdle()
        val clockBefore = rule.mainClock.currentTime
        rule.runOnIdle {
            state.value = state.value.copy(serviceChecks = mapOf(ServiceChecks.key("ANY", node.id, target) to
                ServiceCheck(ServiceVerdict.RESPONDED, ServiceReason.PAGE, System.currentTimeMillis())))
        }
        rule.waitForIdle()
        assertTrue(rule.mainClock.currentTime - clockBefore < 60_000)
        rule.onNodeWithContentDescription("ChatGPT: страница ответила или получен ожидаемый код").assertExists()
    }

    @Test
    fun filterIncludesOnlyFreshPositiveResultsAndBadgesHaveDescriptions() {
        val nodes = listOf("Positive", "Rejected", "Unknown", "Expired").mapIndexed { index, name ->
            LinkParser.parse("vless://test@node$index.example.test:443?security=tls#$name")!!
        }
        val target = ServiceChecks.builtIn.first { it.kind == ServiceKind.CHATGPT }
        val now = System.currentTimeMillis()
        val checks = nodes.mapIndexed { index, node ->
            ServiceChecks.key("ANY", node.id, target) to ServiceCheck(
                listOf(ServiceVerdict.RESPONDED, ServiceVerdict.REJECTED, ServiceVerdict.UNKNOWN, ServiceVerdict.RESPONDED)[index],
                ServiceReason.PAGE, if (index == 3) now - ServiceChecks.TTL_MS else now)
        }.toMap()
        val state = UiState(nodes = nodes, settings = AppSettings(serviceChecksEnabled = true, checkedServices = setOf(ServiceKind.CHATGPT)), serviceChecks = checks)
        rule.setContent { FarvaterTheme(dynamicColor = false) { ServersScreen(state, {}, {}, {}, {}, {}) } }
        rule.onNodeWithContentDescription("ChatGPT: страница ответила или получен ожидаемый код").assertExists()
        rule.onNodeWithText("Подходит для…").performClick()
        rule.onNodeWithText("ChatGPT").performClick()
        rule.onNodeWithText("Positive").assertExists()
        listOf("Rejected", "Unknown", "Expired").forEach { rule.onNodeWithText(it).assertDoesNotExist() }
    }
}
