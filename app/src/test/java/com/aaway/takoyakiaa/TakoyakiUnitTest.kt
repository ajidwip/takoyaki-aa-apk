package com.aaway.takoyakiaa

import org.junit.Assert.assertEquals
import org.junit.Test

class TakoyakiUnitTest {
    @Test
    fun cartSubtotalCalculatesCorrectly() {
        val item = CartItem(
            uid = 1L,
            menuItemId = 2L,
            itemName = "SOSIS",
            pcs = 8,
            unitPrice = 10000,
            qty = 2,
            extraPrice = 1000
        )
        assertEquals(22000, item.subtotal)
    }

    @Test
    fun durationFormattingWorks() {
        assertEquals("15 menit", formatDuration("2026-12-23T10:00:00", "2026-12-23T10:15:00"))
        assertEquals("< 1 menit", formatDuration("2026-12-23T10:00:00", "2026-12-23T10:00:30"))
    }
}
