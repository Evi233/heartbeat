package com.evidence.heartbeat

import java.util.UUID

object HRSParser {
    val HEART_RATE_SERVICE: UUID = UUID.fromString("0000180d-0000-1000-8000-00805f9b34fb")
    val HEART_RATE_MEASUREMENT: UUID = UUID.fromString("00002a37-0000-1000-8000-00805f9b34fb")
    val CLIENT_CHARACTERISTIC_CONFIG: UUID = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")

    fun parseHeartRate(value: ByteArray): Int {
        if (value.isEmpty()) return 0
        val flags = value[0].toInt()
        return if (flags and 0x01 == 0) {
            value[1].toInt() and 0xFF
        } else {
            if (value.size >= 3) {
                ((value[2].toInt() and 0xFF) shl 8) or (value[1].toInt() and 0xFF)
            } else {
                value[1].toInt() and 0xFF
            }
        }
    }
}
