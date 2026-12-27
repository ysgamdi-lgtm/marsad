/*
 * Copyright (c) 2026 YSGAMDI@ (Marsad).
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */

package com.google.android.stardroid.telescope

/**
 * Devices on a Celestron AUX bus. Values follow the publicly documented AUX command set
 * (Andre Paquette's NexStar AUX notes, as implemented by the open-source INDI driver).
 */
object AuxDevice {
    const val ANY = 0x00
    const val MAIN_BOARD = 0x01
    const val HAND_CONTROL = 0x04
    const val AZM = 0x10
    const val ALT = 0x11
    const val FOCUSER = 0x12
    const val APP = 0x20
    const val GPS = 0xB0
    const val WIFI = 0xB5
    const val BATTERY = 0xB6
}

/** Motor-controller commands used by this app. */
object AuxCommand {
    const val MC_GET_POSITION = 0x01
    const val MC_GOTO_FAST = 0x02
    const val MC_SET_POSITION = 0x04
    const val MC_SET_POS_GUIDERATE = 0x06
    const val MC_SET_NEG_GUIDERATE = 0x07
    const val MC_SLEW_DONE = 0x13
    const val MC_GOTO_SLOW = 0x17
    const val MC_MOVE_POS = 0x24
    const val MC_MOVE_NEG = 0x25
    const val GET_VER = 0xFE

    /** To [AuxDevice.BATTERY]: power state, level and voltage. */
    const val BAT_GET_VOLTAGE = 0x10
}

/**
 * One AUX packet: `0x3B, length, source, destination, command, data…, checksum`, where length
 * counts source + destination + command + data, and the checksum is the two's complement of the
 * byte sum of everything from length to the last data byte.
 */
class AuxPacket(
    val source: Int,
    val destination: Int,
    val command: Int,
    val data: ByteArray = ByteArray(0),
) {
    init {
        require(data.size <= MAX_DATA) { "AUX data too long: ${data.size}" }
    }

    fun encode(): ByteArray {
        val out = ByteArray(data.size + 6)
        out[0] = PREAMBLE.toByte()
        out[1] = (data.size + 3).toByte()
        out[2] = source.toByte()
        out[3] = destination.toByte()
        out[4] = command.toByte()
        data.copyInto(out, 5)
        out[out.size - 1] = checksum(out, 1, out.size - 1).toByte()
        return out
    }

    /** The data read as a big-endian unsigned integer (1–3 bytes, as AUX replies use). */
    fun dataAsUnsigned(): Int {
        var value = 0
        for (b in data) value = (value shl 8) or (b.toInt() and 0xFF)
        return value
    }

    override fun toString(): String =
        "AuxPacket(src=${hex(source)}, dst=${hex(destination)}, cmd=${hex(command)}, " +
            "data=${data.joinToString(" ") { hex(it.toInt() and 0xFF) }})"

    companion object {
        const val PREAMBLE = 0x3B
        private const val MAX_DATA = 252

        /** Two's complement of the sum of `bytes[from until to]`, low byte. */
        fun checksum(
            bytes: ByteArray,
            from: Int,
            to: Int,
        ): Int {
            var sum = 0
            for (i in from until to) sum += bytes[i].toInt() and 0xFF
            return (-sum) and 0xFF
        }

        /** Big-endian bytes of [value]'s low [count] bytes. */
        fun bytesOf(
            value: Int,
            count: Int,
        ): ByteArray = ByteArray(count) { i -> (value shr (8 * (count - 1 - i))).toByte() }

        private fun hex(v: Int) = v.toString(16).padStart(2, '0')
    }
}

/**
 * Splits a raw byte stream into [AuxPacket]s. The WiFi bridge relays everything on the bus —
 * including an echo of what we send and traffic between the motors and other devices — and can
 * split or merge packets arbitrarily across reads, so this buffers, resynchronises on the 0x3B
 * preamble, and drops anything whose checksum fails.
 */
class AuxStreamParser {
    private var buffer = ByteArray(0)

    fun feed(
        bytes: ByteArray,
        length: Int = bytes.size,
    ): List<AuxPacket> {
        buffer = buffer + bytes.copyOf(length)
        val packets = mutableListOf<AuxPacket>()
        var start = 0
        while (true) {
            while (start < buffer.size && (buffer[start].toInt() and 0xFF) != AuxPacket.PREAMBLE) {
                start++
            }
            if (buffer.size - start < 2) break
            val len = buffer[start + 1].toInt() and 0xFF
            val total = len + 3
            if (len < 3) {
                // Not a real header; skip this 0x3B and keep looking.
                start++
                continue
            }
            if (buffer.size - start < total) break
            val expected = AuxPacket.checksum(buffer, start + 1, start + total - 1)
            val actual = buffer[start + total - 1].toInt() and 0xFF
            if (expected != actual) {
                start++
                continue
            }
            packets +=
                AuxPacket(
                    source = buffer[start + 2].toInt() and 0xFF,
                    destination = buffer[start + 3].toInt() and 0xFF,
                    command = buffer[start + 4].toInt() and 0xFF,
                    data = buffer.copyOfRange(start + 5, start + total - 1),
                )
            start += total
        }
        buffer = buffer.copyOfRange(start, buffer.size)
        return packets
    }
}
