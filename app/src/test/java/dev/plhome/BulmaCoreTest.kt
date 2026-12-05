package dev.plhome

import org.junit.Assert.*
import org.junit.Test
import kotlin.math.abs

class BulmaCoreTest {
    @Test fun hslMatchesPlainColours() {
        assertEquals(0xFF000000.toInt(), BulmaCore.hsl(0f, 0f, 0f))
        assertEquals(0xFFFFFFFF.toInt(), BulmaCore.hsl(0f, 0f, 1f))
        assertEquals(0xFFFF0000.toInt(), BulmaCore.hsl(0f, 1f, 0.5f))
        assertEquals(0xFF00FF00.toInt(), BulmaCore.hsl(120f, 1f, 0.5f))
        assertEquals(0xFF0000FF.toInt(), BulmaCore.hsl(240f, 1f, 0.5f))
    }

    @Test fun primaryIsBulmaTeal() {
        // Bulma's primary is #00d1b2; each channel may be off by one from rounding.
        val p = BulmaCore.PRIMARY
        assertTrue(abs((p shr 16 and 0xFF) - 0x00) <= 1)
        assertTrue(abs((p shr 8 and 0xFF) - 0xD1) <= 1)
        assertTrue(abs((p and 0xFF) - 0xB2) <= 1)
    }

    @Test fun textMeetsWcagAaOnEverySurface() {
        val l = BulmaCore.Light
        val d = BulmaCore.Dark
        assertTrue(DockCore.contrast(l.text, l.background) >= 4.5)
        assertTrue(DockCore.contrast(l.muted, l.surface) >= 4.5)
        assertTrue(DockCore.contrast(l.ok, l.surface) >= 4.5)
        assertTrue(DockCore.contrast(l.warn, l.surface) >= 4.5)
        assertTrue(DockCore.contrast(l.bad, l.surface) >= 4.5)
        assertTrue(DockCore.contrast(d.text, d.background) >= 4.5)
        assertTrue(DockCore.contrast(d.muted, d.surface) >= 4.5)
        assertTrue(DockCore.contrast(d.ok, d.background) >= 4.5)
        assertTrue(DockCore.contrast(d.warn, d.background) >= 4.5)
        assertTrue(DockCore.contrast(d.bad, d.background) >= 4.5)
        assertTrue(DockCore.contrast(BulmaCore.ON_PRIMARY, BulmaCore.PRIMARY) >= 4.5)
    }
}
