package com.tvtools.app.data

/**
 * What a TV reports about itself over ADB. Pinned the first time the app connects to a
 * saved TV and checked on every automatic recovery, so a different device claiming the
 * same mDNS name is not quietly treated as the saved TV.
 *
 * This is trust on first use: it catches a spoofed advert or a swapped box, not an
 * attacker who can make the TV return the same properties.
 */
internal data class DevicePin(
    val serial: String,
    val model: String,
    val device: String,
) {
    fun encode(): String = listOf(serial, model, device).joinToString("|") { clean(it) }

    companion object {
        fun parse(raw: String?): DevicePin? {
            val parts = raw?.split('|') ?: return null
            if (parts.size != 3) return null
            val serial = clean(parts[0])
            val model = clean(parts[1])
            val device = clean(parts[2])
            if (model.isEmpty() || device.isEmpty()) return null
            return DevicePin(serial, model, device)
        }

        /** Parses four lines: ro.serialno, ro.boot.serialno, ro.product.model, ro.product.device. */
        fun fromGetprop(output: String): DevicePin? {
            val lines = output.replace("\r\n", "\n").split('\n').map { it.trim() }
            if (lines.size < 4) return null
            val serial = lines[0].takeIf { it.isNotEmpty() && !it.equals("unknown", ignoreCase = true) }
                ?: lines[1]
            val model = lines[2]
            val device = lines[3]
            if (model.isEmpty() || device.isEmpty()) return null
            return DevicePin(clean(serial), clean(model), clean(device))
        }

        private fun clean(value: String): String =
            value.replace('|', '/').replace('\r', ' ').replace('\n', ' ').trim()
    }
}

internal enum class DevicePinCheck { NO_PIN, FIRST_USE, MATCH, MISMATCH }

/**
 * Decides what a saved pin and a freshly read pin mean.
 *
 * - no saved pin, no readable pin: connection is allowed but nothing is pinned
 * - no saved pin, readable: record it (first use)
 * - saved pin, unreadable pin: fail closed — the saved TV always answered before
 * - saved pin differs: a different device answered
 */
internal fun checkDevicePin(saved: DevicePin?, current: DevicePin?): DevicePinCheck = when {
    saved == null && current == null -> DevicePinCheck.NO_PIN
    saved == null -> DevicePinCheck.FIRST_USE
    current == null -> DevicePinCheck.MISMATCH
    saved == current -> DevicePinCheck.MATCH
    else -> DevicePinCheck.MISMATCH
}
