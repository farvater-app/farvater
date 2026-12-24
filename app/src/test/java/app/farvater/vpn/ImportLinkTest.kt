package app.farvater.vpn

import app.farvater.vpn.net.ImportLink
import org.junit.Assert.*
import org.junit.Test

class ImportLinkTest {
    @Test fun normalizeOnlyTheSchemeAndKeepSubscriptionDataIntact() {
        val url = "https://example.test/AbC?token=ZyX%2F"
        assertEquals(url, ImportLink.sanitize(url.replace("https", "Https")))
        assertNull(ImportLink.subscriptionUrl("https://example.test/a\tb"))
        assertNull(ImportLink.sanitize("HTTPS://localhost/test"))
        assertNull(ImportLink.sanitize("https://example.test/\nhttps://second.test/"))
    }
}
