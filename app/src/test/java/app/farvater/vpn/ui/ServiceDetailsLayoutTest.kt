package app.farvater.vpn.ui

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import android.content.res.Configuration
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import app.farvater.vpn.data.*
import app.farvater.vpn.ui.components.ServiceCheckDetails
import app.farvater.vpn.ui.ios.IosSection
import app.farvater.vpn.ui.theme.FarvaterTheme
import java.io.File
import java.util.Locale
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "ru-w320dp-h640dp", application = Application::class)
class ServiceDetailsLayoutTest {
    @get:Rule val rule = createComposeRule()

    @Test fun atDoubleFontDifferentVerdictsKeepTheirColumnsOnANarrowScreen() {
        val now = System.currentTimeMillis()
        val targets = ServiceChecks.builtIn
        val success = mutableStateOf(true)
        rule.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, 2f)) {
                FarvaterTheme {
                    val verdict = if (success.value) ServiceVerdict.RESPONDED else ServiceVerdict.UNKNOWN
                    val checks = targets.associate { ServiceChecks.key("ANY", "node", it) to ServiceCheck(verdict, ServiceReason.NETWORK, now) }
                    app.farvater.vpn.ui.components.ServiceBadges("node", "ANY", targets, checks, now)
                }
            }
        }
        fun boxes() = listOf("Gemini", "ChatGPT", "Claude", "YouTube", "Telegram", "TikTok").map {
            rule.onNode(hasContentDescription(it, substring = true), useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        }
        val before = boxes()
        org.junit.Assert.assertTrue(before.all { it.width > 0 && it.height > 0 })
        org.junit.Assert.assertTrue(before.map { it.top }.distinct().size > 1)
        rule.runOnIdle { success.value = false }
        org.junit.Assert.assertEquals(before, boxes())
    }

    @Test fun reasonsRemainReadableInEveryStyleThemeAndLanguageAtLargeFont() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val contexts = listOf("ru", "en", "fa").associateWith { language ->
            app.createConfigurationContext(Configuration(app.resources.configuration).apply {
                setLocale(Locale.forLanguageTag(language))
            })
        }
        val style = mutableStateOf(UiStyle.IOS)
        val dark = mutableStateOf(false)
        val language = mutableStateOf("ru")
        val scale = mutableStateOf(1f)
        val now = System.currentTimeMillis()
        val reasons = listOf(ServiceReason.CORE, ServiceReason.TIMEOUT, ServiceReason.CHALLENGE, ServiceReason.UNEXPECTED,
            ServiceReason.NETWORK, ServiceReason.INCOMPLETE)
        val checks = ServiceChecks.builtIn.zip(reasons).associate { (target, reason) ->
            ServiceChecks.key("ANY", "node", target) to ServiceCheck(ServiceVerdict.UNKNOWN, reason, now)
        }
        lateinit var view: View
        rule.setContent {
            view = LocalView.current
            val context = contexts.getValue(language.value)
            CompositionLocalProvider(
                LocalContext provides context,
                LocalConfiguration provides context.resources.configuration,
                LocalLayoutDirection provides if (language.value == "fa") LayoutDirection.Rtl else LayoutDirection.Ltr,
                LocalDensity provides Density(LocalDensity.current.density, scale.value),
            ) {
                FarvaterTheme(style = style.value, darkTheme = dark.value, dynamicColor = false) {
                    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                        IosSection {
                            Column(Modifier.padding(16.dp)) {
                                ServiceCheckDetails("node", "ANY", ServiceChecks.builtIn, checks, now)
                            }
                        }
                    }
                }
            }
        }
        val directory = File(System.getProperty("farvater.screenshotDir"), "service-details").apply { mkdirs() }
        for (ui in UiStyle.entries) for (night in listOf(false, true)) for (locale in contexts.keys) {
            for (font in listOf(1f, 2f)) {
                rule.runOnIdle { style.value = ui; dark.value = night; language.value = locale; scale.value = font }
                for (target in ServiceChecks.builtIn) {
                    val name = when (target.kind) {
                        ServiceKind.GEMINI -> "Gemini"
                        ServiceKind.CHATGPT -> "ChatGPT"
                        ServiceKind.CLAUDE -> "Claude"
                        ServiceKind.YOUTUBE -> "YouTube"
                        ServiceKind.TELEGRAM -> "Telegram"
                        ServiceKind.TIKTOK -> "TikTok"
                        ServiceKind.CUSTOM -> error("Expected a built-in service")
                    }
                    val node = rule.onNode(hasText(name, substring = true))
                    node.performScrollTo().assertIsDisplayed()
                    val layouts = mutableListOf<TextLayoutResult>()
                    node.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
                    val layout = layouts.single()
                    assertFalse("$ui/$night/$locale/$font/$name: size=${layout.size} width=${layout.didOverflowWidth} height=${layout.didOverflowHeight} lines=${layout.lineCount} constraints=${layout.layoutInput.constraints}", layout.hasVisualOverflow)
                }
                if (font == 1f && locale in listOf("ru", "fa")) {
                    rule.onNode(hasText("Gemini", substring = true)).performScrollTo()
                    rule.runOnIdle {
                        val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
                        view.draw(Canvas(bitmap))
                        File(directory, "$ui-$night-$locale.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
                        bitmap.recycle()
                    }
                }
            }
        }
    }
}
