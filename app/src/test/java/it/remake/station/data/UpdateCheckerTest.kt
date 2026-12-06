package it.remake.station.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class UpdateCheckerTest {

    private val hash = "a".repeat(64)

    @Test
    fun `notes are cumulative from installed version`() {
        val manifest = """
            {
              "versionCode": 60,
              "versionName": "1.10.0",
              "apk": "https://example.test/app.apk",
              "sha256": "$hash",
              "notes": "solo ultima",
              "releases": [
                {"versionCode": 60, "versionName": "1.10.0", "notes": "Note 1.10"},
                {"versionCode": 59, "versionName": "1.9.6", "notes": "Note 1.9.6"},
                {"versionCode": 58, "versionName": "1.9.5", "notes": "Note 1.9.5"},
                {"versionCode": 57, "versionName": "1.9.4", "notes": "Note 1.9.4"}
              ]
            }
        """.trimIndent()

        val info = UpdateChecker.parseManifest(manifest, currentVersionCode = 57)

        assertEquals(60, info.versionCode)
        assertEquals(
            "1.10.0\nNote 1.10\n\n1.9.6\nNote 1.9.6\n\n1.9.5\nNote 1.9.5",
            info.notes,
        )
        assertEquals(hash, info.sha256)
    }

    @Test
    fun `notes fall back to top level when releases are absent`() {
        val manifest = """
            {
              "versionCode": 60,
              "versionName": "1.10.0",
              "apk": "https://example.test/app.apk",
              "sha256": "$hash",
              "notes": "Note semplici"
            }
        """.trimIndent()

        val info = UpdateChecker.parseManifest(manifest, currentVersionCode = 59)

        assertEquals("Note semplici", info.notes)
    }

    @Test
    fun `hex conversion does not sign extend bytes`() {
        val bytes = byteArrayOf(0x00, 0x7f, 0x80.toByte(), 0xff.toByte())
        assertEquals("007f80ff", UpdateChecker.toHex(bytes))
    }

    @Test
    fun `legacy manifest without sha256 can still be checked`() {
        val manifest = """
            {
              "versionCode": 60,
              "versionName": "1.10.0",
              "apk": "https://example.test/app.apk"
            }
        """.trimIndent()

        val info = UpdateChecker.parseManifest(manifest, currentVersionCode = 59)

        assertEquals("", info.sha256)
    }

    @Test
    fun `manifest with malformed sha256 is rejected`() {
        val manifest = """
            {
              "versionCode": 60,
              "versionName": "1.10.0",
              "apk": "https://example.test/app.apk",
              "sha256": "non-un-hash"
            }
        """.trimIndent()

        assertThrows(IllegalArgumentException::class.java) {
            UpdateChecker.parseManifest(manifest, currentVersionCode = 59)
        }
    }
}
