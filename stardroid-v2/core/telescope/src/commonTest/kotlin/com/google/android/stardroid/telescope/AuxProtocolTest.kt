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
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class AuxProtocolTest {
    private fun hex(bytes: ByteArray) =
        bytes.joinToString(" ") { (it.toInt() and 0xFF).toString(16).padStart(2, '0') }

    @Test
    fun encodesGetPositionWithChecksum() {
        val bytes = AuxPacket(AuxDevice.APP, AuxDevice.AZM, AuxCommand.MC_GET_POSITION).encode()
        // 0x03 + 0x20 + 0x10 + 0x01 = 0x34; two's complement 0xcc.
        assertEquals("3b 03 20 10 01 cc", hex(bytes))
    }

    @Test
    fun encodesGotoData() {
        val packet =
            AuxPacket(
                AuxDevice.APP,
                AuxDevice.ALT,
                AuxCommand.MC_GOTO_FAST,
                AuxPacket.bytesOf(0x123456, 3),
            )
        assertEquals("3b 06 20 11 02 12 34 56 2b", hex(packet.encode()))
    }

    @Test
    fun parserSurvivesSplitsJunkAndBadChecksums() {
        val good1 = AuxPacket(AuxDevice.AZM, AuxDevice.APP, 0x01, byteArrayOf(1, 2, 3)).encode()
        val bad = AuxPacket(AuxDevice.ALT, AuxDevice.APP, 0x01, byteArrayOf(9)).encode()
        bad[bad.size - 1] = (bad.last() + 1).toByte()
        val good2 =
            AuxPacket(AuxDevice.ALT, AuxDevice.APP, 0x13, byteArrayOf(0xFF.toByte())).encode()
        val stream = byteArrayOf(0x00, 0x7F) + good1 + bad + good2
        val parser = AuxStreamParser()
        val out = mutableListOf<AuxPacket>()
        for (chunk in stream.toList().chunked(3)) out += parser.feed(chunk.toByteArray())
        assertEquals(2, out.size)
        assertEquals(0x010203, out[0].dataAsUnsigned())
        assertEquals(AuxDevice.ALT, out[1].source)
        assertEquals(0xFF, out[1].dataAsUnsigned())
    }

    @Test
    fun stepConversionsRoundTrip() {
        assertEquals(0, AuxMount.degToSteps(360.0))
        assertEquals(AuxMount.STEPS_PER_REV / 4, AuxMount.degToSteps(90.0))
        val quarter = AuxMount.STEPS_PER_REV / 4
        assertEquals(AuxMount.STEPS_PER_REV - quarter, AuxMount.degToSteps(-90.0))
        assertTrue(abs(AuxMount.stepsToDeg(AuxMount.degToSteps(123.456)) - 123.456) < 1e-4)
    }

    @Test
    fun mountSkipsEchoAndChatterToFindReply() {
        val fake = FakeMount()
        var t = 0L
        val mount =
            AuxMount(fake) {
                t += 10
                t
            }
        fake.pointAt(AltAz(200.0, 35.0))
        assertTrue(abs(mount.positionDeg(Axis.AZM) - 200.0) < 1e-4)
        assertTrue(abs(wrap180(mount.positionDeg(Axis.ALT)) - 35.0) < 1e-4)
        assertEquals("7.11.5100", mount.version(Axis.AZM))
    }

    @Test
    fun ratesUseTheSignedGuideCommands() {
        val fake = FakeMount()
        var t = 0L
        val mount =
            AuxMount(fake) {
                t += 10
                t
            }
        mount.setRate(Axis.AZM, -15.04)
        mount.setRate(Axis.ALT, 7.5)
        assertTrue(abs(fake.rates.getValue(AuxDevice.AZM) + 15.04) < 0.001)
        assertTrue(abs(fake.rates.getValue(AuxDevice.ALT) - 7.5) < 0.001)
        mount.move(Axis.AZM, -4)
        assertEquals(-4, fake.moves.getValue(AuxDevice.AZM))
    }

    @Test
    fun timesOutWhenTheMountIsSilent() {
        val fake = FakeMount().apply { silent = true }
        var t = 0L
        val mount =
            AuxMount(fake, replyTimeoutMs = 500) {
                t += 100
                t
            }
        assertFailsWith<AuxTimeoutException> { mount.positionDeg(Axis.AZM) }
    }

    @Test
    fun aLostReplyIsAskedForAgain() {
        var now = 0L
        val fake = FakeMount().apply { dropReplies = 1 }
        val mount = AuxMount(fake, clockMs = { now.also { now += 100 } })
        assertEquals("7.11.5100", mount.version(Axis.AZM))
        assertEquals(2, fake.sent.size)
    }
}
