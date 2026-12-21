package dev.bags156.launcher

import dev.bags156.launcher.data.IconMath
import dev.bags156.launcher.ui.GlassMath
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GlassTest {
    @Test fun aSurfaceMapsOntoTheCroppedPhoto() {
        // A 2000×1000 photo on a 1000×2000 screen: scaled ×2, its middle 500 px wide is shown.
        val r = GlassMath.photoRect(100f, 200f, 800f, 400f, 1000f, 2000f, 2000, 1000)
        assertEquals(listOf(800, 100, 400, 200), r?.toList())
        // clamped to the photo, and nothing for an empty or off-photo rectangle
        assertEquals(listOf(700, 0, 100, 50), GlassMath.photoRect(-100f, -100f, 200f, 200f, 1000f, 2000f, 2000, 1000)?.toList())
        assertNull(GlassMath.photoRect(0f, 0f, 0f, 10f, 1000f, 2000f, 2000, 1000))
        // a surface partly off the photo gets no slice of its own
        assertNull(GlassMath.photoRect(-100f, -100f, 200f, 200f, 1000f, 2000f, 2000, 1000, whole = true))
        assertEquals(listOf(800, 100, 400, 200), GlassMath.photoRect(100f, 200f, 800f, 400f, 1000f, 2000f, 2000, 1000, whole = true)?.toList())
    }

    @Test fun darkPhotoAreasGetALittleFrost() {
        assertEquals(0.0, GlassMath.liftAlpha(0.7f).toDouble(), 1e-6)
        assertEquals(0.24, GlassMath.liftAlpha(0.05f).toDouble(), 1e-6)
        assertTrue(GlassMath.liftAlpha(0.3f) in 0.1f..0.2f)
        val black = 0xFF000000.toInt()
        val white = 0xFFFFFFFF.toInt()
        assertEquals(0.0, GlassMath.luminance(black).toDouble(), 1e-6)
        assertEquals(1.0, GlassMath.luminance(white).toDouble(), 1e-4)
        // half black, half white averages to mid grey
        val px = intArrayOf(black, white, black, white)
        assertEquals(0xFF7F7F7F.toInt(), GlassMath.average(px, 2, 2, 0, 0, 2, 2))
        assertEquals(white, GlassMath.brighten(0xFFD0D0D0.toInt()))
    }

    @Test fun iconsThatFillTheirSquareAreCutNotTiled() {
        val size = 50
        val full = IntArray(size * size) { 0xFF336699.toInt() }
        assertTrue(IconMath.fillsSquare(full, size))
        // a round logo with transparent corners and edges gets a tile instead
        val round = IntArray(size * size) { i ->
            val x = i % size - 24.5; val y = i / size - 24.5
            if (x * x + y * y < 18.0 * 18.0) 0xFF336699.toInt() else 0
        }
        assertEquals(false, IconMath.fillsSquare(round, size))
    }
}
