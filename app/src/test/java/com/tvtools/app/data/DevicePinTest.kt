package com.tvtools.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DevicePinTest {

    @Test
    fun `four getprop lines become a pin`() {
        val pin = DevicePin.fromGetprop("SER123\nSER123\nMiTV-AXSO0\nMiTV\n")
        assertEquals(DevicePin("SER123", "MiTV-AXSO0", "MiTV"), pin)
    }

    @Test
    fun `windows line endings and a hidden serial are handled`() {
        val pin = DevicePin.fromGetprop("unknown\r\nBOOT-SERIAL\r\nSmartTV\r\nbravia\r\n")
        assertEquals("BOOT-SERIAL", pin?.serial)
        assertEquals("SmartTV", pin?.model)
    }

    @Test
    fun `a short or model-less reply is not a pin`() {
        assertNull(DevicePin.fromGetprop("SER\nSER\nModel\n"))
        assertNull(DevicePin.fromGetprop("SER\nSER\n\nDevice\n"))
        assertNull(DevicePin.fromGetprop(""))
    }

    @Test
    fun `a pin survives encoding and rejects the wrong shape`() {
        val pin = DevicePin("SER123", "MiTV-AXSO0", "MiTV")
        assertEquals(pin, DevicePin.parse(pin.encode()))
        assertNull(DevicePin.parse(null))
        assertNull(DevicePin.parse("only|two"))
        assertNull(DevicePin.parse("SER|model|"))
        assertNull(DevicePin.parse("SER|model|device|extra"))
    }

    @Test
    fun `encoding removes the delimiters from values`() {
        val pin = DevicePin("a|b", "m\ndel", "dev")
        val parsed = DevicePin.parse(pin.encode())
        assertTrue(parsed != null)
        assertEquals(3, pin.encode().split('|').size)
    }

    @Test
    fun `pin checks cover first use, match, mismatch and missing data`() {
        val saved = DevicePin("SER", "Model", "device")
        val same = DevicePin("SER", "Model", "device")
        val swapped = DevicePin("OTHER", "Model", "device")

        assertEquals(DevicePinCheck.NO_PIN, checkDevicePin(null, null))
        assertEquals(DevicePinCheck.FIRST_USE, checkDevicePin(null, saved))
        assertEquals(DevicePinCheck.MATCH, checkDevicePin(saved, same))
        assertEquals(DevicePinCheck.MISMATCH, checkDevicePin(saved, swapped))
        assertEquals(DevicePinCheck.MISMATCH, checkDevicePin(saved, null))
    }
}
