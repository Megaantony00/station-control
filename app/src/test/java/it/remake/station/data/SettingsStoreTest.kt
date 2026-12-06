package it.remake.station.data

import org.junit.Assert.assertEquals
import org.junit.Test

class SettingsStoreTest {

    @Test
    fun `host normalization adds scheme and trims slash`() {
        assertEquals("http://192.168.1.2", RouterSettings.normalizeHost("192.168.1.2"))
        assertEquals("http://192.168.1.1", RouterSettings.normalizeHost("http://192.168.1.1/"))
        assertEquals(
            "http://vodafone.station",
            RouterSettings.normalizeHost("  http://vodafone.station  "),
        )
    }

    @Test
    fun `host normalization keeps https and host only`() {
        assertEquals(
            "https://station.example.test",
            RouterSettings.normalizeHost("https://station.example.test/path"),
        )
    }

    @Test
    fun `empty scheme is rejected`() {
        assertEquals("", RouterSettings.normalizeHost(""))
        assertEquals("", RouterSettings.normalizeHost("http://"))
        assertEquals("", RouterSettings.normalizeHost("https:///"))
    }
}
