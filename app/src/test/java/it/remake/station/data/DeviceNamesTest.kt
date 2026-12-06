package it.remake.station.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DeviceNamesTest {

    @Test
    fun macLikeNamesAreTreatedAsEmpty() {
        assertNull(cleanDeviceName("04:d4:c4:de:c1:9d"))
        assertNull(cleanDeviceName("04-d4-c4-de-c1-9d"))
        assertNull(cleanDeviceName(""))
        assertEquals("DESKTOP-KTURDDS", cleanDeviceName(" DESKTOP-KTURDDS "))
    }

    @Test
    fun normalizeMacAcceptsCommonSeparators() {
        assertEquals("04D4C4DEC19D", normalizeMac("04:d4:c4:de:c1:9d"))
        assertEquals("04D4C4DEC19D", normalizeMac("04-d4-c4-de-c1-9d"))
        assertNull(normalizeMac("DESKTOP"))
    }
}
