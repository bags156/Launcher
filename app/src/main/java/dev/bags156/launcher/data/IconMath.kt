package dev.bags156.launcher.data

/** Pixel checks for shaping icons, kept apart from Android graphics so they can be tested. */
internal object IconMath {
    /** True if an icon (ARGB pixels, size × size) is opaque near the middle of all four edges: it fills its square. */
    fun fillsSquare(px: IntArray, size: Int): Boolean {
        val i = (size * 0.06f).toInt()
        val m = size / 2
        return listOf(m to i, i to m, size - 1 - i to m, m to size - 1 - i).all { (x, y) -> (px[y * size + x] ushr 24) > 200 }
    }
}
