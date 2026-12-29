package app.farvater.vpn.ui

import androidx.compose.ui.test.click
import androidx.compose.ui.test.onNodeWithContentDescription
import android.provider.Settings
import org.junit.After
import android.app.Application
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.ApplicationInfo
import android.content.pm.ResolveInfo
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performScrollToKey
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.farvater.vpn.core.model.NetMode
import app.farvater.vpn.core.model.NetModeChoice
import app.farvater.vpn.core.model.Protocol
import app.farvater.vpn.core.model.ProxyNode
import app.farvater.vpn.core.model.SourceMode
import app.farvater.vpn.core.parser.Usage
import app.farvater.vpn.data.AppSettings
import app.farvater.vpn.data.Prefs
import app.farvater.vpn.data.ProbeMethod
import app.farvater.vpn.engine.NetworkAssessment
import app.farvater.vpn.engine.RouteState
import app.farvater.vpn.data.UiStyle
import app.farvater.vpn.engine.TestMethod
import app.farvater.vpn.engine.TestResult
import app.farvater.vpn.ui.ios.AlertAction
import app.farvater.vpn.ui.ios.AlertRole
import app.farvater.vpn.ui.ios.IosAlert
import app.farvater.vpn.ui.screens.HomeScreen
import app.farvater.vpn.ui.screens.OnboardingDialog
import app.farvater.vpn.ui.screens.ServersScreen
import app.farvater.vpn.ui.screens.SettingsScreen
import app.farvater.vpn.ui.screens.SourceSheet
import app.farvater.vpn.ui.screens.SourcesScreen
import app.farvater.vpn.ui.theme.FarvaterTheme
import app.farvater.vpn.ui.theme.LocalUiStyle
import app.farvater.vpn.vpn.Traffic
import app.farvater.vpn.vpn.VpnState
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.captureRoboImage
import com.github.takahirom.roborazzi.captureScreenRoboImage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "ru-w393dp-h852dp-xxhdpi", application = Application::class)
class ScreenshotTest {
    @get:Rule val rule = createComposeRule()

    @Test fun groupProbeTargetsDark() = groupProbeSettings("group_probe_targets_dark", dark = true, row = "Свой адрес")
    @Test fun groupProbeIntervalLight() = groupProbeSettings("group_probe_interval_light", dark = false, row = "30 с")

    private fun groupProbeSettings(name: String, dark: Boolean, row: String) =
        shot(name, dark = dark, screen = true, style = UiStyle.IOS, act = {
            rule.mainClock.autoAdvance = true
            rule.onNodeWithText("Добавить").performClick()
            rule.waitForIdle()
            rule.onNodeWithText(row).performScrollTo().assertIsDisplayed()
        }) { Settings(page = "Gals") }

    @Test fun contourSelectionSurvivesReopeningSettings() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val prefs = Prefs(context)
        val original = prefs.settings
        val initial = original.copy(uiStyle = UiStyle.IOS, themeMode = app.farvater.vpn.data.ThemeMode.SYSTEM)
        val model = androidx.compose.runtime.mutableStateOf(initial)
        try {
            rule.setContent {
                FarvaterTheme(style = model.value.uiStyle) {
                    SettingsScreen(
                        settings = model.value,
                        onChange = { change ->
                            check(prefs.saveSettings(change(model.value)))
                            model.value = Prefs(context).settings
                        },
                        onOpenDocument = {}, pageName = "Appearance", onPageName = {},
                    )
                }
            }
            rule.onNodeWithText("Rawline Mobile").performScrollTo().performClick()
            rule.runOnIdle {
                org.junit.Assert.assertEquals(initial.copy(uiStyle = UiStyle.CONTOUR), model.value)
            }
            rule.onNodeWithText("iOS 26").performScrollTo().performClick()
            rule.runOnIdle { org.junit.Assert.assertEquals(initial, model.value) }
        } finally {
            prefs.settings = original
        }
    }

    private fun contourNodes() = Fake.state.copy(
        assessment = NetworkAssessment(RouteState.ONLINE, 1, NetMode.WHITE, System.currentTimeMillis()),
        nodes = Fake.nodes.map {
            if (it.id == "e55555") it.copy(name = "Франкфурт") else it
        },
    )

    @Test fun searchPanelEntryAndNetworkStatusAcrossThemes() {
        val theme = androidx.compose.runtime.mutableStateOf(UiStyle.IOS to false)
        val state = contourNodes().copy(assessment = NetworkAssessment(RouteState.OFFLINE))
        rule.mainClock.autoAdvance = false
        rule.setContent {
            val (style, dark) = theme.value
            FarvaterTheme(style = style, darkTheme = dark, dynamicColor = false) {
                Home(VpnState.Idle, state)
            }
        }
        for (style in UiStyle.entries) for (dark in listOf(false, true)) {
            rule.runOnIdle {
                theme.value = style to dark
                androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications()
            }
            rule.mainClock.advanceTimeBy(320)
            rule.onNodeWithText("Нет сети").assertIsDisplayed()
            rule.onNodeWithText("Найти рабочий узел", ignoreCase = true).assertExists()
        }
    }

    @Test fun vpnShowsPreviousNetworkEstimateAsExpiredNotCurrent() {
        val state = contourNodes().copy(detecting = true, assessment = NetworkAssessment(RouteState.VPN, 2, NetMode.WHITE, System.currentTimeMillis() - 3000))
        rule.setContent {
            FarvaterTheme(style = UiStyle.CONTOUR, dynamicColor = false) { Home(VpnState.Idle, state) }
        }
        rule.onNodeWithText("Режим сети не определён под VPN", substring = true).assertExists()
        rule.onNodeWithText("Android: VPN активен", substring = true).assertExists()
        rule.onNodeWithText("Фарватер не подключён", substring = true).assertExists()
        rule.onNodeWithText("Оценка БС устарела", substring = true).assertExists()
        rule.onNodeWithText("Вероятно, БС", substring = true).assertDoesNotExist()
        rule.onNodeWithText("Оцениваю доступность сети", substring = true).assertDoesNotExist()
    }

    @Test fun networkDetailsExplainUnknownAndManualStateWithoutClaimingDetection() {
        val mode = androidx.compose.runtime.mutableStateOf(NetModeChoice.AUTO)
        val assessment = androidx.compose.runtime.mutableStateOf(NetworkAssessment(RouteState.UNKNOWN))
        rule.setContent {
            FarvaterTheme(style = UiStyle.CONTOUR, dynamicColor = false) {
                app.farvater.vpn.ui.screens.NetworkStatus(mode.value, assessment.value, true, VpnState.Idle, onRecheck = {})
            }
        }
        rule.onNodeWithText("Ожидаю уточнения состояния сети", substring = true).assertExists()
        rule.runOnIdle { assessment.value = NetworkAssessment(RouteState.VPN, 2, NetMode.WHITE, System.currentTimeMillis() + 60_000) }
        rule.onNodeWithText("Режим сети не определён под VPN", substring = true).assertIsDisplayed()
        rule.onNodeWithText("Оценка БС устарела", substring = true).assertDoesNotExist()
        rule.runOnIdle { mode.value = NetModeChoice.WHITE }
        rule.onNodeWithText("Выбрано вручную: БС", substring = true).performClick()
        rule.onNodeWithText("Открытие подробностей не запускает сетевые проверки", substring = true).assertExists()
        rule.onNodeWithText("Вероятно, БС", substring = true).assertDoesNotExist()
    }

    @Test fun searchPanelSelectsOnlyOneMethodAndCanBeDismissed() {
        val requests = mutableListOf<ProbeMethod>()
        val state = contourNodes()
        rule.setContent {
            FarvaterTheme(style = UiStyle.CONTOUR) {
                HomeScreen(
                    state = state, vpn = VpnState.Idle, traffic = { Fake.traffic }, history = { Fake.history },
                    onToggle = {}, onFindWorking = { requests += it }, onCancelTest = {}, onOpenServers = {},
                )
            }
        }
        fun choose(action: String) {
            rule.onNodeWithText("Найти рабочий узел").performScrollTo().performClick()
            rule.onNodeWithText(action).performClick()
            rule.waitForIdle()
        }
        choose("Отмена")
        org.junit.Assert.assertTrue(requests.isEmpty())
        choose("Быстрая проверка")
        choose("Углублённая проверка")
        org.junit.Assert.assertEquals(listOf(ProbeMethod.HTTPS, ProbeMethod.DEEP), requests)
        org.junit.Assert.assertEquals(Fake.state.settings, state.settings)
    }

    @Test fun searchPanelDark() = shot("rawline_search_dark", dark = true, style = UiStyle.CONTOUR, screen = true,
        act = {
            rule.mainClock.autoAdvance = true
            rule.onNodeWithText("Найти рабочий узел").performScrollTo().performClick()
            rule.onNodeWithText("Углублённая проверка").assertIsDisplayed()
        }) { Home(VpnState.Idle, contourNodes()) }

    @Test fun contourHomeActions() {
        var selection: ProxyNode? = null
        var settingsOpened = false
        var sourcesOpened = false
        var toggled = false
        var refreshes = 0
        val state = contourNodes()
        rule.setContent {
            FarvaterTheme(style = UiStyle.CONTOUR) {
                HomeScreen(
                    state = state, vpn = VpnState.Idle, traffic = { Fake.traffic }, history = { Fake.history },
                    onToggle = { toggled = true }, onFindWorking = {}, onCancelTest = {}, onOpenServers = {},
                    onSettings = { settingsOpened = true }, onSources = { sourcesOpened = true },
                    onRefresh = { refreshes++ },
                    onSelect = { selection = it },
                )
            }
        }
        rule.onNodeWithContentDescription("Настройки").performClick()
        rule.onAllNodesWithContentDescription("Обновить все").assertCountEquals(1)
        rule.onNodeWithContentDescription("Обновить все").performClick()
        rule.onNodeWithContentDescription("Быстрые действия").assertDoesNotExist()
        rule.onNodeWithContentDescription("Источники").performClick()
        rule.onNodeWithContentDescription("Подключиться").performClick()
        rule.onNodeWithText("Санкт-Петербург, Selectel").performScrollTo().performClick()
        rule.runOnIdle {
            org.junit.Assert.assertTrue(settingsOpened && sourcesOpened && toggled)
            org.junit.Assert.assertEquals(1, refreshes)
            org.junit.Assert.assertEquals("b22", selection?.id)
        }
    }

    @Test fun contourRefreshDisplaysOneBusyIndicator() {
        val state = androidx.compose.runtime.mutableStateOf(contourNodes())
        rule.mainClock.autoAdvance = false
        rule.setContent {
            FarvaterTheme(style = UiStyle.CONTOUR, dynamicColor = false) { Home(VpnState.Idle, state.value) }
        }
        rule.mainClock.advanceTimeBy(320)
        rule.onAllNodesWithContentDescription("Обновить все").assertCountEquals(1)
        rule.runOnIdle {
            state.value = state.value.copy(refreshing = true)
            androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications()
        }
        rule.mainClock.advanceTimeBy(320)
        rule.onAllNodesWithContentDescription("Обновить все").assertCountEquals(0)
        rule.onNodeWithContentDescription("Обновляю…").assertExists()
    }

    @Test fun contourSimplifiedHeader() = shot("rawline_header", dark = false, style = UiStyle.CONTOUR,
        screen = true, act = {
            rule.onNodeWithContentDescription("Быстрые действия").assertDoesNotExist()
            rule.onAllNodesWithContentDescription("Обновить все").assertCountEquals(1)
        }) { Home(VpnState.Idle, contourNodes()) }
    @Test fun contourSystemVpnIdle() = shot("rawline_vpn_idle_dark", dark = true, style = UiStyle.CONTOUR) {
        Home(VpnState.Idle, contourNodes().copy(assessment = NetworkAssessment(RouteState.VPN)))
    }
    @Test fun contourSourcesLight() = shot("contour_sources_light", dark = false, style = UiStyle.CONTOUR) { Sources() }
    @Test fun contourHomeFa() = shot("contour_home_fa", dark = false, style = UiStyle.CONTOUR,
        fontScale = 2f, language = "fa") { Home(VpnState.Idle, contourNodes()) }
    @Test fun contourHomeLight() = shot("contour_home_light", dark = false, style = UiStyle.CONTOUR) { Home(VpnState.Idle, contourNodes()) }
    @Test fun contourHomeDark() = shot("contour_home_dark", dark = true, style = UiStyle.CONTOUR) { Home(Fake.connected, contourNodes().copy(assessment = NetworkAssessment(RouteState.VPN))) }
    @Test fun contourNodesLight() = shot("contour_nodes_light", dark = false, style = UiStyle.CONTOUR) { Servers(contourNodes()) }
    @Test fun contourNodesDark() = shot("contour_nodes_dark", dark = true, style = UiStyle.CONTOUR) { Servers(contourNodes()) }
    @Test fun contourSettingsLight() = shot("contour_settings_light", dark = false, style = UiStyle.CONTOUR) { Settings() }
    @Test fun contourSettingsDark() = shot("contour_settings_dark", dark = true, style = UiStyle.CONTOUR) { Settings(page = "Connection") }
    @Test fun contourSourcesDark() = shot("contour_sources_dark", dark = true, style = UiStyle.CONTOUR) { Sources() }
    @Test fun contourDialogDark() = shot("contour_dialog_dark", dark = true, style = UiStyle.CONTOUR, screen = true) { Alert() }
    @Test fun contourPanelLight() = shot("contour_panel_light", dark = false, style = UiStyle.CONTOUR,
        screen = true, act = ::longPressNode) { Servers(contourNodes()) }
    @Test fun contourLargeFa() = shot("contour_large_fa", dark = true, style = UiStyle.CONTOUR,
        fontScale = 2f, language = "fa") { Sources() }
    @Test fun contourAppearanceLight() = shot("contour_appearance_light", dark = false, style = UiStyle.CONTOUR,
        act = {
            rule.mainClock.autoAdvance = true
            rule.onNodeWithText("Rawline Mobile").performScrollTo().assertIsDisplayed()
        }) { Settings(page = "Appearance") }

    @Test fun observatoryHomeLight() = shot("observatory_home_light", dark = false, style = UiStyle.OBSERVATORY) { Home(VpnState.Idle) }
    @Test fun observatoryHomeDark() = shot("observatory_home_dark", dark = true, style = UiStyle.OBSERVATORY) { Home(VpnState.Idle) }
    @Test fun observatoryNodesLight() = shot("observatory_nodes_light", dark = false, style = UiStyle.OBSERVATORY) { Servers() }
    @Test fun observatoryNodesDark() = shot("observatory_nodes_dark", dark = true, style = UiStyle.OBSERVATORY) { Servers() }
    @Test fun observatorySourcesLight() = shot("observatory_sources_light", dark = false, style = UiStyle.OBSERVATORY) { Sources() }
    @Test fun observatorySourcesDark() = shot("observatory_sources_dark", dark = true, style = UiStyle.OBSERVATORY) { Sources() }
    @Test fun observatorySettingsLight() = shot("observatory_settings_light", dark = false, style = UiStyle.OBSERVATORY) { Settings() }
    @Test fun observatorySettingsDark() = shot("observatory_settings_dark", dark = true, style = UiStyle.OBSERVATORY) { Settings() }
    @Test fun observatorySourcesLargeFa() = shot("observatory_sources_fa_large", dark = true, style = UiStyle.OBSERVATORY, fontScale = 2f, language = "fa") { Sources() }

    @Test fun observatoryPrivacyContents() = shot("observatory_privacy_contents", dark = true, style = UiStyle.OBSERVATORY,
        screen = true, act = { rule.onNodeWithText("Содержание").performClick() }) {
        app.farvater.vpn.ui.screens.LegalDocument("privacy.txt") {}
    }

    @Test fun observatoryPrivacyJump() = shot("observatory_privacy_section", dark = false, style = UiStyle.OBSERVATORY,
        screen = true, act = {
            rule.mainClock.autoAdvance = true
            rule.onNodeWithText("Содержание").performClick()
            rule.onNodeWithText("К тексту").assertIsDisplayed()
            rule.onNode(androidx.compose.ui.test.hasScrollToIndexAction()).performScrollToNode(hasText("15. Исключения из VPN и список приложений"))
            rule.onNodeWithText("15. Исключения из VPN и список приложений").performClick()
            rule.mainClock.advanceTimeBy(300)
            rule.onNodeWithText("Содержание").assertIsDisplayed()
            rule.onNodeWithText("15. Исключения из VPN и список приложений").assertIsDisplayed()
        }) { app.farvater.vpn.ui.screens.LegalDocument("privacy.txt") {} }

    @Test fun language_fa_about() = shot("L_fa_about_scrolled", dark = true, style = UiStyle.WITCH, language = "fa",
        act = { repeat(3) { rule.onRoot().performTouchInput { swipeUp(startY = height * 0.7f, endY = height * 0.2f) }; rule.mainClock.advanceTimeBy(1000) } },
    ) { Settings(page = "About") }
    @Test fun feature_favorites_light_large() = shot("F_favorites_light_large", dark = false, style = UiStyle.IOS, fontScale = 2f) { Servers() }

    @Test fun feature_share_ios() = shot("F_share_ios", dark = true, style = UiStyle.IOS) { Share() }
    @Test fun feature_share_material() = shot("F_share_material", dark = true, style = UiStyle.MATERIAL) { Share() }
    @Test fun feature_share_roskompozor() = shot("F_share_roskompozor", dark = true, style = UiStyle.ROSKOMPOZOR) { Share() }
    @Test fun feature_share_sumie() = shot("F_share_sumie", dark = true, style = UiStyle.SUMIE) { Share() }
    @Test fun feature_share_nothing() = shot("F_share_nothing", dark = true, style = UiStyle.NOTHING) { Share() }
    @Test fun feature_share_origin() = shot("F_share_origin", dark = true, style = UiStyle.ORIGIN) { Share() }
    @Test fun feature_share_hyper() = shot("F_share_hyper", dark = true, style = UiStyle.HYPER) { Share() }
    @Test fun feature_share_harmony() = shot("F_share_harmony", dark = true, style = UiStyle.HARMONY) { Share() }
    @Test fun feature_share_oneui() = shot("F_share_oneui", dark = true, style = UiStyle.ONEUI) { Share() }
    @Test fun feature_share_oxygen() = shot("F_share_oxygen", dark = true, style = UiStyle.OXYGEN) { Share() }
    @Test fun feature_share_witch() = shot("F_share_witch", dark = true, style = UiStyle.WITCH) { Share() }
    @Test fun feature_share_en() = shot("F_share_en", dark = true, style = UiStyle.WITCH, language = "en") { Share() }
    @Test fun feature_share_fa() = shot("F_share_fa", dark = true, style = UiStyle.WITCH, language = "fa") { Share() }
    @Test fun feature_share_split() = shot("F_share_split", dark = false, style = UiStyle.IOS) { Share(split = true) }
    @Test fun feature_share_large() = shot("F_share_large", dark = false, style = UiStyle.MATERIAL, fontScale = 2f) { Share() }

    @Test fun feature_traffic_ios() = shot("F_traffic_ios", dark = true, style = UiStyle.IOS) { Traffic() }
    @Test fun feature_traffic_material() = shot("F_traffic_material", dark = true, style = UiStyle.MATERIAL) { Traffic() }
    @Test fun feature_traffic_roskompozor() = shot("F_traffic_roskompozor", dark = true, style = UiStyle.ROSKOMPOZOR) { Traffic() }
    @Test fun feature_traffic_sumie() = shot("F_traffic_sumie", dark = true, style = UiStyle.SUMIE) { Traffic() }
    @Test fun feature_traffic_nothing() = shot("F_traffic_nothing", dark = true, style = UiStyle.NOTHING) { Traffic() }
    @Test fun feature_traffic_origin() = shot("F_traffic_origin", dark = true, style = UiStyle.ORIGIN) { Traffic() }
    @Test fun feature_traffic_hyper() = shot("F_traffic_hyper", dark = true, style = UiStyle.HYPER) { Traffic() }
    @Test fun feature_traffic_harmony() = shot("F_traffic_harmony", dark = true, style = UiStyle.HARMONY) { Traffic() }
    @Test fun feature_traffic_oneui() = shot("F_traffic_oneui", dark = true, style = UiStyle.ONEUI) { Traffic() }
    @Test fun feature_traffic_oxygen() = shot("F_traffic_oxygen", dark = true, style = UiStyle.OXYGEN) { Traffic() }
    @Test fun feature_traffic_witch() = shot("F_traffic_witch", dark = true, style = UiStyle.WITCH) { Traffic() }
    @Test fun feature_traffic_en() = shot("F_traffic_en", dark = true, style = UiStyle.WITCH, language = "en") { Traffic() }
    @Test fun feature_traffic_fa() = shot("F_traffic_fa", dark = true, style = UiStyle.WITCH, language = "fa") { Traffic() }
    @Test fun feature_traffic_month() = shot("F_traffic_month", dark = false, style = UiStyle.IOS, act = { rule.onNodeWithText("30 дней").performClick() }) { Traffic() }

    @Test fun feature_favorites_ios() = shot("F_favorites_ios", dark = true, style = UiStyle.IOS, act = { rule.onNodeWithText("Избранные").performClick() }) { Servers(Fake.state.copy(settings = Fake.state.settings.copy(favoriteNodeIds = Fake.state.nodes.take(2).map { it.id }.toSet()))) }
    @Test fun feature_favorites_material() = shot("F_favorites_material", dark = true, style = UiStyle.MATERIAL, act = { rule.onNodeWithText("Избранные").performClick() }) { Servers(Fake.state.copy(settings = Fake.state.settings.copy(favoriteNodeIds = Fake.state.nodes.take(2).map { it.id }.toSet()))) }
    @Test fun feature_favorites_roskompozor() = shot("F_favorites_roskompozor", dark = true, style = UiStyle.ROSKOMPOZOR, act = { rule.onNodeWithText("Избранные").performClick() }) { Servers(Fake.state.copy(settings = Fake.state.settings.copy(favoriteNodeIds = Fake.state.nodes.take(2).map { it.id }.toSet()))) }
    @Test fun feature_favorites_sumie() = shot("F_favorites_sumie", dark = true, style = UiStyle.SUMIE, act = { rule.onNodeWithText("Избранные").performClick() }) { Servers(Fake.state.copy(settings = Fake.state.settings.copy(favoriteNodeIds = Fake.state.nodes.take(2).map { it.id }.toSet()))) }
    @Test fun feature_favorites_nothing() = shot("F_favorites_nothing", dark = true, style = UiStyle.NOTHING, act = { rule.onNodeWithText("Избранные").performClick() }) { Servers(Fake.state.copy(settings = Fake.state.settings.copy(favoriteNodeIds = Fake.state.nodes.take(2).map { it.id }.toSet()))) }
    @Test fun feature_favorites_origin() = shot("F_favorites_origin", dark = true, style = UiStyle.ORIGIN, act = { rule.onNodeWithText("Избранные").performClick() }) { Servers(Fake.state.copy(settings = Fake.state.settings.copy(favoriteNodeIds = Fake.state.nodes.take(2).map { it.id }.toSet()))) }
    @Test fun feature_favorites_hyper() = shot("F_favorites_hyper", dark = true, style = UiStyle.HYPER, act = { rule.onNodeWithText("Избранные").performClick() }) { Servers(Fake.state.copy(settings = Fake.state.settings.copy(favoriteNodeIds = Fake.state.nodes.take(2).map { it.id }.toSet()))) }
    @Test fun feature_favorites_harmony() = shot("F_favorites_harmony", dark = true, style = UiStyle.HARMONY, act = { rule.onNodeWithText("Избранные").performClick() }) { Servers(Fake.state.copy(settings = Fake.state.settings.copy(favoriteNodeIds = Fake.state.nodes.take(2).map { it.id }.toSet()))) }
    @Test fun feature_favorites_oneui() = shot("F_favorites_oneui", dark = true, style = UiStyle.ONEUI, act = { rule.onNodeWithText("Избранные").performClick() }) { Servers(Fake.state.copy(settings = Fake.state.settings.copy(favoriteNodeIds = Fake.state.nodes.take(2).map { it.id }.toSet()))) }
    @Test fun feature_favorites_oxygen() = shot("F_favorites_oxygen", dark = true, style = UiStyle.OXYGEN, act = { rule.onNodeWithText("Избранные").performClick() }) { Servers(Fake.state.copy(settings = Fake.state.settings.copy(favoriteNodeIds = Fake.state.nodes.take(2).map { it.id }.toSet()))) }
    @Test fun feature_favorites_witch() = shot("F_favorites_witch", dark = true, style = UiStyle.WITCH, act = { rule.onNodeWithText("Избранные").performClick() }) { Servers(Fake.state.copy(settings = Fake.state.settings.copy(favoriteNodeIds = Fake.state.nodes.take(2).map { it.id }.toSet()))) }

    @Test fun locale_en_ios_home() = shot("L_en_ios_home", dark = true, style = UiStyle.IOS, language = "en") { Home(Fake.connected) }
    @Test fun locale_en_ios_nodes() = shot("L_en_ios_nodes", dark = true, style = UiStyle.IOS, language = "en") { Servers() }
    @Test fun locale_en_ios_settings() = shot("L_en_ios_settings", dark = true, style = UiStyle.IOS, language = "en") { Settings() }
    @Test fun locale_en_ios_language() = shot("L_en_ios_language", dark = true, style = UiStyle.IOS, language = "en") { Settings(page = "Language") }
    @Test fun locale_en_origin_home() = shot("L_en_origin_home", dark = true, style = UiStyle.ORIGIN, language = "en") { Home(Fake.connected) }
    @Test fun locale_en_origin_nodes() = shot("L_en_origin_nodes", dark = true, style = UiStyle.ORIGIN, language = "en") { Servers() }
    @Test fun locale_en_origin_settings() = shot("L_en_origin_settings", dark = true, style = UiStyle.ORIGIN, language = "en") { Settings() }
    @Test fun locale_en_origin_language() = shot("L_en_origin_language", dark = true, style = UiStyle.ORIGIN, language = "en") { Settings(page = "Language") }
    @Test fun locale_en_witch_home() = shot("L_en_witch_home", dark = true, style = UiStyle.WITCH, language = "en") { Home(Fake.connected) }
    @Test fun locale_en_witch_nodes() = shot("L_en_witch_nodes", dark = true, style = UiStyle.WITCH, language = "en") { Servers() }
    @Test fun locale_en_witch_settings() = shot("L_en_witch_settings", dark = true, style = UiStyle.WITCH, language = "en") { Settings() }
    @Test fun locale_en_witch_language() = shot("L_en_witch_language", dark = true, style = UiStyle.WITCH, language = "en") { Settings(page = "Language") }
    @Test fun locale_fa_ios_home() = shot("L_fa_ios_home", dark = true, style = UiStyle.IOS, language = "fa") { Home(Fake.connected) }
    @Test fun locale_fa_ios_nodes() = shot("L_fa_ios_nodes", dark = true, style = UiStyle.IOS, language = "fa") { Servers() }
    @Test fun locale_fa_ios_settings() = shot("L_fa_ios_settings", dark = true, style = UiStyle.IOS, language = "fa") { Settings() }
    @Test fun locale_fa_ios_language() = shot("L_fa_ios_language", dark = true, style = UiStyle.IOS, language = "fa") { Settings(page = "Language") }
    @Test fun locale_fa_origin_home() = shot("L_fa_origin_home", dark = true, style = UiStyle.ORIGIN, language = "fa") { Home(Fake.connected) }
    @Test fun locale_fa_origin_nodes() = shot("L_fa_origin_nodes", dark = true, style = UiStyle.ORIGIN, language = "fa") { Servers() }
    @Test fun locale_fa_origin_settings() = shot("L_fa_origin_settings", dark = true, style = UiStyle.ORIGIN, language = "fa") { Settings() }
    @Test fun locale_fa_origin_language() = shot("L_fa_origin_language", dark = true, style = UiStyle.ORIGIN, language = "fa") { Settings(page = "Language") }
    @Test fun locale_fa_witch_home() = shot("L_fa_witch_home", dark = true, style = UiStyle.WITCH, language = "fa") { Home(Fake.connected) }
    @Test fun locale_fa_witch_nodes() = shot("L_fa_witch_nodes", dark = true, style = UiStyle.WITCH, language = "fa") { Servers() }
    @Test fun locale_fa_witch_settings() = shot("L_fa_witch_settings", dark = true, style = UiStyle.WITCH, language = "fa") { Settings() }
    @Test fun locale_fa_witch_language() = shot("L_fa_witch_language", dark = true, style = UiStyle.WITCH, language = "fa") { Settings(page = "Language") }

    @After fun restoreAnimationScale() {
        Settings.Global.putFloat(ApplicationProvider.getApplicationContext<Application>().contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
    }

    @Test fun witchHalloweenIdle() = shot("B22_halloween_idle", dark = true, style = UiStyle.WITCH, witchDate = java.time.LocalDate.of(2026, 10, 31)) { Home(VpnState.Idle) }
    @Test fun witchHalloweenSearching() = shot("B23_halloween_searching", dark = true, style = UiStyle.WITCH, witchDate = java.time.LocalDate.of(2026, 10, 31)) { Home(VpnState.Idle, Fake.state.copy(progress = TestProgress(37, 120, 9))) }
    @Test fun witchHalloweenConnecting() = shot("B24_halloween_connecting", dark = true, style = UiStyle.WITCH, witchDate = java.time.LocalDate.of(2026, 10, 31)) { Home(VpnState.Connecting(Fake.state.nodes.first())) }
    @Test fun witchHalloweenConnected() = shot("B25_halloween_connected", dark = true, style = UiStyle.WITCH, witchDate = java.time.LocalDate.of(2026, 10, 31)) { Home(Fake.connected) }
    @Test fun witchHalloweenError() = shot("B26_halloween_error", dark = true, style = UiStyle.WITCH, witchDate = java.time.LocalDate.of(2026, 10, 31)) { Home(VpnState.Failed("Узел не ответил", Fake.state.nodes.first())) }
    @Test fun witchHalloweenNovember() = shot("B27_halloween_november", dark = true, style = UiStyle.WITCH, witchDate = java.time.LocalDate.of(2026, 11, 1)) { Home(Fake.connected) }
    @Test fun witchHalloweenStill() {
        Settings.Global.putFloat(ApplicationProvider.getApplicationContext<Application>().contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 0f)
        shot("B28_halloween_still", dark = true, style = UiStyle.WITCH, witchDate = java.time.LocalDate.of(2026, 10, 31)) { Home(Fake.connected) }
    }
    @Test fun witchOrdinaryNight() = shot("B29_ordinary_night", dark = true, style = UiStyle.WITCH, witchDate = java.time.LocalDate.of(2026, 10, 30)) { Home(Fake.connected) }

    @Test fun witchEasterEgg() = shot("B20_witch_easter_egg", dark = true, style = UiStyle.WITCH, act = { tapSittingCat() }) { Home(VpnState.Idle) }

    @Test fun witchEasterEggStill() {
        Settings.Global.putFloat(ApplicationProvider.getApplicationContext<Application>().contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 0f)
        shot("B21_witch_easter_still", dark = true, style = UiStyle.WITCH, act = { tapSittingCat() }) { Home(VpnState.Idle) }
    }

    private fun tapSittingCat() {
        val bounds = rule.onNodeWithContentDescription("Подключиться").fetchSemanticsNode().boundsInRoot
        val unit = bounds.width / 116f
        rule.onRoot().performTouchInput {
            repeat(5) { click(androidx.compose.ui.geometry.Offset(bounds.left + 172f * unit, bounds.top + 38f * unit)) }
        }
    }

    @Test fun witchStillIdle() = witchStill("B15_witch_still_idle", VpnState.Idle)
    @Test fun witchStillSearching() = witchStill("B16_witch_still_searching", VpnState.Idle, Fake.state.copy(progress = TestProgress(37, 120, 9)))
    @Test fun witchStillConnecting() = witchStill("B17_witch_still_connecting", VpnState.Connecting(Fake.state.nodes.first()))
    @Test fun witchStillConnected() = witchStill("B18_witch_still_connected", Fake.connected)
    @Test fun witchStillError() = witchStill("B19_witch_still_error", VpnState.Failed("Узел не ответил", Fake.state.nodes.first()))

    private fun witchStill(name: String, vpn: VpnState, state: UiState = Fake.state) {
        Settings.Global.putFloat(ApplicationProvider.getApplicationContext<Application>().contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 0f)
        shot(name, dark = true, style = UiStyle.WITCH) { Home(vpn, state) }
    }

    @Test fun witchLargeText() = shot("B13_witch_large_text", dark = false, style = UiStyle.WITCH, fontScale = 2f) { Home(VpnState.Idle) }
    @Test fun witchStyleChoice() = shot("B14_witch_style_choice", dark = true, style = UiStyle.WITCH,
        act = {
            rule.onNodeWithText("Оформление").performClick()
            rule.mainClock.advanceTimeBy(1500)
            repeat(3) {
                rule.onRoot().performTouchInput { swipeUp(startY = height * 0.7f, endY = height * 0.15f) }
                rule.mainClock.advanceTimeBy(1000)
            }
        },
    ) { Settings(Fake.state.settings.copy(uiStyle = UiStyle.WITCH)) }

    @Test fun witchIdle() = shot("B1_witch_idle", dark = false, style = UiStyle.WITCH) { Home(VpnState.Idle) }
    @Test fun witchSearching() = shot("B2_witch_searching", dark = true, style = UiStyle.WITCH) {
        Home(VpnState.Idle, Fake.state.copy(progress = TestProgress(37, 120, 9)))
    }
    @Test fun witchConnected() = shot("B3_witch_connected", dark = true, style = UiStyle.WITCH) { Home(Fake.connected) }
    @Test fun witchError() = shot("B4_witch_error", dark = true, style = UiStyle.WITCH) {
        Home(VpnState.Failed("Узел не ответил", Fake.state.nodes.first()))
    }
    @Test fun witchServers() = shot("B5_witch_servers", dark = true, style = UiStyle.WITCH) { Servers() }
    @Test fun witchSources() = shot("B6_witch_sources", dark = true, style = UiStyle.WITCH) { Sources() }
    @Test fun witchAppearance() = shot("B7_witch_appearance", dark = true, style = UiStyle.WITCH,
        act = { rule.onNodeWithText("Оформление").performClick() },
    ) { Settings(Fake.state.settings.copy(uiStyle = UiStyle.WITCH)) }
    @Test fun witchIcons() = shot("B8_witch_icons", dark = true, style = UiStyle.WITCH,
        act = { openAppIcons(aboveBar = true) },
    ) { Settings(Fake.state.settings.copy(uiStyle = UiStyle.WITCH)) }
    @Test fun witchSettings() = shot("B9_witch_settings", dark = true, style = UiStyle.WITCH) { Settings(Fake.state.settings.copy(uiStyle = UiStyle.WITCH)) }
    @Test fun witchAlert() = shot("B10_witch_alert", dark = false, style = UiStyle.WITCH, screen = true) { Alert() }
    @Test fun witchSheet() = shot("B11_witch_sheet", dark = false, style = UiStyle.WITCH, screen = true) { Sheet() }
    @Test fun witchConnecting() = shot("B12_witch_connecting", dark = true, style = UiStyle.WITCH) { Home(VpnState.Connecting(Fake.state.nodes.first())) }

    @Test fun hiddenNodesIosLight() = shot("F6_hidden_nodes_ios_light", dark = false) {
        Servers(Fake.state.copy(hiddenInsecure = 1234, duplicates = 5678, settings = Fake.state.settings.copy(dropDuplicates = true)))
    }
    @Test fun hiddenNodesOneUiLarge() = shot("F6_hidden_nodes_oneui_large", dark = false, style = UiStyle.ONEUI, fontScale = 2f) {
        Servers(Fake.state.copy(hiddenInsecure = 1234, duplicates = 5678, settings = Fake.state.settings.copy(dropDuplicates = true)))
    }

    @Test fun homeIdleDark() = shot("01_home_idle_dark", dark = true) { Home(VpnState.Idle) }
    @Test fun homeIdleLight() = shot("01_home_idle_light", dark = false) { Home(VpnState.Idle) }
    @Test fun homeConnectedDark() = shot("02_home_connected_dark", dark = true) { Home(Fake.connected) }
    @Test fun homeConnectedLight() = shot("02_home_connected_light", dark = false) { Home(Fake.connected) }
    @Test fun homeSearchingDark() = shot("03_home_searching_dark", dark = true) {
        Home(VpnState.Idle, Fake.state.copy(progress = TestProgress(48, 120, 9)))
    }
    @Test fun serversDark() = shot("04_servers_dark", dark = true) { Servers() }
    @Test fun serversLight() = shot("04_servers_light", dark = false) { Servers() }
    @Test fun sourcesDark() = shot("05_sources_dark", dark = true) { Sources() }
    @Test fun sourcesLight() = shot("05_sources_light", dark = false) { Sources() }
    @Test fun settingsDark() = shot("06_settings_dark", dark = true) { Settings() }
    @Test fun settingsLight() = shot("06_settings_light", dark = false) { Settings() }
    @Test fun onboardingDark() = shot("07_onboarding_dark", dark = true, screen = true) {
        OnboardingDialog(onChoice = {}, onOpenDocument = {})
    }

    @Test fun alertDark() = shot("08_alert_dark", dark = true, screen = true) { Alert() }
    @Test fun nodeActionsDark() = shot("10_node_actions_dark", dark = true, screen = true, act = ::longPressNode) { Servers() }
    @Test fun sheetLight() = shot("09_sheet_light", dark = false, screen = true) { Sheet() }
    @Test fun materialAlertLight() = shot("18_material_alert_light", dark = false, screen = true, material = true) { Alert() }
    @Test fun materialSheetDark() = shot("19_material_sheet_dark", dark = true, screen = true, material = true) { Sheet() }

    @Test fun materialHomeIdleLight() = shot("11_material_home_idle_light", dark = false, material = true) { Home(VpnState.Idle) }
    @Test fun materialHomeConnectedDark() = shot("12_material_home_connected_dark", dark = true, material = true) { Home(Fake.connected) }
    @Test fun materialServersLight() = shot("14_material_servers_light", dark = false, material = true) { Servers() }
    @Test fun materialServersDark() = shot("14_material_servers_dark", dark = true, material = true) { Servers() }
    @Test fun materialSourcesLight() = shot("15_material_sources_light", dark = false, material = true) { Sources() }
    @Test fun materialNodeActionsLight() = shot(
        "17_material_node_actions_light", dark = false, screen = true, material = true, act = ::longPressNode,
    ) { Servers() }
    @Test fun materialSettingsLight() = shot("16_material_settings_light", dark = false, material = true) { Settings() }
    @Test fun materialSettingsDark() = shot("16_material_settings_dark", dark = true, material = true) { Settings() }

    @Test fun rkpHomeIdle() = shot("21_rkp_home_idle", dark = true, rkp = true) { Home(VpnState.Idle) }
    @Test fun rkpHomeConnected() = shot("22_rkp_home_connected", dark = true, rkp = true) { Home(Fake.connected) }
    @Test fun rkpServers() = shot("23_rkp_servers", dark = true, rkp = true) { Servers() }
    @Test fun rkpSources() = shot("24_rkp_sources", dark = true, rkp = true) { Sources() }
    @Test fun connectionDark() = shot(
        "26_connection_dark", dark = true,
        act = { rule.onNodeWithText("Подключение").performClick() },
    ) { Settings() }
    @Test fun duplicatesDark() = shot("29_servers_duplicates_dark", dark = true) { Servers(Fake.state.copy(duplicates = 13)) }
    @Test fun testingDark() = shot(
        "28_testing_dark", dark = true,
        act = { rule.onNodeWithText("Проверка узлов").performClick() },
    ) { Settings() }
    @Test fun sourcesBlackDark() = shot("27_sources_black_dark", dark = true) {
        Sources(
            Fake.state.copy(
                netMode = NetMode.BLACK,
                detectedMode = NetMode.BLACK,
                sources = Fake.state.sources.map { it.copy(inMode = it.mode.fits(NetMode.BLACK)) },
            ),
        )
    }

    @Test fun sumieIdleLight() = shot("31_sumie_home_idle_light", dark = false, sumie = true) { Home(VpnState.Idle) }
    @Test fun sumieConnectedLight() = shot("32_sumie_home_connected_light", dark = false, sumie = true) { Home(Fake.connected) }
    @Test fun sumieConnectedDark() = shot("33_sumie_home_connected_dark", dark = true, sumie = true) { Home(Fake.connected) }
    @Test fun sumieSearchingLight() = shot("34_sumie_home_searching_light", dark = false, sumie = true) {
        Home(VpnState.Idle, Fake.state.copy(progress = TestProgress(37, 120, 9)))
    }
    @Test fun sumieErrorDark() = shot("35_sumie_home_error_dark", dark = true, sumie = true) {
        Home(VpnState.Failed("Узел не ответил", Fake.state.nodes.first()))
    }
    @Test fun sumieServersLight() = shot("36_sumie_servers_light", dark = false, sumie = true) { Servers() }
    @Test fun sumieAppearanceDark() = shot(
        "37_sumie_appearance_dark", dark = true, sumie = true,
        act = { rule.onNodeWithText("Оформление").performClick() },
    ) { Settings(Fake.state.settings.copy(uiStyle = UiStyle.SUMIE)) }

    @Test fun nothingIdleLight() = shot("41_nothing_home_idle_light", dark = false, nothing = true) { Home(VpnState.Idle) }
    @Test fun nothingIdleDark() = shot("41_nothing_home_idle_dark", dark = true, nothing = true) { Home(VpnState.Idle) }
    @Test fun nothingConnectedDark() = shot("42_nothing_home_connected_dark", dark = true, nothing = true) { Home(Fake.connected) }
    @Test fun nothingConnectedLight() = shot("42_nothing_home_connected_light", dark = false, nothing = true) { Home(Fake.connected) }
    @Test fun nothingSearchingDark() = shot("43_nothing_home_searching_dark", dark = true, nothing = true) {
        Home(VpnState.Idle, Fake.state.copy(progress = TestProgress(37, 120, 9)))
    }
    @Test fun nothingErrorDark() = shot("44_nothing_home_error_dark", dark = true, nothing = true) {
        Home(VpnState.Failed("Узел не ответил", Fake.state.nodes.first()))
    }
    @Test fun nothingServersDark() = shot("45_nothing_servers_dark", dark = true, nothing = true) { Servers() }
    @Test fun nothingServersLight() = shot("45_nothing_servers_light", dark = false, nothing = true) { Servers() }
    @Test fun nothingSourcesLight() = shot("46_nothing_sources_light", dark = false, nothing = true) { Sources() }
    @Test fun nothingSettingsDark() = shot("47_nothing_settings_dark", dark = true, nothing = true) { Settings() }
    @Test fun nothingAppearanceLight() = shot(
        "48_nothing_appearance_light", dark = false, nothing = true,
        act = { rule.onNodeWithText("Оформление").performClick() },
    ) { Settings(Fake.state.settings.copy(uiStyle = UiStyle.NOTHING)) }
    @Test fun nothingNodeActionsDark() = shot(
        "50_nothing_node_actions_dark", dark = true, screen = true, nothing = true, act = ::longPressNode,
    ) { Servers() }
    @Test fun nothingAlertDark() = shot("49_nothing_alert_dark", dark = true, screen = true, nothing = true) { Alert() }
    @Test fun appIconsLight() = shot("51_app_icons_light", dark = false, act = ::openAppIcons) { Settings() }
    @Test fun nothingAppIconsDark() = shot("52_nothing_app_icons_dark", dark = true, nothing = true, act = ::openAppIcons) {
        Settings(Fake.state.settings.copy(uiStyle = UiStyle.NOTHING))
    }

    @Test fun originIdleDark() = shot("61_origin_home_idle_dark", dark = true, style = UiStyle.ORIGIN) { Home(VpnState.Idle) }
    @Test fun originIdleLight() = shot("61_origin_home_idle_light", dark = false, style = UiStyle.ORIGIN) { Home(VpnState.Idle) }
    @Test fun originConnectedDark() = shot("62_origin_home_connected_dark", dark = true, style = UiStyle.ORIGIN) { Home(Fake.connected) }
    @Test fun originConnectedLight() = shot("62_origin_home_connected_light", dark = false, style = UiStyle.ORIGIN) { Home(Fake.connected) }
    @Test fun originSearchingDark() = shot("63_origin_home_searching_dark", dark = true, style = UiStyle.ORIGIN) {
        Home(VpnState.Idle, Fake.state.copy(progress = TestProgress(37, 120, 9)))
    }
    @Test fun originErrorLight() = shot("64_origin_home_error_light", dark = false, style = UiStyle.ORIGIN) {
        Home(VpnState.Failed("Узел не ответил", Fake.state.nodes.first()))
    }
    @Test fun originServersDark() = shot("65_origin_servers_dark", dark = true, style = UiStyle.ORIGIN) { Servers() }
    @Test fun originSourcesLight() = shot("66_origin_sources_light", dark = false, style = UiStyle.ORIGIN) { Sources() }
    @Test fun originAppearanceDark() = shot("67_origin_appearance_dark", dark = true, style = UiStyle.ORIGIN, act = ::openAppearance) {
        Settings(Fake.state.settings.copy(uiStyle = UiStyle.ORIGIN))
    }
    @Test fun originAppIconsLight() = shot("68_origin_app_icons_light", dark = false, style = UiStyle.ORIGIN, act = ::openAppIcons) {
        Settings(Fake.state.settings.copy(uiStyle = UiStyle.ORIGIN))
    }

    @Test fun hyperIdleLight() = shot("71_hyper_home_idle_light", dark = false, style = UiStyle.HYPER) { Home(VpnState.Idle) }
    @Test fun hyperIdleDark() = shot("71_hyper_home_idle_dark", dark = true, style = UiStyle.HYPER) { Home(VpnState.Idle) }
    @Test fun hyperConnectedLight() = shot("72_hyper_home_connected_light", dark = false, style = UiStyle.HYPER) { Home(Fake.connected) }
    @Test fun hyperConnectedDark() = shot("72_hyper_home_connected_dark", dark = true, style = UiStyle.HYPER) { Home(Fake.connected) }
    @Test fun hyperSearchingLight() = shot("73_hyper_home_searching_light", dark = false, style = UiStyle.HYPER) {
        Home(VpnState.Idle, Fake.state.copy(progress = TestProgress(37, 120, 9)))
    }
    @Test fun hyperErrorDark() = shot("74_hyper_home_error_dark", dark = true, style = UiStyle.HYPER) {
        Home(VpnState.Failed("Узел не ответил", Fake.state.nodes.first()))
    }
    @Test fun hyperServersLight() = shot("75_hyper_servers_light", dark = false, style = UiStyle.HYPER) { Servers() }
    @Test fun hyperSourcesDark() = shot("76_hyper_sources_dark", dark = true, style = UiStyle.HYPER) { Sources() }
    @Test fun hyperAppearanceLight() = shot("77_hyper_appearance_light", dark = false, style = UiStyle.HYPER, act = ::openAppearance) {
        Settings(Fake.state.settings.copy(uiStyle = UiStyle.HYPER))
    }
    @Test fun hyperAppIconsDark() = shot("78_hyper_app_icons_dark", dark = true, style = UiStyle.HYPER, act = { openAppIcons(aboveBar = true) }) {
        Settings(Fake.state.settings.copy(uiStyle = UiStyle.HYPER))
    }

    @Test fun harmonyIdleLight() = shot("81_harmony_home_idle_light", dark = false, style = UiStyle.HARMONY) { Home(VpnState.Idle) }
    @Test fun harmonyIdleDark() = shot("81_harmony_home_idle_dark", dark = true, style = UiStyle.HARMONY) { Home(VpnState.Idle) }
    @Test fun harmonyConnectedLight() = shot("82_harmony_home_connected_light", dark = false, style = UiStyle.HARMONY) { Home(Fake.connected) }
    @Test fun harmonyConnectedDark() = shot("82_harmony_home_connected_dark", dark = true, style = UiStyle.HARMONY) { Home(Fake.connected) }
    @Test fun harmonySearchingDark() = shot("83_harmony_home_searching_dark", dark = true, style = UiStyle.HARMONY) {
        Home(VpnState.Idle, Fake.state.copy(progress = TestProgress(37, 120, 9)))
    }
    @Test fun harmonyErrorLight() = shot("84_harmony_home_error_light", dark = false, style = UiStyle.HARMONY) {
        Home(VpnState.Failed("Узел не ответил", Fake.state.nodes.first()))
    }
    @Test fun harmonyServersDark() = shot("85_harmony_servers_dark", dark = true, style = UiStyle.HARMONY) { Servers() }
    @Test fun harmonySourcesLight() = shot("86_harmony_sources_light", dark = false, style = UiStyle.HARMONY) { Sources() }
    @Test fun harmonyAppearanceDark() = shot("87_harmony_appearance_dark", dark = true, style = UiStyle.HARMONY, act = ::openAppearance) {
        Settings(Fake.state.settings.copy(uiStyle = UiStyle.HARMONY))
    }
    @Test fun harmonyAppIconsLight() = shot("88_harmony_app_icons_light", dark = false, style = UiStyle.HARMONY, act = { openAppIcons(aboveBar = true) }) {
        Settings(Fake.state.settings.copy(uiStyle = UiStyle.HARMONY))
    }

    @Test fun oneUiIdleLight() = shot("91_oneui_home_idle_light", dark = false, style = UiStyle.ONEUI) { Home(VpnState.Idle) }
    @Test fun oneUiIdleDark() = shot("91_oneui_home_idle_dark", dark = true, style = UiStyle.ONEUI) { Home(VpnState.Idle) }
    @Test fun oneUiConnectedLight() = shot("92_oneui_home_connected_light", dark = false, style = UiStyle.ONEUI) { Home(Fake.connected) }
    @Test fun oneUiConnectedDark() = shot("92_oneui_home_connected_dark", dark = true, style = UiStyle.ONEUI) { Home(Fake.connected) }
    @Test fun oneUiSearchingLight() = shot("93_oneui_home_searching_light", dark = false, style = UiStyle.ONEUI) {
        Home(VpnState.Idle, Fake.state.copy(progress = TestProgress(37, 120, 9)))
    }
    @Test fun oneUiErrorDark() = shot("94_oneui_home_error_dark", dark = true, style = UiStyle.ONEUI) {
        Home(VpnState.Failed("Узел не ответил", Fake.state.nodes.first()))
    }
    @Test fun oneUiServersLight() = shot("95_oneui_servers_light", dark = false, style = UiStyle.ONEUI) { Servers() }
    @Test fun oneUiAppearanceDark() = shot("97_oneui_appearance_dark", dark = true, style = UiStyle.ONEUI, act = ::openAppearance) {
        Settings(Fake.state.settings.copy(uiStyle = UiStyle.ONEUI))
    }
    @Test fun oneUiAppIconsLight() = shot("98_oneui_app_icons_light", dark = false, style = UiStyle.ONEUI, act = { openAppIcons(aboveBar = true) }) {
        Settings(Fake.state.settings.copy(uiStyle = UiStyle.ONEUI))
    }

    @Test fun oxygenIdleLight() = shot("A1_oxygen_home_idle_light", dark = false, style = UiStyle.OXYGEN) { Home(VpnState.Idle) }
    @Test fun oxygenIdleDark() = shot("A1_oxygen_home_idle_dark", dark = true, style = UiStyle.OXYGEN) { Home(VpnState.Idle) }
    @Test fun oxygenConnectedLight() = shot("A2_oxygen_home_connected_light", dark = false, style = UiStyle.OXYGEN) { Home(Fake.connected) }
    @Test fun oxygenConnectedDark() = shot("A2_oxygen_home_connected_dark", dark = true, style = UiStyle.OXYGEN) { Home(Fake.connected) }
    @Test fun oxygenSearchingLight() = shot("A3_oxygen_home_searching_light", dark = false, style = UiStyle.OXYGEN) {
        Home(VpnState.Idle, Fake.state.copy(progress = TestProgress(37, 120, 9)))
    }
    @Test fun oxygenErrorDark() = shot("A4_oxygen_home_error_dark", dark = true, style = UiStyle.OXYGEN) {
        Home(VpnState.Failed("Узел не ответил", Fake.state.nodes.first()))
    }
    @Test fun oxygenServersLight() = shot("A5_oxygen_servers_light", dark = false, style = UiStyle.OXYGEN) { Servers() }
    @Test fun oxygenAppearanceDark() = shot("A7_oxygen_appearance_dark", dark = true, style = UiStyle.OXYGEN, act = ::openAppearance) {
        Settings(Fake.state.settings.copy(uiStyle = UiStyle.OXYGEN))
    }
    @Test fun oxygenAppIconsLight() = shot("A8_oxygen_app_icons_light", dark = false, style = UiStyle.OXYGEN, act = { openAppIcons(aboveBar = true) }) {
        Settings(Fake.state.settings.copy(uiStyle = UiStyle.OXYGEN))
    }

    @Test fun nothingConnectionLargeFontDark() = shot(
        "54_nothing_connection_large_font_dark", dark = true, nothing = true, fontScale = 1.3f, act = { openConnection(swipes = 2) },
    ) { Settings(Fake.state.settings.copy(uiStyle = UiStyle.NOTHING)) }
    @Test fun connectionPageDark() = shot("53_connection_dark", dark = true, act = ::openConnection) { Settings() }
    @Test fun originConnectionLight() = shot("69_origin_connection_light", dark = false, style = UiStyle.ORIGIN, act = ::openConnection) {
        Settings(Fake.state.settings.copy(uiStyle = UiStyle.ORIGIN))
    }

    private fun openConnection(swipes: Int = 3) {
        rule.onNodeWithText("Подключение").performClick()
        rule.mainClock.advanceTimeBy(1_500)
        repeat(swipes) {
            rule.onRoot().performTouchInput { swipeUp(startY = height * 0.7f, endY = height * 0.15f) }
            rule.mainClock.advanceTimeBy(1_000)
        }
    }

    private fun openAppearance() {
        rule.onNodeWithText("Оформление").performClick()
        rule.mainClock.advanceTimeBy(1_500)
        rule.onRoot().performTouchInput { swipeUp() }
        rule.mainClock.advanceTimeBy(1_000)
    }

    private fun openAppIcons(aboveBar: Boolean = false) {
        rule.onNodeWithText("Оформление").performClick()
        rule.mainClock.advanceTimeBy(1_500)
        repeat(if (aboveBar) 5 else 3) {
            rule.onRoot().performTouchInput { if (aboveBar) swipeUp(startY = height * 0.7f, endY = height * 0.15f) else swipeUp() }
            rule.mainClock.advanceTimeBy(1_000)
        }
    }

    @Test fun appsDark() {
        installApps(
            "ru.sberbankmobile" to "СберБанк", "com.idamob.tinkoff.android" to "Т-Банк", "ru.rostel" to "Госуслуги",
            "ru.ozon.app.android" to "Ozon", "com.wildberries.ru" to "Wildberries", "ru.yandex.yandexmaps" to "Яндекс Карты",
            "com.vkontakte.android" to "ВКонтакте", "com.mojang.minecraftpe" to "Minecraft", "org.telegram.messenger" to "Telegram",
            "com.google.android.youtube" to "YouTube", "com.discord" to "Discord",
        )
        shot(
            "30_apps_dark", dark = true, screen = true,
            act = {
                rule.mainClock.autoAdvance = true
                rule.onNodeWithText("Подключение").performClick()
                rule.mainClock.advanceTimeBy(1_500)
                rule.onNodeWithText("Приложения мимо VPN").performClick()
                rule.waitUntil(5_000) {
                    rule.mainClock.advanceTimeBy(100)
                    rule.onAllNodesWithText("Т-Банк").fetchSemanticsNodes().isNotEmpty()
                }
            },
        ) { Settings(Fake.state.settings.copy(bypassApps = setOf("com.mojang.minecraftpe"))) }
    }

    private fun installApps(vararg apps: Pair<String, String>) {
        val pm = shadowOf(ApplicationProvider.getApplicationContext<Application>().packageManager)
        val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        apps.forEach { (pkg, label) ->
            pm.addResolveInfoForIntent(
                launcher,
                ResolveInfo().apply {
                    nonLocalizedLabel = label
                    activityInfo = ActivityInfo().apply {
                        packageName = pkg
                        name = "$pkg.Main"
                        applicationInfo = ApplicationInfo().apply { packageName = pkg }
                    }
                },
            )
        }
    }

    @Test fun rkpAppearance() = shot(
        "25_rkp_appearance", dark = true, rkp = true,
        act = { rule.onNodeWithText("Оформление").performClick() },
    ) { Settings(Fake.state.settings.copy(uiStyle = UiStyle.ROSKOMPOZOR)) }

    @Composable
    private fun Alert() {
        Home(VpnState.Idle)
        IosAlert(
            title = "Добавить из ссылки?",
            message = "https://sub.example.net/farvater",
            onDismiss = {},
            actions = listOf(
                AlertAction("Отмена") {},
                AlertAction("Добавить", AlertRole.Preferred) {},
            ),
        )
    }

    @Composable
    private fun Sheet() {
        Sources()
        SourceSheet(
            source = Fake.state.sources.first { !it.community },
            status = "12 узлов, обновлено 3 ч назад",
            onMode = {},
            onInterval = {},
            onRefresh = {},
            onRemove = {},
            onClose = {},
        )
    }

    @Test fun winterAppearanceChoicesLight() = shot("D_winter_appearance_choices_light", dark = false, style = UiStyle.WINTER, act = { rule.mainClock.autoAdvance = true; rule.onNodeWithText("ColorOS").performScrollTo(); rule.onRoot().performTouchInput { swipeUp(startY = height * 0.8f, endY = height * 0.55f) } }) { Settings(page = "Appearance") }
    @Test fun winterAppearanceChoicesDark() = shot("D_winter_appearance_choices_dark", dark = true, style = UiStyle.WINTER, act = { rule.mainClock.autoAdvance = true; rule.onNodeWithText("ColorOS").performScrollTo(); rule.onRoot().performTouchInput { swipeUp(startY = height * 0.8f, endY = height * 0.55f) } }) { Settings(page = "Appearance") }
    @Test fun colorOsAppearanceChoicesLight() = shot("E_coloros_appearance_choices_light", dark = false, style = UiStyle.COLOROS, act = { rule.mainClock.autoAdvance = true; rule.onNodeWithText("ColorOS").performScrollTo(); rule.onRoot().performTouchInput { swipeUp(startY = height * 0.8f, endY = height * 0.55f) } }) { Settings(page = "Appearance") }
    @Test fun colorOsAppearanceChoicesDark() = shot("E_coloros_appearance_choices_dark", dark = true, style = UiStyle.COLOROS, act = { rule.mainClock.autoAdvance = true; rule.onNodeWithText("ColorOS").performScrollTo(); rule.onRoot().performTouchInput { swipeUp(startY = height * 0.8f, endY = height * 0.55f) } }) { Settings(page = "Appearance") }
    @Test fun catalogFailureIOSLight() = shot("G_catalog_ios_light", dark = false, style = UiStyle.IOS) { Sources(catalogFailureState()) }
    @Test fun catalogFailureIOSDark() = shot("G_catalog_ios_dark", dark = true, style = UiStyle.IOS) { Sources(catalogFailureState()) }
    @Test fun catalogFailureMATERIALLight() = shot("G_catalog_material_light", dark = false, style = UiStyle.MATERIAL) { Sources(catalogFailureState()) }
    @Test fun catalogFailureMATERIALDark() = shot("G_catalog_material_dark", dark = true, style = UiStyle.MATERIAL) { Sources(catalogFailureState()) }
    @Test fun catalogFailureROSKOMPOZORDark() = shot("G_catalog_roskompozor_dark", dark = true, style = UiStyle.ROSKOMPOZOR) { Sources(catalogFailureState()) }
    @Test fun catalogFailureSUMIELight() = shot("G_catalog_sumie_light", dark = false, style = UiStyle.SUMIE) { Sources(catalogFailureState()) }
    @Test fun catalogFailureSUMIEDark() = shot("G_catalog_sumie_dark", dark = true, style = UiStyle.SUMIE) { Sources(catalogFailureState()) }
    @Test fun catalogFailureNOTHINGLight() = shot("G_catalog_nothing_light", dark = false, style = UiStyle.NOTHING) { Sources(catalogFailureState()) }
    @Test fun catalogFailureNOTHINGDark() = shot("G_catalog_nothing_dark", dark = true, style = UiStyle.NOTHING) { Sources(catalogFailureState()) }
    @Test fun catalogFailureORIGINLight() = shot("G_catalog_origin_light", dark = false, style = UiStyle.ORIGIN) { Sources(catalogFailureState()) }
    @Test fun catalogFailureORIGINDark() = shot("G_catalog_origin_dark", dark = true, style = UiStyle.ORIGIN) { Sources(catalogFailureState()) }
    @Test fun catalogFailureHYPERLight() = shot("G_catalog_hyper_light", dark = false, style = UiStyle.HYPER) { Sources(catalogFailureState()) }
    @Test fun catalogFailureHYPERDark() = shot("G_catalog_hyper_dark", dark = true, style = UiStyle.HYPER) { Sources(catalogFailureState()) }
    @Test fun catalogFailureHARMONYLight() = shot("G_catalog_harmony_light", dark = false, style = UiStyle.HARMONY) { Sources(catalogFailureState()) }
    @Test fun catalogFailureHARMONYDark() = shot("G_catalog_harmony_dark", dark = true, style = UiStyle.HARMONY) { Sources(catalogFailureState()) }
    @Test fun catalogFailureONEUILight() = shot("G_catalog_oneui_light", dark = false, style = UiStyle.ONEUI) { Sources(catalogFailureState()) }
    @Test fun catalogFailureONEUIDark() = shot("G_catalog_oneui_dark", dark = true, style = UiStyle.ONEUI) { Sources(catalogFailureState()) }
    @Test fun catalogFailureOXYGENLight() = shot("G_catalog_oxygen_light", dark = false, style = UiStyle.OXYGEN) { Sources(catalogFailureState()) }
    @Test fun catalogFailureOXYGENDark() = shot("G_catalog_oxygen_dark", dark = true, style = UiStyle.OXYGEN) { Sources(catalogFailureState()) }
    @Test fun catalogFailureWITCHDark() = shot("G_catalog_witch_dark", dark = true, style = UiStyle.WITCH) { Sources(catalogFailureState()) }
    @Test fun catalogFailureWINTERLight() = shot("G_catalog_winter_light", dark = false, style = UiStyle.WINTER) { Sources(catalogFailureState()) }
    @Test fun catalogFailureWINTERDark() = shot("G_catalog_winter_dark", dark = true, style = UiStyle.WINTER) { Sources(catalogFailureState()) }
    @Test fun catalogFailureCOLOROSLight() = shot("G_catalog_coloros_light", dark = false, style = UiStyle.COLOROS) { Sources(catalogFailureState()) }
    @Test fun catalogFailureCOLOROSDark() = shot("G_catalog_coloros_dark", dark = true, style = UiStyle.COLOROS) { Sources(catalogFailureState()) }
    @Test fun catalogEnglish() = shot("G_catalog_en", dark = false, language = "en") { Sources() }
    @Test fun catalogPersianLarge() = shot("G_catalog_fa_large", dark = true, language = "fa", fontScale = 2f) { Sources() }

    @Test fun resetFiltersLight() = shot("H_reset_light", dark = false,
        act = { rule.onNode(androidx.compose.ui.test.hasSetTextAction()).performTextInput("No matching node") }) { Servers() }
    @Test fun resetFiltersDark() = shot("H_reset_dark", dark = true,
        act = { rule.onNode(androidx.compose.ui.test.hasSetTextAction()).performTextInput("No matching node") }) { Servers() }
    @Test fun resetFiltersColorOs() = shot("H_reset_coloros", dark = true, style = UiStyle.COLOROS,
        act = { rule.onNode(androidx.compose.ui.test.hasSetTextAction()).performTextInput("No matching node") }) { Servers() }
    @Test fun resetFiltersPersianLarge() = shot("H_reset_fa_large", dark = true, language = "fa", fontScale = 2f,
        act = { rule.onNode(androidx.compose.ui.test.hasSetTextAction()).performTextInput("No matching node") }) { Servers() }

    @Test fun winterNodesPersianLarge() = shot("D_winter_nodes_fa_large", dark = true, style = UiStyle.WINTER, language = "fa", fontScale = 2f) { Servers() }
    @Test fun galsSpeedLight() = speedHint("gals_speed_light", dark = false)
    @Test fun galsSpeedDark() = speedHint("gals_speed_dark", dark = true)
    @Test fun galsSpeedLarge() = speedHint("gals_speed_large", dark = false, scale = 1.5f)

    private fun speedHint(name: String, dark: Boolean, scale: Float = 1f) =
        shot(name, dark = dark, style = UiStyle.WINTER, fontScale = scale, act = {
            rule.mainClock.autoAdvance = true
            rule.onNodeWithText("Одновременно проверяются до 2", substring = true).performScrollTo()
            rule.onRoot().performTouchInput { swipeUp(startY = height * 0.66f, endY = height * 0.2f) }
            rule.mainClock.advanceTimeBy(1500)
        }) { Settings(page = "Testing") }

    @Test fun winterTestingLarge() = shot("D_winter_testing_large", dark = false, style = UiStyle.WINTER, fontScale = 2f) { Settings(page = "Testing") }
    @Test fun colorOsNodesPersianLarge() = shot("E_coloros_nodes_fa_large", dark = true, style = UiStyle.COLOROS, language = "fa", fontScale = 2f) { Servers() }
    @Test fun colorOsTestingLarge() = shot("E_coloros_testing_large", dark = false, style = UiStyle.COLOROS, fontScale = 2f) { Settings(page = "Testing") }
    @Test fun designWinterFaHomeLight() = shot("J_winter_fa_home_light", dark = false, style = UiStyle.WINTER, language = "fa") { Home(VpnState.Idle) }
    @Test fun designWinterFaNodesLight() = shot("J_winter_fa_nodes_light", dark = false, style = UiStyle.WINTER, language = "fa") { Servers() }
    @Test fun designWinterFaSourcesLight() = shot("J_winter_fa_sources_light", dark = false, style = UiStyle.WINTER, language = "fa") { Sources() }
    @Test fun designWinterFaSettingsLight() = shot("J_winter_fa_settings_light", dark = false, style = UiStyle.WINTER, language = "fa") { Settings() }
    @Test fun designWinterFaHomeDark() = shot("J_winter_fa_home_dark", dark = true, style = UiStyle.WINTER, language = "fa") { Home(VpnState.Idle) }
    @Test fun designWinterFaNodesDark() = shot("J_winter_fa_nodes_dark", dark = true, style = UiStyle.WINTER, language = "fa") { Servers() }
    @Test fun designWinterFaSourcesDark() = shot("J_winter_fa_sources_dark", dark = true, style = UiStyle.WINTER, language = "fa") { Sources() }
    @Test fun designWinterFaSettingsDark() = shot("J_winter_fa_settings_dark", dark = true, style = UiStyle.WINTER, language = "fa") { Settings() }
    @Test fun designColorOsFaHomeLight() = shot("J_coloros_fa_home_light", dark = false, style = UiStyle.COLOROS, language = "fa") { Home(VpnState.Idle) }
    @Test fun designColorOsFaNodesLight() = shot("J_coloros_fa_nodes_light", dark = false, style = UiStyle.COLOROS, language = "fa") { Servers() }
    @Test fun designColorOsFaSourcesLight() = shot("J_coloros_fa_sources_light", dark = false, style = UiStyle.COLOROS, language = "fa") { Sources() }
    @Test fun designColorOsFaSettingsLight() = shot("J_coloros_fa_settings_light", dark = false, style = UiStyle.COLOROS, language = "fa") { Settings() }
    @Test fun designColorOsFaHomeDark() = shot("J_coloros_fa_home_dark", dark = true, style = UiStyle.COLOROS, language = "fa") { Home(VpnState.Idle) }
    @Test fun designColorOsFaNodesDark() = shot("J_coloros_fa_nodes_dark", dark = true, style = UiStyle.COLOROS, language = "fa") { Servers() }
    @Test fun designColorOsFaSourcesDark() = shot("J_coloros_fa_sources_dark", dark = true, style = UiStyle.COLOROS, language = "fa") { Sources() }
    @Test fun designColorOsFaSettingsDark() = shot("J_coloros_fa_settings_dark", dark = true, style = UiStyle.COLOROS, language = "fa") { Settings() }

    @Test fun colorOsIdleLight() = shot("E_coloros_idle_light", dark = false, style = UiStyle.COLOROS) { Home(VpnState.Idle) }
    @Test fun colorOsConnectedLight() = shot("E_coloros_connected_light", dark = false, style = UiStyle.COLOROS) { Home(Fake.connected) }
    @Test fun colorOsSearchingLight() = shot("E_coloros_searching_light", dark = false, style = UiStyle.COLOROS) { Home(VpnState.Idle, Fake.state.copy(progress = TestProgress(3, 10, 2))) }
    @Test fun colorOsErrorLight() = shot("E_coloros_error_light", dark = false, style = UiStyle.COLOROS) { Home(VpnState.Failed("Узел не ответил", Fake.state.nodes.first())) }
    @Test fun colorOsNodesLight() = shot("E_coloros_nodes_light", dark = false, style = UiStyle.COLOROS) { Servers() }
    @Test fun colorOsSourcesLight() = shot("E_coloros_sources_light", dark = false, style = UiStyle.COLOROS) { Sources() }
    @Test fun colorOsSettingsLight() = shot("E_coloros_settings_light", dark = false, style = UiStyle.COLOROS) { Settings() }
    @Test fun colorOsAppearanceLight() = shot("E_coloros_appearance_light", dark = false, style = UiStyle.COLOROS) { Settings(page = "Appearance") }
    @Test fun colorOsConnectionLight() = shot("E_coloros_connection_light", dark = false, style = UiStyle.COLOROS) { Settings(page = "Connection") }
    @Test fun colorOsSecurityLight() = shot("E_coloros_security_light", dark = false, style = UiStyle.COLOROS) { Settings(page = "Security") }
    @Test fun colorOsSubscriptionsLight() = shot("E_coloros_subscriptions_light", dark = false, style = UiStyle.COLOROS) { Settings(page = "Subscriptions") }
    @Test fun colorOsTestingLight() = shot("E_coloros_testing_light", dark = false, style = UiStyle.COLOROS) { Settings(page = "Testing") }
    @Test fun colorOsBackgroundLight() = shot("E_coloros_background_light", dark = false, style = UiStyle.COLOROS) { Settings(page = "Background") }
    @Test fun colorOsUpdatesLight() = shot("E_coloros_updates_light", dark = false, style = UiStyle.COLOROS) { Settings(page = "Updates") }
    @Test fun colorOsDocumentsLight() = shot("E_coloros_documents_light", dark = false, style = UiStyle.COLOROS) { Settings(page = "Documents") }
    @Test fun colorOsAboutLight() = shot("E_coloros_about_light", dark = false, style = UiStyle.COLOROS) { Settings(page = "About") }
    @Test fun colorOsLanguageLight() = shot("E_coloros_language_light", dark = false, style = UiStyle.COLOROS) { Settings(page = "Language") }
    @Test fun colorOsTrafficLight() = shot("E_coloros_traffic_light", dark = false, style = UiStyle.COLOROS) { Settings(page = "Traffic") }
    @Test fun colorOsShareAppLight() = shot("E_coloros_shareapp_light", dark = false, style = UiStyle.COLOROS) { Settings(page = "ShareApp") }
    @Test fun colorOsBackupLight() = shot("E_coloros_backup_light", dark = false, style = UiStyle.COLOROS) { Settings(page = "Backup") }
    @Test fun colorOsIdleDark() = shot("E_coloros_idle_dark", dark = true, style = UiStyle.COLOROS) { Home(VpnState.Idle) }
    @Test fun colorOsConnectedDark() = shot("E_coloros_connected_dark", dark = true, style = UiStyle.COLOROS) { Home(Fake.connected) }
    @Test fun colorOsSearchingDark() = shot("E_coloros_searching_dark", dark = true, style = UiStyle.COLOROS) { Home(VpnState.Idle, Fake.state.copy(progress = TestProgress(3, 10, 2))) }
    @Test fun colorOsErrorDark() = shot("E_coloros_error_dark", dark = true, style = UiStyle.COLOROS) { Home(VpnState.Failed("Узел не ответил", Fake.state.nodes.first())) }
    @Test fun colorOsNodesDark() = shot("E_coloros_nodes_dark", dark = true, style = UiStyle.COLOROS) { Servers() }
    @Test fun colorOsSourcesDark() = shot("E_coloros_sources_dark", dark = true, style = UiStyle.COLOROS) { Sources() }
    @Test fun colorOsSettingsDark() = shot("E_coloros_settings_dark", dark = true, style = UiStyle.COLOROS) { Settings() }
    @Test fun colorOsAppearanceDark() = shot("E_coloros_appearance_dark", dark = true, style = UiStyle.COLOROS) { Settings(page = "Appearance") }
    @Test fun colorOsConnectionDark() = shot("E_coloros_connection_dark", dark = true, style = UiStyle.COLOROS) { Settings(page = "Connection") }
    @Test fun colorOsSecurityDark() = shot("E_coloros_security_dark", dark = true, style = UiStyle.COLOROS) { Settings(page = "Security") }
    @Test fun colorOsSubscriptionsDark() = shot("E_coloros_subscriptions_dark", dark = true, style = UiStyle.COLOROS) { Settings(page = "Subscriptions") }
    @Test fun colorOsTestingDark() = shot("E_coloros_testing_dark", dark = true, style = UiStyle.COLOROS) { Settings(page = "Testing") }
    @Test fun colorOsBackgroundDark() = shot("E_coloros_background_dark", dark = true, style = UiStyle.COLOROS) { Settings(page = "Background") }
    @Test fun colorOsUpdatesDark() = shot("E_coloros_updates_dark", dark = true, style = UiStyle.COLOROS) { Settings(page = "Updates") }
    @Test fun colorOsDocumentsDark() = shot("E_coloros_documents_dark", dark = true, style = UiStyle.COLOROS) { Settings(page = "Documents") }
    @Test fun colorOsAboutDark() = shot("E_coloros_about_dark", dark = true, style = UiStyle.COLOROS) { Settings(page = "About") }
    @Test fun colorOsLanguageDark() = shot("E_coloros_language_dark", dark = true, style = UiStyle.COLOROS) { Settings(page = "Language") }
    @Test fun colorOsTrafficDark() = shot("E_coloros_traffic_dark", dark = true, style = UiStyle.COLOROS) { Settings(page = "Traffic") }
    @Test fun colorOsShareAppDark() = shot("E_coloros_shareapp_dark", dark = true, style = UiStyle.COLOROS) { Settings(page = "ShareApp") }
    @Test fun colorOsBackupDark() = shot("E_coloros_backup_dark", dark = true, style = UiStyle.COLOROS) { Settings(page = "Backup") }
    @Test fun colorOsPersianLarge() = shot("E_coloros_home_fa_large", dark = true, style = UiStyle.COLOROS, language = "fa", fontScale = 2f) { Home(Fake.connected) }

    @Test fun designWinterConnectingLight() = shot("J_winter_connecting_light", dark = false, style = UiStyle.WINTER) { Home(VpnState.Connecting(Fake.state.nodes.first())) }
    @Test fun designWinterConnectingDark() = shot("J_winter_connecting_dark", dark = true, style = UiStyle.WINTER) { Home(VpnState.Connecting(Fake.state.nodes.first())) }
    @Test fun designColorosConnectingLight() = shot("J_coloros_connecting_light", dark = false, style = UiStyle.COLOROS) { Home(VpnState.Connecting(Fake.state.nodes.first())) }
    @Test fun designColorosConnectingDark() = shot("J_coloros_connecting_dark", dark = true, style = UiStyle.COLOROS) { Home(VpnState.Connecting(Fake.state.nodes.first())) }

    @Test fun winterIdleLight() = shot("D_winter_idle_light", dark = false, style = UiStyle.WINTER) { Home(VpnState.Idle) }
    @Test fun winterConnectedLight() = shot("D_winter_connected_light", dark = false, style = UiStyle.WINTER) { Home(Fake.connected) }
    @Test fun winterSearchingLight() = shot("D_winter_searching_light", dark = false, style = UiStyle.WINTER) { Home(VpnState.Idle, Fake.state.copy(progress = TestProgress(3, 10, 2))) }
    @Test fun winterErrorLight() = shot("D_winter_error_light", dark = false, style = UiStyle.WINTER) { Home(VpnState.Failed("Узел не ответил", Fake.state.nodes.first())) }
    @Test fun winterNodesLight() = shot("D_winter_nodes_light", dark = false, style = UiStyle.WINTER) { Servers() }
    @Test fun winterSourcesLight() = shot("D_winter_sources_light", dark = false, style = UiStyle.WINTER) { Sources() }
    @Test fun winterSettingsLight() = shot("D_winter_settings_light", dark = false, style = UiStyle.WINTER) { Settings() }
    @Test fun winterAppearanceLight() = shot("D_winter_appearance_light", dark = false, style = UiStyle.WINTER) { Settings(page = "Appearance") }
    @Test fun winterConnectionLight() = shot("D_winter_connection_light", dark = false, style = UiStyle.WINTER) { Settings(page = "Connection") }
    @Test fun winterSecurityLight() = shot("D_winter_security_light", dark = false, style = UiStyle.WINTER) { Settings(page = "Security") }
    @Test fun winterSubscriptionsLight() = shot("D_winter_subscriptions_light", dark = false, style = UiStyle.WINTER) { Settings(page = "Subscriptions") }
    @Test fun winterTestingLight() = shot("D_winter_testing_light", dark = false, style = UiStyle.WINTER) { Settings(page = "Testing") }
    @Test fun winterBackgroundLight() = shot("D_winter_background_light", dark = false, style = UiStyle.WINTER) { Settings(page = "Background") }
    @Test fun winterUpdatesLight() = shot("D_winter_updates_light", dark = false, style = UiStyle.WINTER) { Settings(page = "Updates") }
    @Test fun winterDocumentsLight() = shot("D_winter_documents_light", dark = false, style = UiStyle.WINTER) { Settings(page = "Documents") }
    @Test fun winterAboutLight() = shot("D_winter_about_light", dark = false, style = UiStyle.WINTER) { Settings(page = "About") }
    @Test fun winterLanguageLight() = shot("D_winter_language_light", dark = false, style = UiStyle.WINTER) { Settings(page = "Language") }
    @Test fun winterTrafficLight() = shot("D_winter_traffic_light", dark = false, style = UiStyle.WINTER) { Settings(page = "Traffic") }
    @Test fun winterShareAppLight() = shot("D_winter_shareapp_light", dark = false, style = UiStyle.WINTER) { Settings(page = "ShareApp") }
    @Test fun winterBackupLight() = shot("D_winter_backup_light", dark = false, style = UiStyle.WINTER) { Settings(page = "Backup") }
    @Test fun winterIdleDark() = shot("D_winter_idle_dark", dark = true, style = UiStyle.WINTER) { Home(VpnState.Idle) }
    @Test fun winterConnectedDark() = shot("D_winter_connected_dark", dark = true, style = UiStyle.WINTER) { Home(Fake.connected) }
    @Test fun winterSearchingDark() = shot("D_winter_searching_dark", dark = true, style = UiStyle.WINTER) { Home(VpnState.Idle, Fake.state.copy(progress = TestProgress(3, 10, 2))) }
    @Test fun winterErrorDark() = shot("D_winter_error_dark", dark = true, style = UiStyle.WINTER) { Home(VpnState.Failed("Узел не ответил", Fake.state.nodes.first())) }
    @Test fun winterNodesDark() = shot("D_winter_nodes_dark", dark = true, style = UiStyle.WINTER) { Servers() }
    @Test fun winterSourcesDark() = shot("D_winter_sources_dark", dark = true, style = UiStyle.WINTER) { Sources() }
    @Test fun winterSettingsDark() = shot("D_winter_settings_dark", dark = true, style = UiStyle.WINTER) { Settings() }
    @Test fun winterAppearanceDark() = shot("D_winter_appearance_dark", dark = true, style = UiStyle.WINTER) { Settings(page = "Appearance") }
    @Test fun winterConnectionDark() = shot("D_winter_connection_dark", dark = true, style = UiStyle.WINTER) { Settings(page = "Connection") }
    @Test fun winterSecurityDark() = shot("D_winter_security_dark", dark = true, style = UiStyle.WINTER) { Settings(page = "Security") }
    @Test fun winterSubscriptionsDark() = shot("D_winter_subscriptions_dark", dark = true, style = UiStyle.WINTER) { Settings(page = "Subscriptions") }
    @Test fun winterTestingDark() = shot("D_winter_testing_dark", dark = true, style = UiStyle.WINTER) { Settings(page = "Testing") }
    @Test fun winterBackgroundDark() = shot("D_winter_background_dark", dark = true, style = UiStyle.WINTER) { Settings(page = "Background") }
    @Test fun winterUpdatesDark() = shot("D_winter_updates_dark", dark = true, style = UiStyle.WINTER) { Settings(page = "Updates") }
    @Test fun winterDocumentsDark() = shot("D_winter_documents_dark", dark = true, style = UiStyle.WINTER) { Settings(page = "Documents") }
    @Test fun winterAboutDark() = shot("D_winter_about_dark", dark = true, style = UiStyle.WINTER) { Settings(page = "About") }
    @Test fun winterLanguageDark() = shot("D_winter_language_dark", dark = true, style = UiStyle.WINTER) { Settings(page = "Language") }
    @Test fun winterTrafficDark() = shot("D_winter_traffic_dark", dark = true, style = UiStyle.WINTER) { Settings(page = "Traffic") }
    @Test fun winterShareAppDark() = shot("D_winter_shareapp_dark", dark = true, style = UiStyle.WINTER) { Settings(page = "ShareApp") }
    @Test fun winterBackupDark() = shot("D_winter_backup_dark", dark = true, style = UiStyle.WINTER) { Settings(page = "Backup") }
    @Test fun winterPersianLarge() = shot("D_winter_home_fa_large", dark = true, style = UiStyle.WINTER, language = "fa", fontScale = 2f) { Home(Fake.connected) }
    @Test fun winterTreeIcon() = shot("D_winter_tree_icon", dark = true, style = UiStyle.WINTER) { app.farvater.vpn.ui.components.AppIconImage(app.farvater.vpn.data.AppIcon.TREE, 160.dp) }

    @Test fun servicesCustomLight() = shot("C3_services_custom_light", dark = false, screen = true,
        act = { rule.onNodeWithText("Добавить или изменить адрес").performClick(); rule.mainClock.autoAdvance = true }) {
        app.farvater.vpn.ui.screens.ServiceSettings(serviceSettings().copy(serviceCustomUrl = "https://service.example.test/status")) {}
    }
    @Test fun servicesCustomPersianLarge() = shot("C3_services_custom_fa_large", dark = true, screen = true, language = "fa", fontScale = 2f,
        act = { rule.onNodeWithText("افزودن یا ویرایش نشانی").performClick(); rule.mainClock.autoAdvance = true }) {
        app.farvater.vpn.ui.screens.ServiceSettings(serviceSettings().copy(serviceCustomUrl = "https://service.example.test/status")) {}
    }

    @Test fun servicesSettingsLight() = shot("C3_services_settings_light", dark = false) { Settings(serviceSettings(), page = "Testing") }
    @Test fun servicesSettingsDark() = shot("C3_services_settings_dark", dark = true) { Settings(serviceSettings(), page = "Testing") }
    @Test fun servicesSettingsPersian() = shot("C3_services_settings_fa_large", dark = true, language = "fa", fontScale = 1.3f) { Settings(serviceSettings(), page = "Testing") }
    @Test fun servicesNodesLight() = shot("C4_services_nodes_light", dark = false) { Servers(serviceState()) }
    @Test fun servicesNodesDark() = shot("C4_services_nodes_dark", dark = true) { Servers(serviceState()) }

    @Test
    @Config(qualifiers = "ru-w320dp-h700dp-xxhdpi")
    fun servicesNarrowLarge() = shot("services_narrow_large", dark = true, fontScale = 2f, act = {
        rule.onNode(androidx.compose.ui.test.SemanticsMatcher.keyIsDefined(
            androidx.compose.ui.semantics.SemanticsActions.ScrollToIndex)).performScrollToKey("b22")
    }) { Servers(serviceState()) }

    @Test
    @Config(qualifiers = "ru-w320dp-h700dp-xxhdpi")
    fun sourcesQrNarrowLarge() = shot("sources_qr_narrow_large", dark = false, fontScale = 2f, act = {
        rule.onNodeWithText("Прочитать QR-код с изображения").performScrollTo()
    }) { Sources() }

    private fun serviceSettings() = Fake.state.settings.copy(serviceChecksEnabled = true,
        checkedServices = app.farvater.vpn.data.ServiceKind.entries.filter { it != app.farvater.vpn.data.ServiceKind.CUSTOM }.toSet())

    private fun serviceState(): UiState {
        val targets = app.farvater.vpn.data.ServiceChecks.targets(serviceSettings())
        val checks = Fake.nodes.flatMapIndexed { index, node -> targets.map { target ->
            app.farvater.vpn.data.ServiceChecks.key(Fake.state.netMode?.name ?: "ANY", node.id, target) to
                app.farvater.vpn.data.ServiceCheck(app.farvater.vpn.data.ServiceVerdict.entries[index % 3],
                    app.farvater.vpn.data.ServiceReason.PAGE, System.currentTimeMillis())
        } }.toMap()
        return Fake.state.copy(settings = serviceSettings(), serviceChecks = checks)
    }

    @Test fun backupLight() = shot("C1_backup_light", dark = false) { Backup() }
    @Test fun backupDark() = shot("C1_backup_dark", dark = true) { Backup() }
    @Test fun backupPreviewDoubleFont() = shot("C2_backup_preview_double", dark = true, screen = true, fontScale = 2f) { Backup(3 to 12) }
    @Test fun backupPreviewDoubleFontEnd() = shot("C2_backup_preview_double_end", dark = true, screen = true, fontScale = 2f,
        act = { rule.mainClock.autoAdvance = true; repeat(4) { rule.onNodeWithText("Читать дальше").performClick() } }) { Backup(3 to 12) }
    @Test fun backupPreviewDoubleFontLight() = shot("C2_backup_preview_double_light", dark = false, screen = true, fontScale = 2f) { Backup(3 to 12) }
    @Test fun backupPreviewPersianDouble() = shot("C2_backup_preview_fa_double", dark = true, screen = true, language = "fa", fontScale = 2f) { Backup(3 to 12) }
    @Test fun backupPreviewEnglishDouble() = shot("C2_backup_preview_en_double", dark = false, screen = true, language = "en", fontScale = 2f,
        act = { rule.onNodeWithText("Read more").assertExists() }) { Backup(3 to 12) }
    @Test fun iosTabsDoubleFont() = shot("I_ios_tabs_double", dark = true, fontScale = 2f) { Settings() }
    @Test fun backupPreviewPersianLarge() = shot("C2_backup_preview_fa_large", dark = true, screen = true, language = "fa", fontScale = 1.3f) { Backup(3 to 12) }

    @Test fun backupSecurityLight() = shot("C5_backup_security_light", dark = false, screen = true) { Backup(3 to 12, backupSecurityChanges()) }
    @Test fun backupSecurityDoubleEnd() = shot("C5_backup_security_double_end", dark = true, screen = true, fontScale = 2f,
        act = { rule.mainClock.autoAdvance = true; rule.onNodeWithText("Перенести настройки безопасности").performScrollTo() }) { Backup(3 to 12, backupSecurityChanges()) }
    @Test fun backupSecurityPersianDoubleEnd() = shot("C5_backup_security_fa_double_end", dark = true, screen = true, fontScale = 2f, language = "fa",
        act = { rule.mainClock.autoAdvance = true; rule.onNodeWithText("انتقال تنظیمات امنیتی").performScrollTo() }) { Backup(3 to 12, backupSecurityChanges()) }
    @Test fun backupSecurityEnglishDoubleEnd() = shot("C5_backup_security_en_double_end", dark = false, screen = true, fontScale = 2f, language = "en",
        act = { rule.mainClock.autoAdvance = true; rule.onNodeWithText("Transfer security settings").performScrollTo() }) { Backup(3 to 12, backupSecurityChanges()) }

    private fun backupSecurityChanges() = app.farvater.vpn.data.BackupSecurityChanges(
        addedBypassApps = setOf("org.example.browser", "org.example.chat"), safeMode = false,
        encryptedDns = false, autoUpdates = false, sendHwid = true, directRuServices = true)

    @Composable
    private fun Backup(preview: Pair<Int, Int>? = null, securityChanges: app.farvater.vpn.data.BackupSecurityChanges = app.farvater.vpn.data.BackupSecurityChanges()) = FarvaterFrame(tab = Tab.Settings, onTab = {}) { p ->
        androidx.compose.foundation.layout.Box(Modifier.padding(p)) {
            app.farvater.vpn.ui.ios.IosPushedPage(
                title = androidx.compose.ui.res.stringResource(app.farvater.vpn.R.string.backup_title),
                backTitle = androidx.compose.ui.res.stringResource(app.farvater.vpn.R.string.settings_title), onBack = {},
            ) {
                app.farvater.vpn.ui.screens.BackupPage(false, preview, {}, {}, {}, {}, securityChanges)
            }
        }
    }

    @OptIn(com.github.takahirom.roborazzi.ExperimentalRoborazziApi::class)
    @Test fun heldConnectIOSLight() = heldConnect(UiStyle.IOS, false)
    @Test fun heldConnectIOSDark() = heldConnect(UiStyle.IOS, true)
    @Test fun heldConnectMATERIALLight() = heldConnect(UiStyle.MATERIAL, false)
    @Test fun heldConnectMATERIALDark() = heldConnect(UiStyle.MATERIAL, true)
    @Test fun heldConnectROSKOMPOZORLight() = heldConnect(UiStyle.ROSKOMPOZOR, false)
    @Test fun heldConnectROSKOMPOZORDark() = heldConnect(UiStyle.ROSKOMPOZOR, true)
    @Test fun heldConnectSUMIELight() = heldConnect(UiStyle.SUMIE, false)
    @Test fun heldConnectSUMIEDark() = heldConnect(UiStyle.SUMIE, true)
    @Test fun heldConnectNOTHINGLight() = heldConnect(UiStyle.NOTHING, false)
    @Test fun heldConnectNOTHINGDark() = heldConnect(UiStyle.NOTHING, true)
    @Test fun heldConnectORIGINLight() = heldConnect(UiStyle.ORIGIN, false)
    @Test fun heldConnectORIGINDark() = heldConnect(UiStyle.ORIGIN, true)
    @Test fun heldConnectHYPERLight() = heldConnect(UiStyle.HYPER, false)
    @Test fun heldConnectHYPERDark() = heldConnect(UiStyle.HYPER, true)
    @Test fun heldConnectHARMONYLight() = heldConnect(UiStyle.HARMONY, false)
    @Test fun heldConnectHARMONYDark() = heldConnect(UiStyle.HARMONY, true)
    @Test fun heldConnectONEUILight() = heldConnect(UiStyle.ONEUI, false)
    @Test fun heldConnectONEUIDark() = heldConnect(UiStyle.ONEUI, true)
    @Test fun heldConnectOXYGENLight() = heldConnect(UiStyle.OXYGEN, false)
    @Test fun heldConnectOXYGENDark() = heldConnect(UiStyle.OXYGEN, true)
    @Test fun heldConnectWITCHLight() = heldConnect(UiStyle.WITCH, false)
    @Test fun heldConnectWITCHDark() = heldConnect(UiStyle.WITCH, true)
    @Test fun heldConnectWINTERLight() = heldConnect(UiStyle.WINTER, false)
    @Test fun heldConnectWINTERDark() = heldConnect(UiStyle.WINTER, true)
    @Test fun heldConnectCOLOROSLight() = heldConnect(UiStyle.COLOROS, false)
    @Test fun heldConnectCOLOROSDark() = heldConnect(UiStyle.COLOROS, true)

    private fun heldConnect(style: UiStyle, dark: Boolean) = shot(
        "K_held_${style.name.lowercase()}_${if (dark) "dark" else "light"}", dark = dark, style = style,
        act = { rule.onNodeWithContentDescription("Подключиться").performTouchInput { down(center) } },
    ) { Home(VpnState.Idle) }

    @Test fun beta8FlymeAppearanceChoicesLight() = shot("M_flyme_appearance_choices_light", dark = false, style = UiStyle.FLYME, act = { rule.mainClock.autoAdvance = true; rule.onNodeWithText("Flyme").performScrollTo(); rule.onRoot().performTouchInput { swipeUp(startY = height * 0.8f, endY = height * 0.55f) } }) { Settings(page = "Appearance") }
    @Test fun beta8FlymeAppearanceChoicesDark() = shot("M_flyme_appearance_choices_dark", dark = true, style = UiStyle.FLYME, act = { rule.mainClock.autoAdvance = true; rule.onNodeWithText("Flyme").performScrollTo(); rule.onRoot().performTouchInput { swipeUp(startY = height * 0.8f, endY = height * 0.55f) } }) { Settings(page = "Appearance") }
    @Test fun beta8FlymeNodesPersianLarge() = shot("M_flyme_nodes_fa_large", dark = true, style = UiStyle.FLYME, language = "fa", fontScale = 2f) { Servers() }
    @Test fun beta8FlymeTestingLarge() = shot("M_flyme_testing_large", dark = false, style = UiStyle.FLYME, fontScale = 2f) { Settings(page = "Testing") }
    @Test fun beta8FlymeIdleLight() = shot("M_flyme_idle_light", dark = false, style = UiStyle.FLYME) { Home(VpnState.Idle) }
    @Test fun beta8FlymeConnectedLight() = shot("M_flyme_connected_light", dark = false, style = UiStyle.FLYME) { Home(Fake.connected) }
    @Test fun beta8FlymeSearchingLight() = shot("M_flyme_searching_light", dark = false, style = UiStyle.FLYME) { Home(VpnState.Idle, Fake.state.copy(progress = TestProgress(3, 10, 2))) }
    @Test fun beta8FlymeErrorLight() = shot("M_flyme_error_light", dark = false, style = UiStyle.FLYME) { Home(VpnState.Failed("Узел не ответил", Fake.state.nodes.first())) }
    @Test fun beta8FlymeNodesLight() = shot("M_flyme_nodes_light", dark = false, style = UiStyle.FLYME) { Servers() }
    @Test fun beta8FlymeSourcesLight() = shot("M_flyme_sources_light", dark = false, style = UiStyle.FLYME) { Sources() }
    @Test fun beta8FlymeSettingsLight() = shot("M_flyme_settings_light", dark = false, style = UiStyle.FLYME) { Settings() }
    @Test fun beta8FlymeAppearanceLight() = shot("M_flyme_appearance_light", dark = false, style = UiStyle.FLYME) { Settings(page = "Appearance") }
    @Test fun beta8FlymeConnectionLight() = shot("M_flyme_connection_light", dark = false, style = UiStyle.FLYME) { Settings(page = "Connection") }
    @Test fun beta8FlymeSecurityLight() = shot("M_flyme_security_light", dark = false, style = UiStyle.FLYME) { Settings(page = "Security") }
    @Test fun beta8FlymeSubscriptionsLight() = shot("M_flyme_subscriptions_light", dark = false, style = UiStyle.FLYME) { Settings(page = "Subscriptions") }
    @Test fun beta8FlymeTestingLight() = shot("M_flyme_testing_light", dark = false, style = UiStyle.FLYME) { Settings(page = "Testing") }
    @Test fun beta8FlymeBackgroundLight() = shot("M_flyme_background_light", dark = false, style = UiStyle.FLYME) { Settings(page = "Background") }
    @Test fun beta8FlymeUpdatesLight() = shot("M_flyme_updates_light", dark = false, style = UiStyle.FLYME) { Settings(page = "Updates") }
    @Test fun beta8FlymeDocumentsLight() = shot("M_flyme_documents_light", dark = false, style = UiStyle.FLYME) { Settings(page = "Documents") }
    @Test fun beta8FlymeAboutLight() = shot("M_flyme_about_light", dark = false, style = UiStyle.FLYME) { Settings(page = "About") }
    @Test fun beta8FlymeLanguageLight() = shot("M_flyme_language_light", dark = false, style = UiStyle.FLYME) { Settings(page = "Language") }
    @Test fun beta8FlymeTrafficLight() = shot("M_flyme_traffic_light", dark = false, style = UiStyle.FLYME) { Settings(page = "Traffic") }
    @Test fun beta8FlymeShareAppLight() = shot("M_flyme_shareapp_light", dark = false, style = UiStyle.FLYME) { Settings(page = "ShareApp") }
    @Test fun beta8FlymeBackupLight() = shot("M_flyme_backup_light", dark = false, style = UiStyle.FLYME) { Settings(page = "Backup") }
    @Test fun beta8FlymeIdleDark() = shot("M_flyme_idle_dark", dark = true, style = UiStyle.FLYME) { Home(VpnState.Idle) }
    @Test fun beta8FlymeConnectedDark() = shot("M_flyme_connected_dark", dark = true, style = UiStyle.FLYME) { Home(Fake.connected) }
    @Test fun beta8FlymeSearchingDark() = shot("M_flyme_searching_dark", dark = true, style = UiStyle.FLYME) { Home(VpnState.Idle, Fake.state.copy(progress = TestProgress(3, 10, 2))) }
    @Test fun beta8FlymeErrorDark() = shot("M_flyme_error_dark", dark = true, style = UiStyle.FLYME) { Home(VpnState.Failed("Узел не ответил", Fake.state.nodes.first())) }
    @Test fun beta8FlymeNodesDark() = shot("M_flyme_nodes_dark", dark = true, style = UiStyle.FLYME) { Servers() }
    @Test fun beta8FlymeSourcesDark() = shot("M_flyme_sources_dark", dark = true, style = UiStyle.FLYME) { Sources() }
    @Test fun beta8FlymeSettingsDark() = shot("M_flyme_settings_dark", dark = true, style = UiStyle.FLYME) { Settings() }
    @Test fun beta8FlymeAppearanceDark() = shot("M_flyme_appearance_dark", dark = true, style = UiStyle.FLYME) { Settings(page = "Appearance") }
    @Test fun beta8FlymeConnectionDark() = shot("M_flyme_connection_dark", dark = true, style = UiStyle.FLYME) { Settings(page = "Connection") }
    @Test fun beta8FlymeSecurityDark() = shot("M_flyme_security_dark", dark = true, style = UiStyle.FLYME) { Settings(page = "Security") }
    @Test fun beta8FlymeSubscriptionsDark() = shot("M_flyme_subscriptions_dark", dark = true, style = UiStyle.FLYME) { Settings(page = "Subscriptions") }
    @Test fun beta8FlymeTestingDark() = shot("M_flyme_testing_dark", dark = true, style = UiStyle.FLYME) { Settings(page = "Testing") }
    @Test fun beta8FlymeBackgroundDark() = shot("M_flyme_background_dark", dark = true, style = UiStyle.FLYME) { Settings(page = "Background") }
    @Test fun beta8FlymeUpdatesDark() = shot("M_flyme_updates_dark", dark = true, style = UiStyle.FLYME) { Settings(page = "Updates") }
    @Test fun beta8FlymeDocumentsDark() = shot("M_flyme_documents_dark", dark = true, style = UiStyle.FLYME) { Settings(page = "Documents") }
    @Test fun beta8FlymeAboutDark() = shot("M_flyme_about_dark", dark = true, style = UiStyle.FLYME) { Settings(page = "About") }
    @Test fun beta8FlymeLanguageDark() = shot("M_flyme_language_dark", dark = true, style = UiStyle.FLYME) { Settings(page = "Language") }
    @Test fun beta8FlymeTrafficDark() = shot("M_flyme_traffic_dark", dark = true, style = UiStyle.FLYME) { Settings(page = "Traffic") }
    @Test fun beta8FlymeShareAppDark() = shot("M_flyme_shareapp_dark", dark = true, style = UiStyle.FLYME) { Settings(page = "ShareApp") }
    @Test fun beta8FlymeBackupDark() = shot("M_flyme_backup_dark", dark = true, style = UiStyle.FLYME) { Settings(page = "Backup") }
    @Test fun beta8FlymePersianLarge() = shot("M_flyme_home_fa_large", dark = true, style = UiStyle.FLYME, language = "fa", fontScale = 2f) { Home(Fake.connected) }

    private fun shot(
        name: String,
        dark: Boolean,
        screen: Boolean = false,
        material: Boolean = false,
        rkp: Boolean = false,
        sumie: Boolean = false,
        nothing: Boolean = false,
        style: UiStyle? = null,
        fontScale: Float = 1f,
        language: String? = null,
        witchDate: java.time.LocalDate = java.time.LocalDate.of(2026, 10, 28),
        act: (() -> Unit)? = null,
        content: @Composable () -> Unit,
    ) {
        org.robolectric.RuntimeEnvironment.setFontScale(fontScale)
        rule.mainClock.autoAdvance = false
        rule.setContent {
            val original = androidx.compose.ui.platform.LocalContext.current
            val registryOwner = requireNotNull(androidx.activity.compose.LocalActivityResultRegistryOwner.current)
            val originalConfiguration = androidx.compose.ui.platform.LocalConfiguration.current
            val configuration = androidx.compose.runtime.remember(originalConfiguration, language) {
                android.content.res.Configuration(originalConfiguration).apply {
                    if (language != null) setLocale(java.util.Locale.forLanguageTag(language))
                }
            }
            val context = androidx.compose.runtime.remember(original, configuration) {
                if (language == null) original else original.createConfigurationContext(configuration)
            }
            CompositionLocalProvider(
                app.farvater.vpn.ui.components.LocalWitchDate provides witchDate,
                androidx.activity.compose.LocalActivityResultRegistryOwner provides registryOwner,
                androidx.compose.ui.platform.LocalContext provides context,
                androidx.compose.ui.platform.LocalConfiguration provides configuration,
                androidx.compose.ui.platform.LocalLayoutDirection provides if (configuration.layoutDirection == 1) androidx.compose.ui.unit.LayoutDirection.Rtl else androidx.compose.ui.unit.LayoutDirection.Ltr,
            ) {
            FarvaterTheme(
                darkTheme = dark,
                style = style ?: when {
                    rkp -> UiStyle.ROSKOMPOZOR
                    sumie -> UiStyle.SUMIE
                    nothing -> UiStyle.NOTHING
                    material -> UiStyle.MATERIAL
                    else -> UiStyle.IOS
                },
                dynamicColor = false,
            ) {
                CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale)) { content() }
            }
        }
        }
        rule.mainClock.advanceTimeBy(1_500)
        if (act != null) {
            act()
            rule.waitForIdle()
            rule.mainClock.advanceTimeBy(1_500)
        }
        val path = "${System.getProperty("farvater.screenshotDir", "build/outputs/roborazzi")}/$name.png"
        if (screen) captureScreenRoboImage(path) else rule.onRoot().captureRoboImage(path)
    }

    private fun longPressNode() {
        rule.onAllNodesWithText("Санкт-Петербург, Selectel")[0].performTouchInput { longClick() }
    }

    @Composable
    private fun Home(vpn: VpnState, state: UiState = Fake.state) = FarvaterFrame(tab = Tab.Home, onTab = {}) { p ->
        androidx.compose.foundation.layout.Box(Modifier.padding(p)) {
            HomeScreen(
                state = state, vpn = vpn, traffic = { Fake.traffic }, history = { Fake.history },
                onToggle = {}, onFindWorking = {}, onCancelTest = {}, onOpenServers = {},
            )
        }
    }

    @Composable
    private fun Share(split: Boolean = false) = FarvaterFrame(tab = Tab.Settings, onTab = {}) { p ->
        androidx.compose.foundation.layout.Box(Modifier.padding(p)) {
            app.farvater.vpn.ui.ios.IosPushedPage(
                title = androidx.compose.ui.res.stringResource(app.farvater.vpn.R.string.share_app),
                backTitle = androidx.compose.ui.res.stringResource(app.farvater.vpn.R.string.settings_title), onBack = {},
            ) {
                app.farvater.vpn.ui.screens.ShareAppContent(
                    architectures = if (split) null else listOf("arm64-v8a"), preparing = false,
                    error = if (split) androidx.compose.ui.res.stringResource(app.farvater.vpn.R.string.share_apk_split) else null,
                    onShare = {},
                )
            }
        }
    }

    @Composable
    private fun Traffic() = FarvaterFrame(tab = Tab.Settings, onTab = {}) { p ->
        val today = java.time.LocalDate.of(2026, 10, 28)
        val days = (29 downTo 0).map { app.farvater.vpn.data.DayTraffic(today.minusDays(it.toLong()).toEpochDay(), ((it * 37L + 13) % 200) * 8_000_000) }
        androidx.compose.foundation.layout.Box(Modifier.padding(p)) {
            SettingsScreen(settings = Fake.state.settings.copy(uiStyle = LocalUiStyle.current), onChange = {}, onOpenDocument = {},
                pageName = "Traffic", onPageName = {}, trafficHistory = days, trafficToday = today)
        }
    }

    @Composable
    private fun Servers(state: UiState = Fake.state) = FarvaterFrame(tab = Tab.Servers, onTab = {}) { p ->
        androidx.compose.foundation.layout.Box(Modifier.padding(p)) {
            ServersScreen(
                state = state, onSelect = {}, onTestAll = {}, onCancelTest = {},
                onDeleteManual = {}, onCopied = {}, onTestSource = {},
            )
        }
    }

    private fun catalogFailureState() = Fake.state.copy(sources = Fake.state.sources.filter { it.community }.take(1).map {
        it.copy(nodeCount = 0, error = "Unavailable", networkUnavailable = true, loading = false, enabled = true)
    })

    @Composable
    private fun Sources(state: UiState = Fake.state) = FarvaterFrame(tab = Tab.Sources, onTab = {}) { p ->
        androidx.compose.foundation.layout.Box(Modifier.padding(p)) {
            SourcesScreen(
                state = state, onRefresh = {}, onToggle = { _, _ -> }, onAddSubscription = {},
                onPaste = {}, onRemoveUserSource = {}, onEnableCommunity = {},
            )
        }
    }

    @Composable
    private fun Settings(settings: AppSettings = Fake.state.settings, page: String? = null) = FarvaterFrame(tab = Tab.Settings, onTab = {}) { p ->
        androidx.compose.foundation.layout.Box(Modifier.padding(p)) {
            SettingsScreen(settings = settings.copy(uiStyle = LocalUiStyle.current), onChange = {}, onOpenDocument = {},
                pageName = page, onPageName = if (page == null) null else ({}))
        }
    }
}

private object Fake {
    private fun node(id: String, name: String, protocol: Protocol, params: Map<String, String>, source: String) =
        ProxyNode(id, protocol, name, "203.0.113.${id.length * 7}", 443, "secret", params, "vless://$id", source)

    private val reality = mapOf("security" to "reality", "type" to "tcp")
    val nodes = listOf(
        node("a1", "🇷🇺 Москва, VK Cloud", Protocol.VLESS, reality, "kfwl-wl"),
        node("b22", "🇷🇺 Санкт-Петербург, Selectel", Protocol.VLESS, reality + ("type" to "xhttp"), "zieng2-universal"),
        node("c333", "🇫🇮 Хельсинки", Protocol.VLESS, mapOf("security" to "tls", "type" to "ws"), "rjsxrd-bypass"),
        node("d4444", "🇳🇱 Амстердам", Protocol.TROJAN, mapOf("security" to "tls"), "rkp-wl"),
        node("e55555", "🇩🇪 Франкфурт, Join Telegram @SolVPN", Protocol.VMESS, mapOf("type" to "ws"), "rjsxrd-bypass"),
        node("f666666", "🇹🇷 Стамбул", Protocol.SHADOWSOCKS, mapOf("method" to "chacha20-ietf-poly1305"), "manual"),
        node("g7777777", "🇰🇿 Алматы", Protocol.VLESS, mapOf("security" to "none"), "rkp-wl"),
        node("h88888888", "🇺🇸 Нью-Йорк", Protocol.VLESS, reality + ("type" to "grpc"), "rkp-wl"),
    )
    val results = mapOf(
        "a1" to TestResult("a1", 84, TestMethod.REAL),
        "b22" to TestResult("b22", 142, TestMethod.REAL),
        "c333" to TestResult("c333", 388, TestMethod.REAL),
        "d4444" to TestResult("d4444", 912, TestMethod.REAL),
        "e55555" to TestResult("e55555", 96, TestMethod.TCP),
        "g7777777" to TestResult("g7777777", -1, TestMethod.REAL),
    )
    private fun source(
        id: String, title: String, author: String, license: String, count: Int,
        error: String? = null, mode: SourceMode = SourceMode.WHITE, announce: String? = null,
    ) =
        SourceUi(
            id = id, title = title, author = author, license = license, homepage = "https://example.org",
            description = "Белые списки, проверенные подсети. Обновляется раз в час.", community = true,
            enabled = error == null, nodeCount = count, updatedAt = System.currentTimeMillis() - 23 * 60_000,
            error = error, loading = false, mode = mode, inMode = mode.fits(NetMode.WHITE), announce = announce,
        )
    val sources = listOf(
        source("zieng2-universal", "WL Universal", "zieng2", "не указана", 85),
        source("rjsxrd-bypass", "rjsxrd", "whoahaow", "MIT", 475, announce = "t.me/rjsxrd · 475 configs · last update: 14:27 05/10/2026"),
        source(
            "rkp-wl", "РКП: белые списки", "@RKP_channel", "не указана", 64,
            announce = "⚠️ - Конфиг без шифрования трафика.\n🏴 - Конфиг с неизвестным выходным трафиком.",
        ),
        source("rkp-bl", "РКП: чёрные списки", "@RKP_channel", "не указана", 112, mode = SourceMode.BLACK),
        source("kfwl-wl", "KfWL: белые списки", "@qkfwl", "не указана", 20),
        source("kfwl-bl", "KfWL: чёрные списки", "@qkfwl", "не указана", 94, mode = SourceMode.BLACK, announce = "тг: @kfwlrus | BlackList"),
        source("bunker-wl", "Бункер Кота: белые списки", "@K0TLUX", "не указана", 36),
        source("bunker-bl", "Бункер Кота: чёрные списки", "@K0TLUX", "не указана", 140, mode = SourceMode.BLACK),
        SourceUi(
            id = "user-1", title = "sub.example.net", author = "ваша подписка", license = "",
            homepage = "https://sub.example.net/abc", description = "https://sub.example.net/abc", community = false,
            enabled = true, nodeCount = 12, updatedAt = System.currentTimeMillis() - 3 * 3_600_000, error = null, loading = false,
            intervalHours = 3,
            usage = Usage(used = 25_876_000_000, total = 0, expire = 1_830_297_600),
            announce = "Если узел не работает, выберите другую локацию.\n🐌 нескоростной, 🟩 для торрентов",
        ),
    )
    val state = UiState(
        settings = AppSettings(onboardingDone = true, communityEnabled = true, acceptedLegalVersion = 1),
        sources = sources,
        nodes = nodes,
        results = results,
        selectedId = "a1",
        netMode = NetMode.WHITE,
        detectedMode = NetMode.WHITE,
    )
    val connected = VpnState.Connected(nodes[0], System.currentTimeMillis() - 754_000)
    val traffic = Traffic(upBps = 18_400, downBps = 1_240_000, upTotal = 4_200_000, downTotal = 96_000_000, today = 1_380_000_000)
    val history = listOf(120, 340, 900, 1500, 1200, 800, 1900, 2400, 2100, 1300, 1600, 2200, 2600, 1800, 1240)
        .map { it * 1000L }
}
