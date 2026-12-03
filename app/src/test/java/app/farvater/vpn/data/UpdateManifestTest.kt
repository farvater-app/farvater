package app.farvater.vpn.data

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdateManifestTest {
    @Test
    fun manifestMustTargetTheInstalledApplication() {
        val zefy = UpdateInfo(
            applicationId = "app.farvater.vpn",
            versionCode = 10034,
            versionName = "1.0.34",
        )

        assertTrue(zefy.isForApplication("app.farvater.vpn"))
        assertFalse(zefy.isForApplication("app.farvater"))
    }

    @Test
    fun legacyManifestWithoutApplicationIdIsRejected() {
        val legacy = UpdateInfo(
            versionCode = 10033,
            versionName = "1.0.33",
        )

        assertFalse(legacy.isForApplication("app.farvater.vpn"))
    }
}
