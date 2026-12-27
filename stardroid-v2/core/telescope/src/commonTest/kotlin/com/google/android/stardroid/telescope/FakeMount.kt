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
 * A simulated AUX bus with two motors, behaving like the WiFi bridge does: every packet we send
 * comes straight back as an echo, followed by the motor's reply, plus some unrelated chatter.
 * GoTos complete instantly. Replies arrive split into small chunks.
 */
class FakeMount : AuxTransport {
    val steps = mutableMapOf(AuxDevice.AZM to 0, AuxDevice.ALT to 0)
    val rates = mutableMapOf(AuxDevice.AZM to 0.0, AuxDevice.ALT to 0.0)
    val moves = mutableMapOf(AuxDevice.AZM to 0, AuxDevice.ALT to 0)
    val sent = mutableListOf<AuxPacket>()
    private val pending = ArrayDeque<Byte>()
    private val parser = AuxStreamParser()
    var silent = false

    /** Swallow the replies to this many packets, as a WiFi hiccup does. */
    var dropReplies = 0

    /** What the battery controller answers, or null for a mount that has none. */
    var batteryReply: ByteArray? = null

    override fun write(bytes: ByteArray) {
        for (packet in parser.feed(bytes)) {
            sent += packet
            queue(packet.encode())
            if (silent) continue
            if (dropReplies > 0) {
                dropReplies--
                continue
            }
            // Unrelated bus traffic between the hand control and the battery.
            queue(AuxPacket(AuxDevice.HAND_CONTROL, AuxDevice.BATTERY, 0x10).encode())
            reply(packet)?.let { queue(it.encode()) }
        }
    }

    private fun reply(p: AuxPacket): AuxPacket? {
        val dev = p.destination
        if (dev == AuxDevice.BATTERY) {
            return batteryReply?.let { AuxPacket(dev, AuxDevice.APP, p.command, it) }
        }
        if (dev != AuxDevice.AZM && dev != AuxDevice.ALT) return null
        val data =
            when (p.command) {
                AuxCommand.GET_VER -> byteArrayOf(7, 11, 0x13, 0xEC.toByte())
                AuxCommand.MC_GET_POSITION -> AuxPacket.bytesOf(steps.getValue(dev), 3)
                AuxCommand.MC_GOTO_FAST, AuxCommand.MC_GOTO_SLOW -> {
                    steps[dev] = p.dataAsUnsigned()
                    ByteArray(0)
                }
                AuxCommand.MC_SLEW_DONE -> byteArrayOf(0xFF.toByte())
                AuxCommand.MC_SET_POS_GUIDERATE -> {
                    rates[dev] = p.dataAsUnsigned() / 1024.0
                    ByteArray(0)
                }
                AuxCommand.MC_SET_NEG_GUIDERATE -> {
                    rates[dev] = -p.dataAsUnsigned() / 1024.0
                    ByteArray(0)
                }
                AuxCommand.MC_MOVE_POS -> {
                    moves[dev] = p.dataAsUnsigned()
                    ByteArray(0)
                }
                AuxCommand.MC_MOVE_NEG -> {
                    moves[dev] = -p.dataAsUnsigned()
                    ByteArray(0)
                }
                else -> ByteArray(0)
            }
        return AuxPacket(dev, AuxDevice.APP, p.command, data)
    }

    private fun queue(bytes: ByteArray) {
        for (b in bytes) pending.addLast(b)
    }

    override fun read(
        into: ByteArray,
        timeoutMs: Int,
    ): Int {
        var n = 0
        while (n < 4 && pending.isNotEmpty()) into[n++] = pending.removeFirst()
        return n
    }

    override fun close() {}

    /** Sets the encoders as if the mount were pointing at [encoder] degrees. */
    fun pointAt(encoder: AltAz) {
        steps[AuxDevice.AZM] = AuxMount.degToSteps(encoder.azDeg)
        steps[AuxDevice.ALT] = AuxMount.degToSteps(encoder.altDeg)
    }

    fun encoderDeg() =
        AltAz(
            AuxMount.stepsToDeg(steps.getValue(AuxDevice.AZM)),
            wrap180(AuxMount.stepsToDeg(steps.getValue(AuxDevice.ALT))),
        )
}
