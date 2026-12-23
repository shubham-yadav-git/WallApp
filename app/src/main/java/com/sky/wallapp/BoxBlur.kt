package com.sky.wallapp

/** Box blur over packed ARGB pixels; three passes look like a gaussian. The result is opaque. */
object BoxBlur {

    private const val PASSES = 3
    private const val OPAQUE = 0xFF shl 24

    /** Blurs [pixels] ([w] x [h]) in place with a [radius] in pixels. Edges repeat. */
    fun blur(pixels: IntArray, w: Int, h: Int, radius: Int) {
        if (radius <= 0) return
        val scratch = IntArray(pixels.size)
        repeat(PASSES) {
            pass(pixels, scratch, w, h, radius, horizontal = true)
            pass(scratch, pixels, w, h, radius, horizontal = false)
        }
    }

    private fun pass(src: IntArray, dst: IntArray, w: Int, h: Int, r: Int, horizontal: Boolean) {
        val lines = if (horizontal) h else w
        val length = if (horizontal) w else h
        val step = if (horizontal) 1 else w
        val window = 2 * r + 1
        for (line in 0 until lines) {
            val start = if (horizontal) line * w else line
            var red = 0
            var green = 0
            var blue = 0
            for (i in -r..r) {
                val p = src[start + i.coerceIn(0, length - 1) * step]
                red += p shr 16 and 0xFF
                green += p shr 8 and 0xFF
                blue += p and 0xFF
            }
            for (i in 0 until length) {
                dst[start + i * step] = OPAQUE or (red / window shl 16) or (green / window shl 8) or (blue / window)
                val add = src[start + (i + r + 1).coerceAtMost(length - 1) * step]
                val remove = src[start + (i - r).coerceAtLeast(0) * step]
                red += (add shr 16 and 0xFF) - (remove shr 16 and 0xFF)
                green += (add shr 8 and 0xFF) - (remove shr 8 and 0xFF)
                blue += (add and 0xFF) - (remove and 0xFF)
            }
        }
    }
}
