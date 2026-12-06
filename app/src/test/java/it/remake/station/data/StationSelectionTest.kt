package it.remake.station.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class StationSelectionTest {

    private fun profile(id: String) = StationProfile(
        id = id,
        name = id,
        host = "http://192.168.1.${id.last()}",
    )

    private fun device(ip: String, online: Boolean = true, connection: DeviceConnection = DeviceConnection.WIFI) = HomeDevice(
        online = online,
        kind = "laptop",
        name = "Device",
        mac = "AA:BB:CC:DD:EE:FF",
        ip = ip,
        ipv6 = null,
        band = null,
        connection = connection,
    )

    @Test
    fun picksStationThatListsLocalIp() {
        val first = profile("1")
        val second = profile("2")
        val match = profileForLocalIp(
            setOf("192.168.1.20"),
            listOf(
                first to listOf(device("192.168.1.9")),
                second to listOf(device("192.168.1.20")),
            ),
        )
        assertEquals(second, match)
    }

    @Test
    fun ignoresOfflineEntries() {
        val match = profileForLocalIp(
            setOf("192.168.1.20"),
            listOf(profile("2") to listOf(device("192.168.1.20", online = false))),
        )
        assertNull(match)
    }

    @Test
    fun ignoresEthernetEntriesFromTheOtherStation() {
        val match = profileForLocalIp(
            setOf("192.168.1.15"),
            listOf(
                profile("1") to listOf(device("192.168.1.15")),
                profile("2") to listOf(
                    device("192.168.1.15", connection = DeviceConnection.ETHERNET),
                ),
            ),
        )
        assertEquals(profile("1"), match)
    }

    @Test
    fun noLocalIpKeepsActiveProfile() {
        assertNull(profileForLocalIp(emptySet(), listOf(profile("2") to listOf(device("192.168.1.20")))))
    }

    @Test
    fun lanViewPrefersWifiClientOverUplinkEthernet() {
        val entries = listOf(
            StationDevice("Station 1", device("192.168.1.16", connection = DeviceConnection.ETHERNET)),
            StationDevice("Station 2", device("192.168.1.16", connection = DeviceConnection.WIFI)),
        )

        val merged = mergeLanDevices(entries)

        assertEquals(1, merged.size)
        assertEquals("Station 2", merged.first().station)
        assertEquals(DeviceConnection.WIFI, merged.first().device.connection)
    }

    @Test
    fun lanViewKeepsWiredDeviceFromItsStation() {
        val entries = listOf(
            StationDevice("Station 1", device("192.168.1.20", connection = DeviceConnection.ETHERNET)),
        )

        val merged = mergeLanDevices(entries)

        assertEquals(1, merged.size)
        assertEquals("Station 1", merged.first().station)
        assertEquals(DeviceConnection.ETHERNET, merged.first().device.connection)
    }
}
