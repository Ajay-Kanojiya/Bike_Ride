package com.bikeride.feature.home

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class InviteCodeTest {
    @Test
    fun acceptsTypedCodesAndQrPayloads() {
        assertEquals("BR8K4M2P", InviteCode.parse("br8k4m2p"))
        assertEquals("BR8K4M2P", InviteCode.parse("  BR8K4M2P "))
        assertEquals("BR8K4M2P", InviteCode.parse("bikeride://join/BR8K4M2P"))
        assertEquals("BR8K4M2P", InviteCode.parse("https://bikeride.app/join/br8k4m2p?src=qr"))
    }

    @Test
    fun rejectsUnrelatedQrCodes() {
        assertNull(InviteCode.parse("https://example.com/menu"))
        assertNull(InviteCode.parse("WIFI:S:Home;T:WPA;P:secret;;"))
        assertNull(InviteCode.parse("ab"))
        assertNull(InviteCode.parse(""))
    }
}
