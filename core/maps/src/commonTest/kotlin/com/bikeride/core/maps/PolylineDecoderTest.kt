package com.bikeride.core.maps

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class PolylineDecoderTest {
    @Test
    fun decodesStandardGoogleEncodedPolyline() {
        // Canonical Google polyline example: (38.5, -120.2), (40.7, -120.95), (43.252, -126.453)
        val decoded = PolylineDecoder.decode("_p~iF~ps|U_ulLnnqC_mqNvxq`@")
        assertEquals(3, decoded.size)
        assertTrue(kotlin.math.abs(decoded[0].lat - 38.5) < 0.001)
        assertTrue(kotlin.math.abs(decoded[0].lng - (-120.2)) < 0.001)
        assertTrue(kotlin.math.abs(decoded[2].lat - 43.252) < 0.001)
    }

    @Test
    fun emptyPolylineReturnsEmptyList() {
        assertTrue(PolylineDecoder.decode("").isEmpty())
    }
}
