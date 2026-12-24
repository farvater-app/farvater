package app.farvater.vpn

import android.app.Application
import android.content.ClipboardManager
import androidx.test.core.app.ApplicationProvider
import app.farvater.vpn.ui.screens.copySensitiveText
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [26, 35], application = Application::class)
class SensitiveClipboardTest {
    @Test fun markPrivateValuesWithoutChangingTheirContents() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        app.copySensitiveText("example")
        val clip = app.getSystemService(ClipboardManager::class.java).primaryClip!!
        assertEquals("example", clip.getItemAt(0).text)
        assertTrue(clip.description.extras!!.getBoolean("android.content.extra.IS_SENSITIVE"))
    }
}
