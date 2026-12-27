/*
 * Copyright (c) 2026 YSGAMDI@ (Marsad).
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */

package com.google.android.stardroid.telescope

import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.roundToLong

/** A byte pipe to the mount: a TCP socket in the app, a fake in tests. Blocking. */
interface AuxTransport {
    fun write(bytes: ByteArray)

    /** Reads into [into]; returns bytes read, or 0 when [timeoutMs] passes with nothing. */
    fun read(
        into: ByteArray,
        timeoutMs: Int,
    ): Int

    fun close()
}

/** The mount did not answer a command, even when asked again: the link is as good as gone. */
class AuxTimeoutException(message: String) : Exception(message)

/** The two motor axes of an alt-azimuth mount. */
enum class Axis(val device: Int) {
    AZM(AuxDevice.AZM),
    ALT(AuxDevice.ALT),
}

/**
 * The commands a GoTo alt-az mount understands, over [transport]. Not thread-safe: the caller
 * serialises access (one request in flight at a time, as the bus expects).
 */
class AuxMount(
    private val transport: AuxTransport,
    private val replyTimeoutMs: Int = 1500,
    private val attempts: Int = 2,
    private val clockMs: () -> Long,
) {
    private val parser = AuxStreamParser()
    private val readBuffer = ByteArray(512)

    /**
     * Sends [packet] and returns the motor's reply to it (same command, back to us). A reply lost
     * on the way is asked for again: every command here sets or reads an absolute value, so
     * repeating one is harmless.
     */
    fun request(packet: AuxPacket): AuxPacket {
        repeat(attempts) {
            requestOnce(packet, replyTimeoutMs)?.let { return it }
        }
        throw AuxTimeoutException("No reply to $packet")
    }

    private fun requestOnce(
        packet: AuxPacket,
        timeoutMs: Int,
    ): AuxPacket? {
        transport.write(packet.encode())
        val deadline = clockMs() + timeoutMs
        while (true) {
            val remaining = (deadline - clockMs()).toInt()
            if (remaining <= 0) return null
            val n = transport.read(readBuffer, remaining)
            if (n <= 0) continue
            for (reply in parser.feed(readBuffer, n)) {
                if (reply.source == packet.destination &&
                    reply.destination == AuxDevice.APP &&
                    reply.command == packet.command
                ) {
                    return reply
                }
                // Anything else is our own echo or other bus chatter.
            }
        }
    }

    /** Firmware version of [axis]'s motor board, e.g. "7.11.5100". */
    fun version(axis: Axis): String {
        val reply = request(AuxPacket(AuxDevice.APP, axis.device, AuxCommand.GET_VER))
        val d = reply.data.map { it.toInt() and 0xFF }
        return when {
            d.size >= 4 -> "${d[0]}.${d[1]}.${(d[2] shl 8) or d[3]}"
            d.size >= 2 -> "${d[0]}.${d[1]}"
            else -> "?"
        }
    }

    /** The axis encoder as degrees in [0, 360). */
    fun positionDeg(axis: Axis): Double {
        val reply = request(AuxPacket(AuxDevice.APP, axis.device, AuxCommand.MC_GET_POSITION))
        return stepsToDeg(reply.dataAsUnsigned())
    }

    fun gotoDeg(
        axis: Axis,
        degrees: Double,
        fast: Boolean,
    ) {
        val cmd = if (fast) AuxCommand.MC_GOTO_FAST else AuxCommand.MC_GOTO_SLOW
        val steps = AuxPacket.bytesOf(degToSteps(degrees), 3)
        request(AuxPacket(AuxDevice.APP, axis.device, cmd, steps))
    }

    fun isSlewDone(axis: Axis): Boolean {
        val reply = request(AuxPacket(AuxDevice.APP, axis.device, AuxCommand.MC_SLEW_DONE))
        return reply.dataAsUnsigned() == 0xFF
    }

    /** Manual slew at hand-control speed [rate] in -9..9; 0 stops the axis. */
    fun move(
        axis: Axis,
        rate: Int,
    ) {
        val clamped = rate.coerceIn(-9, 9)
        val cmd = if (clamped >= 0) AuxCommand.MC_MOVE_POS else AuxCommand.MC_MOVE_NEG
        request(AuxPacket(AuxDevice.APP, axis.device, cmd, byteArrayOf(abs(clamped).toByte())))
    }

    /**
     * Continuous drive at [arcsecPerSec] (signed), the way tracking is done on an alt-az mount.
     * The AUX unit is 1/1024 arcsec per second, sent as a 24-bit magnitude.
     */
    fun setRate(
        axis: Axis,
        arcsecPerSec: Double,
    ) {
        val units = (abs(arcsecPerSec) * 1024.0).roundToLong().coerceAtMost(0xFFFFFFL).toInt()
        val cmd =
            if (arcsecPerSec < 0) {
                AuxCommand.MC_SET_NEG_GUIDERATE
            } else {
                AuxCommand.MC_SET_POS_GUIDERATE
            }
        request(AuxPacket(AuxDevice.APP, axis.device, cmd, AuxPacket.bytesOf(units, 3)))
    }

    /**
     * The battery's state, or `null` if nothing sensible comes back. Only some mounts have a
     * battery controller, so silence here says nothing about the link; it is asked once, briefly.
     */
    fun battery(): BatteryStatus? {
        val question = AuxPacket(AuxDevice.APP, AuxDevice.BATTERY, AuxCommand.BAT_GET_VOLTAGE)
        return requestOnce(question, BATTERY_TIMEOUT_MS)?.let { BatteryStatus.parse(it.data) }
    }

    fun stopAll() {
        for (axis in Axis.entries) {
            runCatching { setRate(axis, 0.0) }
            runCatching { move(axis, 0) }
        }
    }

    fun close() = transport.close()

    companion object {
        const val STEPS_PER_REV = 16_777_216
        private const val BATTERY_TIMEOUT_MS = 700

        fun stepsToDeg(steps: Int): Double = (steps.toDouble() / STEPS_PER_REV) * 360.0

        fun degToSteps(degrees: Double): Int {
            val wrapped = ((degrees % 360.0) + 360.0) % 360.0
            return (wrapped / 360.0 * STEPS_PER_REV).roundToInt() % STEPS_PER_REV
        }
    }
}
