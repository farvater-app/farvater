package app.farvater.vpn.data

import app.farvater.vpn.BuildConfig
import org.junit.Assert.*
import org.junit.Test

class UpdateManifestTest {
    @Test
    fun onlyTheInstalledApplicationCanReceiveUpdates() {
        assertEquals("farvater.app", BuildConfig.APPLICATION_ID)
        val info = UpdateInfo(versionCode = 10036, versionName = "1.0.36", applicationId = BuildConfig.APPLICATION_ID)
        assertTrue(info.isForApplication(BuildConfig.APPLICATION_ID))
        for (oldId in listOf("", "app.farvater", "app.legacy", "app.farvater.vpn")) {
            assertFalse(info.copy(applicationId = oldId).isForApplication(BuildConfig.APPLICATION_ID))
            assertFalse(info.isForApplication(oldId))
        }
    }
}
