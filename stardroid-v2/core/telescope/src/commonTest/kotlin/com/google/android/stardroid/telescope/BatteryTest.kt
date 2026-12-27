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
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class BatteryTest {
    private fun reply(
        power: Int,
        level: Int,
        volts: Double,
    ) = byteArrayOf(power.toByte(), level.toByte()) +
        AuxPacket.bytesOf((volts * 1_000_000).toInt(), 4)

    private fun mount(
        fake: FakeMount,
        now: () -> Long,
    ) = AuxMount(fake, clockMs = now)

    private fun ticking(stepMs: Long = 10): () -> Long {
        var t = 0L
        return { t.also { t += stepMs } }
    }

    @Test
    fun readsAReplyCapturedFromARealEvolution() {
        // 3b 09 b6 20 10 | 02 02 00 a0 01 60 | 0c, captured from a mount on external power.
        val data = byteArrayOf(2, 2, 0, 0xA0.toByte(), 1, 0x60)
        val battery = assertNotNull(BatteryStatus.parse(data))
        assertEquals(BatteryPower.FULL, battery.power)
        assertEquals(BatteryLevel.HIGH, battery.level)
        assertTrue(abs(battery.volts - 10.486) < 0.001)
        assertEquals(100, battery.percent)
    }

    @Test
    fun rejectsRepliesThatMakeNoSense() {
        assertNull(BatteryStatus.parse(ByteArray(0)))
        assertNull(BatteryStatus.parse(byteArrayOf(0, 2, 0, 1)))
        assertNull(BatteryStatus.parse(reply(power = 7, level = 2, volts = 9.9)))
        assertNull(BatteryStatus.parse(reply(power = 0, level = 9, volts = 9.9)))
        assertNull(BatteryStatus.parse(reply(power = 0, level = 2, volts = 0.0)))
        assertNull(BatteryStatus.parse(reply(power = 0, level = 2, volts = 60.0)))
    }

    @Test
    fun percentFallsWithTheVoltageAndStaysInRange() {
        val percents =
            listOf(10.5, 10.1, 9.9, 9.75, 9.6, 9.3, 9.0, 8.0, 7.0).map {
                assertNotNull(BatteryStatus.parse(reply(0, 1, it))).percent
            }
        assertEquals(percents.sortedDescending(), percents)
        assertEquals(100, percents.first())
        assertEquals(0, percents.last())
    }

    @Test
    fun theMountsOwnLowWarningOutranksTheVoltageEstimate() {
        val battery = assertNotNull(BatteryStatus.parse(reply(power = 0, level = 0, volts = 9.9)))
        assertEquals(BatteryLevel.LOW, battery.level)
        assertTrue(battery.percent <= 20)
    }

    @Test
    fun theMountIsAskedWithTheDocumentedPacket() {
        val fake = FakeMount().apply { batteryReply = reply(1, 1, 9.8) }
        val battery = mount(fake, ticking()).battery()
        assertEquals(BatteryPower.CHARGING, battery?.power)
        val sent = fake.sent.single().encode().map { it.toInt() and 0xFF }
        assertEquals(listOf(0x3B, 0x03, 0x20, 0xB6, 0x10, 0x17), sent)
    }

    @Test
    fun aMountWithoutABatteryIsNotADeadLink() {
        val fake = FakeMount()
        var now = 0L
        val mount = mount(fake) { now.also { now += 50 } }
        assertNull(mount.battery())
        // Asked once and briefly: tracking waits on the same thread.
        assertEquals(1, fake.sent.size)
        assertTrue(now <= 1000)
        assertEquals("7.11.5100", mount.version(Axis.AZM))
    }
}
