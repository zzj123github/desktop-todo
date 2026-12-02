package com.lazasons.desktoptodo.domain

import org.junit.Assert.assertEquals
import org.junit.Test

class SyncMapTest {
    @Test
    fun priorityRoundTrip() {
        assertEquals(0, SyncMap.priorityToInt(null))
        assertEquals(1, SyncMap.priorityToInt("low"))
        assertEquals(2, SyncMap.priorityToInt("med"))
        assertEquals(3, SyncMap.priorityToInt("high"))
        assertEquals("high", SyncMap.priorityFromInt(3))
        assertEquals(null, SyncMap.priorityFromInt(0))
    }

    @Test
    fun linkKindMapsWebToUrl() {
        assertEquals("url", SyncMap.linkKindToCanonical("web", "https://example.com"))
        assertEquals("folder", SyncMap.linkKindToCanonical("folder", "/Users/me/docs/"))
        assertEquals("file", SyncMap.linkKindToCanonical("file", "C:\\notes.txt"))
        assertEquals("web", SyncMap.linkKindFromCanonical("url"))
    }

    @Test
    fun sameMillisecondUsesDeviceIdOrder() {
        assertEquals(false, SyncMap.incomingWins(10, "device-a", 10, "device-m"))
        assertEquals(true, SyncMap.incomingWins(10, "device-z", 10, "device-m"))
        assertEquals(false, SyncMap.incomingWins(9, "device-z", 10, "device-a"))
    }

    @Test
    fun colorDropsAlpha() {
        assertEquals("#6E8FB8", SyncMap.colorToHex(0xFF6E8FB8))
        assertEquals(0xFF6E8FB8, SyncMap.hexToColor("#6E8FB8"))
    }
}
