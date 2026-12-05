package dev.plhome

import kotlin.math.abs

/**
 * Bulma 1.0.4's default colours, radii and the dashboard's surface and status colours, used by
 * the phone screens so they look like the dashboard and website. Pure Kotlin (no Android types),
 * so the colour maths and contrast are unit-tested on the JVM.
 */
object BulmaCore {
    /** Bulma's default hue, saturation and lightness per colour (its --bulma-*-h / -s / -l). */
    val PRIMARY = hsl(171f, 1f, 0.41f)
    val LINK = hsl(233f, 1f, 0.63f)
    val INFO = hsl(198f, 1f, 0.70f)

    /** Bulma sets dark text on the bright primary (its "primary-invert"). */
    val ON_PRIMARY = hsl(0f, 0f, 0.04f)

    /** Corner radii in dp: Bulma's small, default and large radii (0.25rem, 0.375rem, 0.75rem). */
    const val RADIUS_SMALL = 4
    const val RADIUS = 6
    const val RADIUS_LARGE = 12

    /** The dashboard's light theme (app/src/main/assets/dashboard.html). */
    object Light {
        val background = 0xFFF6F7F9.toInt()
        val surface = 0xFFFFFFFF.toInt()
        val surfaceLow = 0xFFFAFBFC.toInt()
        val surfaceContainer = 0xFFF0F2F5.toInt()
        val surfaceHigh = 0xFFE8EBF0.toInt()
        val surfaceHighest = 0xFFE3E6EB.toInt()
        val text = 0xFF15171C.toInt()
        val muted = 0xFF596375.toInt()
        val outline = 0xFF7C8596.toInt()
        val ok = 0xFF137035.toInt()
        val warn = 0xFFA84B08.toInt()
        val bad = 0xFFC62828.toInt()
    }

    /** The dashboard's dark theme. */
    object Dark {
        val background = 0xFF101114.toInt()
        val surface = 0xFF18191E.toInt()
        val surfaceContainer = 0xFF1E2026.toInt()
        val surfaceHigh = 0xFF262930.toInt()
        val surfaceLowest = 0xFF0B0C0F.toInt()
        val line = 0xFF30333D.toInt()
        val text = 0xFFF0F1F5.toInt()
        val muted = 0xFFA0A8B8.toInt()
        val outline = 0xFF6B7385.toInt()
        val ok = 0xFF4ADE80.toInt()
        val warn = 0xFFFBBF24.toInt()
        val bad = 0xFFF87171.toInt()
    }

    /** Opaque ARGB colour from HSL: hue in degrees, saturation and lightness in 0..1. */
    fun hsl(hue: Float, saturation: Float, lightness: Float): Int {
        val h = ((hue % 360f) + 360f) % 360f / 60f
        val c = (1f - abs(2f * lightness - 1f)) * saturation
        val x = c * (1f - abs(h % 2f - 1f))
        val m = lightness - c / 2f
        val (r, g, b) = when (h.toInt()) {
            0 -> Triple(c, x, 0f)
            1 -> Triple(x, c, 0f)
            2 -> Triple(0f, c, x)
            3 -> Triple(0f, x, c)
            4 -> Triple(x, 0f, c)
            else -> Triple(c, 0f, x)
        }
        return rgb(r + m, g + m, b + m)
    }

    private fun rgb(r: Float, g: Float, b: Float): Int {
        fun ch(v: Float) = (v.coerceIn(0f, 1f) * 255f + 0.5f).toInt()
        return (0xFF shl 24) or (ch(r) shl 16) or (ch(g) shl 8) or ch(b)
    }
}
