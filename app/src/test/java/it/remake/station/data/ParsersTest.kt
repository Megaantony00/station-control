package it.remake.station.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ParsersTest {

    @Test
    fun portForwardParsesServiceRule() {
        val json = """
            [{"data":"service","onoff":"1","name":"","protocol":"udp","type":"2",
              "lan_port":"3000-3010","public_port":"3000-3010","device_ip":"192.168.1.20"}]
        """.trimIndent()
        val rules = PortForwardRule.parse(json)
        assertEquals(1, rules.size)
        assertEquals("udp", rules[0].protocol)
        assertEquals("3000-3010", rules[0].publicPort)
        assertEquals("3000-3010", rules[0].localPort)
        assertEquals("192.168.1.20", rules[0].deviceIp)
        assertEquals("2", rules[0].typeCode)
        assertTrue(PortForwardRule.validPort("59999"))
        assertTrue(PortForwardRule.validPort("3000-3010"))
        assertFalse(PortForwardRule.validPort("0"))
        assertFalse(PortForwardRule.validPort("70000"))
        assertTrue(PortForwardRule.validIp("192.168.1.2"))
        assertFalse(PortForwardRule.validIp("192.168.1.999"))
    }

    @Test
    fun securityParsesFirewallAndUpnp() {
        val firewall = """[{"firewallContent":"1"},{"firewallAllowPing":"0"}]"""
        val upnp = """[{"upnp":"1"}]"""
        val security = SecuritySettings.parse(firewall, upnp)
        assertTrue(security.firewallEnabled)
        assertFalse(security.allowPing)
        assertTrue(security.upnpEnabled)
    }

    @Test
    fun bandSteeringParsesStateAndList() {
        val state = """[{"band_steering_enable":"1"},{"macOnOff":"1"}]"""
        val list = """[{"name":"PC","mac":"AA:BB:CC:DD:EE:FF"}]"""
        val info = BandSteeringInfo.parse(state, list)
        assertTrue(info.enabled)
        assertTrue(info.macEnabled)
        assertEquals(1, info.devices.size)
        assertEquals("AA:BB:CC:DD:EE:FF", info.devices[0].mac)
    }

    @Test
    fun scheduleParsesFunctionAndRules() {
        val state = """[{"schedule_function":"1"},{"schedule_wifi":"0"}]"""
        val plan = """
            [{"name":"Test","schedule_day":"402012,402013","schedule_foem":"08:00",
              "schedule_to":"18:00","status":"1","timeframe":"700007"}]
        """.trimIndent()
        val info = WifiScheduleInfo.parse(state, plan)
        assertTrue(info.enabled)
        assertEquals(1, info.rules.size)
        assertEquals(listOf("402012", "402013"), info.rules[0].days)
        assertEquals("08:00", info.rules[0].from)
        assertEquals("18:00", info.rules[0].to)
        assertTrue(info.rules[0].enabled)
    }

    @Test
    fun backupRoundTripKeepsLocalSettings() {
        val aliases = mapOf("AA:BB" to "Salotto")
        val kinds = mapOf("AA:BB" to "speaker")
        val blocked = listOf(MacRule("Tablet", "CC:DD"))
        val json = AppBackupCodec.encode(aliases, kinds, blocked)
        val backup = AppBackupCodec.decode(json)
        assertEquals(aliases, backup.aliases)
        assertEquals(kinds, backup.kinds)
        assertEquals(1, backup.blocked.size)
        assertEquals("CC:DD", backup.blocked[0].mac)
    }

    @Test
    fun legacyKindsAreNormalized() {
        assertEquals("iot", normalizeKind("clima"))
        assertEquals("iot", normalizeKind("telecamera"))
        assertEquals("printer", normalizeKind("stampante"))
        assertEquals("tablet", normalizeKind("tablet"))
        assertEquals("smartphone", normalizeKind("phone"))
    }

    @Test
    fun securityIncludesDosRules() {
        val firewall = """
            [{"firewallContent":"1"},{"DoS":"1"},{"system_icmp":"1"},
             {"system_icmp_text":"150"},{"ip_icmp":"0"},{"udp_bomb":"1"}]
        """.trimIndent()
        val security = SecuritySettings.parse(firewall, "[]")
        assertTrue(security.dos.enabled)
        assertEquals(13, security.dos.rules.size)
        assertTrue(security.dos.rules.first { it.key == "system_icmp" }.enabled)
        assertEquals("150", security.dos.rules.first { it.key == "system_icmp" }.threshold)
        assertFalse(security.dos.rules.first { it.key == "ip_icmp" }.enabled)
    }

    @Test
    fun eventLogMergesSortsAndMapsCategory() {
        val all = """
            [{"date":"11-17-2026","time":"10:00","logdetails":"Boot","category":"606004","error":"0"},
             {"date":"11-18-2026","time":"09:00","logdetails":"WAN up","category":"606005","error":"1"}]
        """.trimIndent()
        val errors = """
            [{"date":"11-18-2026","time":"09:00","logdetails":"WAN up","category":"606005","error":"1"}]
        """.trimIndent()
        val entries = EventLogEntry.parse(all, errors)
        assertEquals(2, entries.size)
        assertEquals("WAN up", entries[0].details)
        assertEquals("WAN", entries[0].categoryLabel)
        assertTrue(entries[0].error)
        assertEquals("17/11/2026", entries[1].dateLabel)
    }

    @Test
    fun wpsParsesStateAndSuperWifi() {
        val wps = """
            [{"wps_not_supported":"0"},{"wps_24g_onoff":"1"},{"wps_5g_onoff":"0"},
             {"wps_applied_to":"guest"},{"wifi_disabled":"0"},{"wps_pbc_enable":"1"}]
        """.trimIndent()
        val state = WpsState.parse(wps, """[{"super_wifi_enable":"0"}]""")
        assertTrue(state.supported)
        assertTrue(state.enabled)
        assertEquals("guest", state.appliedTo)
        assertFalse(state.superWifiActive)
        assertTrue(state.pbcEnabled)
    }

    @Test
    fun dnsParsesAutoAndManual() {
        val auto = DnsSettings.parse("[]", null)
        assertTrue(auto.auto)
        val manual = DnsSettings.parse(
            """[{"secure_dns_enable":"0"},{"configure_dns_enable":"1"},
                {"ip4_pri_dns_addr":"1.1.1.1"},{"ip4_sec_dns_addr":"8.8.8.8"}]""",
            null,
        )
        assertFalse(manual.auto)
        assertTrue(manual.configureAll)
        assertEquals("1.1.1.1", manual.ip4Primary)
    }

    @Test
    fun accessControlRoundTripsKnownFields() {
        val json = """
            [{"enable":"1","name":"Test","order":"1","policy":"deny","interface":"lan",
              "protocol":"ipv4","data_direction":"input","ip_protocol":"tcp",
              "source_ip":"192.0.2.1","source_mask":"","source_port_range":"80-80",
              "destination_ip":"","destination_mask":"","destination_port_range":"0-0",
              "tos_range":"0-0"}]
        """.trimIndent()
        val rules = AccessControlRule.parse(json)
        assertEquals(1, rules.size)
        assertEquals("lan", rules[0].interfaceName)
        val out = rules[0].toJson()
        assertEquals("deny", out.optString("policy"))
        assertEquals("192.0.2.1", out.optString("source_ip"))
        assertEquals("80-80", out.optString("source_port_range"))
    }

    @Test
    fun portTriggerRoundTrips() {
        val json = """
            [{"data":"trigger","trigger_type":"1","trigger_port":"6881",
              "trigger_protocol":"tcp","open_type":"1","open_port":"6881",
              "open_protocol":"tcp"}]
        """.trimIndent()
        val rules = PortTriggerRule.parse(json)
        assertEquals(1, rules.size)
        assertEquals("6881", rules[0].triggerPort)
        val out = rules[0].toJson()
        assertEquals("trigger", out.optString("data"))
        assertEquals("1", out.optString("open_type"))
    }

    @Test
    fun wifiAdvancedExtractsSelectedChannelFromStationOptions() {
        val options = "canale id:auto|value:auto|select:0~id:36|value:36|select:1~id:40|value:40|select:0"
        val advanced = WifiAdvancedSettings.parse(
            "[]",
            mapOf(
                "wifi_channel" to "auto",
                "wifi_channel_5g" to options,
            ),
        )
        assertEquals("auto", advanced.channel24)
        assertEquals("36", advanced.channel5)
    }

    @Test
    fun overviewParsesWifiAndWiredDevices() {
        val json = """
            [
              {"dev_connection":"2"},
              {"wifi_user":"on|smartphone|Phone (5GHz)|AA:BB:CC:DD:EE:01|192.168.1.2|"},
              {"ethernet":"computer|PC|AA:BB:CC:DD:EE:02|192.168.1.3|"}
            ]
        """.trimIndent()

        val overview = OverviewParser.parse(json)

        assertEquals(2, overview.devices.size)
        val wifi = overview.devices.first { it.connection == DeviceConnection.WIFI }
        val wired = overview.devices.first { it.connection == DeviceConnection.ETHERNET }
        assertEquals("Phone", wifi.name)
        assertEquals("5GHz", wifi.band)
        assertEquals("PC", wired.name)
        assertEquals("192.168.1.3", wired.ip)
    }

    @Test
    fun unnamedEthernetEntriesAreHidden() {
        val json = """
            [
              {"wifi_user":"on|smartphone|Phone (5GHz)|AA:BB:CC:DD:EE:01|192.168.1.2|"},
              {"ethernet":"computer|04:d4:c4:de:c1:9d|04:d4:c4:de:c1:9d|192.168.1.20|;smartphone|AA:BB:CC:DD:EE:01|AA:BB:CC:DD:EE:01|192.168.1.2|"}
            ]
        """.trimIndent()

        val overview = OverviewParser.parse(json)

        // La voce Ethernet senza nome (PC visto via uplink) non è un dispositivo di questa Station.
        assertNull(overview.devices.firstOrNull { it.ip == "192.168.1.20" })

        val phone = overview.devices.first { it.ip == "192.168.1.2" }
        assertEquals("Phone", phone.name)
        assertEquals(DeviceConnection.WIFI, phone.connection)
    }

    @Test
    fun bothOnlineEthernetWinsWithWifiBand() {
        val json = """
            [
              {"wifi_user":"on|smartphone|Phone (5GHz)|AA:BB:CC:DD:EE:01|192.168.1.2|"},
              {"ethernet":"computer|Phone-Ethernet|AA:BB:CC:DD:EE:02|192.168.1.2|"}
            ]
        """.trimIndent()

        val overview = OverviewParser.parse(json)

        val phone = overview.devices.first { it.ip == "192.168.1.2" }
        assertEquals("Phone", phone.name)
        assertEquals(DeviceConnection.ETHERNET, phone.connection)
        assertEquals("5GHz", phone.band)
        assertTrue(phone.online)
        assertEquals("Ethernet + Wi-Fi 5 GHz", connectionLabel(phone.band, phone.connection))
    }

    @Test
    fun sameMacWifiAndEthernetIsOneInterface() {
        val json = """
            [
              {"wifi_user":"on|smartphone|Phone (5GHz)|AA:BB:CC:DD:EE:01|192.168.1.2|"},
              {"ethernet":"computer|Phone-Ethernet|AA:BB:CC:DD:EE:01|192.168.1.2|"}
            ]
        """.trimIndent()

        val overview = OverviewParser.parse(json)

        val phone = overview.devices.first { it.ip == "192.168.1.2" }
        assertEquals(DeviceConnection.WIFI, phone.connection)
        assertEquals("5GHz", phone.band)
        assertEquals("Wi-Fi 5 GHz", connectionLabel(phone.band, phone.connection))
    }

    @Test
    fun offlineWifiWithOnlineEthernetUsesEthernetWithoutBand() {
        val json = """
            [
              {"wifi_user":"off|smartphone|Phone (5GHz)|AA:BB:CC:DD:EE:01|192.168.1.2|"},
              {"ethernet":"computer|PC|AA:BB:CC:DD:EE:02|192.168.1.2|"}
            ]
        """.trimIndent()

        val overview = OverviewParser.parse(json)

        val phone = overview.devices.first { it.ip == "192.168.1.2" }
        assertEquals("PC", phone.name)
        assertEquals(DeviceConnection.ETHERNET, phone.connection)
        assertNull(phone.band)
        assertTrue(phone.online)
    }

    @Test
    fun wifiAdvancedUsesCurrentGeneralValues() {
        val advanced = WifiAdvancedSettings.parse(
            "[]",
            mapOf(
                "wifi_now_channel" to "6",
                "wifi_now_bandwidth" to "40",
                "wifi_now_channel_5g" to "44",
                "wifi_now_bandwidth_5g" to "80",
            ),
        )
        assertEquals("auto", advanced.channel24)
        assertEquals("20MHz_40MHz", advanced.bandwidth24)
        assertEquals("20MHz_40MHz_80MHz_auto", advanced.bandwidth5)
        assertEquals("6", advanced.currentChannel24)
    }
}
