package it.remake.station.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class FullBackupCodecTest {

    private val data = FullBackupData(
        settings = RouterSettings(
            host = "http://192.168.1.1",
            remoteHost = "https://example.test",
            username = "admin",
            password = "segreta",
            mode = ProfileMode.HOME,
            theme = ThemeMode.DARK,
            updateUrl = "https://example.test/update.json",
            biometricEnabled = false,
        ),
        profiles = listOf(
            StationProfile(
                id = "station-1",
                name = "Station 1",
                host = "http://192.168.1.1",
                username = "admin",
                password = "segreta",
            ),
            StationProfile(
                id = "station-2",
                name = "Station 2",
                host = "http://192.168.1.2",
                username = "admin2",
                password = "segreta2",
            ),
        ),
        multiStation = true,
        activeProfileId = "station-2",
        customHosts = listOf("http://192.168.1.50", "https://station.example.test"),
        aliases = mapOf("AA:BB:CC:DD:EE:FF" to "Tablet"),
        kinds = mapOf("AA:BB:CC:DD:EE:FF" to "tablet"),
        blocked = listOf(MacRule("Bloccato", "11:22:33:44:55:66")),
    )

    @Test
    fun `encrypted backup round trips`() {
        val encoded = FullBackupCodec.encode(data, "password-sicura")
        val decoded = FullBackupCodec.decode(encoded, "password-sicura")

        assertEquals(data.settings, decoded.settings)
        assertEquals(data.profiles, decoded.profiles)
        assertEquals(data.multiStation, decoded.multiStation)
        assertEquals(data.activeProfileId, decoded.activeProfileId)
        assertEquals(data.customHosts, decoded.customHosts)
        assertEquals(data.aliases, decoded.aliases)
        assertEquals(data.kinds, decoded.kinds)
        assertEquals(data.blocked, decoded.blocked)
    }

    @Test
    fun `wrong password is rejected`() {
        val encoded = FullBackupCodec.encode(data, "password-sicura")

        assertThrows(IllegalStateException::class.java) {
            FullBackupCodec.decode(encoded, "password-sbagliata")
        }
    }

    @Test
    fun `short password is rejected`() {
        assertThrows(IllegalArgumentException::class.java) {
            FullBackupCodec.encode(data, "corta")
        }
    }

    @Test
    fun `tampered ciphertext is rejected`() {
        val encoded = FullBackupCodec.encode(data, "password-sicura")
        val tampered = encoded.replace("\"ct\": \"", "\"ct\": \"AA")

        assertThrows(Exception::class.java) {
            FullBackupCodec.decode(tampered, "password-sicura")
        }
    }
}
