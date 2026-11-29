package app.zefy.data

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdateManifestTest {
    @Test
    fun manifestMustTargetTheInstalledApplication() {
        val zefy = UpdateInfo(
            applicationId = "app.zefy",
            versionCode = 10034,
            versionName = "1.0.34",
        )

        assertTrue(zefy.isForApplication("app.zefy"))
        assertFalse(zefy.isForApplication("app.farvater"))
    }

    @Test
    fun legacyManifestWithoutApplicationIdIsRejected() {
        val legacy = UpdateInfo(
            versionCode = 10033,
            versionName = "1.0.33",
        )

        assertFalse(legacy.isForApplication("app.zefy"))
    }
}
