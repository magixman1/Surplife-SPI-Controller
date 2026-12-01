package com.adam.surplifespi.ble

import java.util.UUID

/**
 * Protocol definitions for Surplife / Zengge BT SPI LED Controllers (e.g., LEDnetWF / Zengge BLE).
 * Supports standard Zengge BLE GATT service (0xFFFF / 0xFF01 / 0xFF02) as well as fallback
 * Nordic UART / custom serial characteristics commonly used across Zengge firmware revisions.
 */
object SurplifeBleProtocol {

    // Primary Zengge / Surplife BLE Service & Characteristics
    val ZENGGE_SERVICE_UUID: UUID = UUID.fromString("0000ffff-0000-1000-8000-00805f9b34fb")
    val ZENGGE_WRITE_CHAR_UUID: UUID = UUID.fromString("0000ff01-0000-1000-8000-00805f9b34fb")
    val ZENGGE_NOTIFY_CHAR_UUID: UUID = UUID.fromString("0000ff02-0000-1000-8000-00805f9b34fb")

    // Secondary / Legacy MagicHome / Surplife Service UUIDs
    val LEGACY_SERVICE_UUID: UUID = UUID.fromString("0000ffe5-0000-1000-8000-00805f9b34fb")
    val LEGACY_WRITE_CHAR_UUID: UUID = UUID.fromString("0000ffe9-0000-1000-8000-00805f9b34fb")

    enum class ColorOrder(val label: String, val code: Byte) {
        RGB("RGB", 0x01),
        RBG("RBG", 0x02),
        GRB("GRB (WS2812B)", 0x03),
        GBR("GBR", 0x04),
        BRG("BRG", 0x05),
        BGR("BGR", 0x06)
    }

    enum class IcType(val label: String, val code: Byte) {
        WS2812B("WS2812B / SK6812", 0x01),
        SM16703("SM16703", 0x02),
        UCS1903("UCS1903", 0x03),
        WS2811("WS2811", 0x04),
        TM1814("TM1814", 0x05)
    }

    data class BuiltInEffect(
        val id: Int,
        val name: String,
        val category: String
    )

    val BUILT_IN_EFFECTS = listOf(
        BuiltInEffect(1, "Rainbow Flow", "Symphony"),
        BuiltInEffect(2, "Rainbow Comet", "Symphony"),
        BuiltInEffect(3, "Color Chase", "Symphony"),
        BuiltInEffect(4, "Meteor Shower", "Dynamic"),
        BuiltInEffect(5, "Fireworks Burst", "Dynamic"),
        BuiltInEffect(6, "Breathing Pulse", "Calm"),
        BuiltInEffect(7, "Ocean Wave", "Calm"),
        BuiltInEffect(8, "Cyberpunk Scan", "Dynamic"),
        BuiltInEffect(9, "Warm Fire", "Ambient"),
        BuiltInEffect(10, "Strobe Flash", "Party"),
        BuiltInEffect(11, "Stacking Blocks", "Symphony"),
        BuiltInEffect(12, "Two-Way Shuttle", "Dynamic")
    )

    private fun checksum(bytes: ByteArray): Byte {
        var sum = 0
        for (b in bytes) {
            sum += (b.toInt() and 0xFF)
        }
        return (sum and 0xFF).toByte()
    }

    /**
     * Wraps a Zengge / Surplife payload inside the BLE transport envelope.
     * Frame: [0x00, seq, 0x80, 0x00, 0x00, lenHi, lenLo, payloadLen, ...payload]
     */
    fun wrapBleFrame(payload: ByteArray, sequence: Int): ByteArray {
        val seqByte = (sequence and 0xFF).toByte()
        val payloadLen = payload.size
        val header = byteArrayOf(
            0x00,
            seqByte,
            (0x80).toByte(),
            0x00,
            0x00,
            ((payloadLen shr 8) and 0xFF).toByte(),
            (payloadLen and 0xFF).toByte(),
            (payloadLen and 0xFF).toByte()
        )
        return header + payload
    }

    /**
     * Power On / Off packet (Zengge 0x71 command)
     */
    fun buildPowerPacket(turnOn: Boolean, sequence: Int): ByteArray {
        val state: Byte = if (turnOn) 0x23 else 0x24
        val raw = byteArrayOf(0x71, state, 0x0F)
        val payload = raw + checksum(raw)
        return wrapBleFrame(payload, sequence)
    }

    /**
     * Solid RGB Color packet (Zengge 0x31 command with brightness scaling)
     */
    fun buildSolidColorPacket(
        r: Int,
        g: Int,
        b: Int,
        brightnessPercent: Int,
        colorOrder: ColorOrder,
        sequence: Int
    ): ByteArray {
        val scale = (brightnessPercent.coerceIn(1, 100)) / 100f
        val sr = (r.coerceIn(0, 255) * scale).toInt()
        val sg = (g.coerceIn(0, 255) * scale).toInt()
        val sb = (b.coerceIn(0, 255) * scale).toInt()

        val (c1, c2, c3) = when (colorOrder) {
            ColorOrder.RGB -> Triple(sr, sg, sb)
            ColorOrder.RBG -> Triple(sr, sb, sg)
            ColorOrder.GRB -> Triple(sg, sr, sb)
            ColorOrder.GBR -> Triple(sg, sb, sr)
            ColorOrder.BRG -> Triple(sb, sr, sg)
            ColorOrder.BGR -> Triple(sb, sg, sr)
        }

        // 0x31 = Set Static Color; 0xF0 = RGB mode; 0x0F = local/direct
        val raw = byteArrayOf(
            0x31,
            c1.toByte(),
            c2.toByte(),
            c3.toByte(),
            0x00, // Warm white channel
            (0xF0).toByte(),
            0x0F
        )
        val payload = raw + checksum(raw)
        return wrapBleFrame(payload, sequence)
    }

    /**
     * Addressable SPI Effect Packet (Zengge SPI 0x61 / Symphony Mode)
     */
    fun buildSpiEffectPacket(
        effectId: Int,
        speedPercent: Int,
        brightnessPercent: Int,
        sequence: Int
    ): ByteArray {
        val clampedEffect = effectId.coerceIn(1, 255).toByte()
        // Speed in Zengge protocol: 0x01 (fastest) to 0x1F (slowest)
        val speedByte = (32 - ((speedPercent.coerceIn(1, 100) * 31) / 100)).coerceIn(1, 31).toByte()
        val brightByte = brightnessPercent.coerceIn(1, 100).toByte()

        val raw = byteArrayOf(
            0x61,
            clampedEffect,
            speedByte,
            brightByte,
            0x0F
        )
        val payload = raw + checksum(raw)
        return wrapBleFrame(payload, sequence)
    }

    /**
     * Configure SPI Strip Pixel Count (1..2048), IC Type, and RGB Channel Order (0x62 command)
     */
    fun buildSpiConfigPacket(
        pixelCount: Int,
        icType: IcType,
        colorOrder: ColorOrder,
        sequence: Int
    ): ByteArray {
        val pixels = pixelCount.coerceIn(1, 2048)
        val countHi = ((pixels shr 8) and 0xFF).toByte()
        val countLo = (pixels and 0xFF).toByte()

        val raw = byteArrayOf(
            0x62,
            countHi,
            countLo,
            icType.code,
            colorOrder.code,
            0x0F
        )
        val payload = raw + checksum(raw)
        return wrapBleFrame(payload, sequence)
    }
}
