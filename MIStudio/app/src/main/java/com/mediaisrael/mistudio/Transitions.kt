package com.mediaisrael.mistudio

import android.graphics.Color

/** 4 groups x 20 transition styles. plan() returns what the scene drawer should paint at progress p (0..1). */
object Fx {
    val groups = listOf("FADE", "MERGE", "ZOOM")

    private val wipeNames = listOf("Wipe right", "Wipe left", "Wipe down", "Wipe up", "Diagonal from top left", "Diagonal from top right",
        "Barn doors sideways", "Barn doors up and down", "Iris open", "Iris close", "Diamond open", "Diamond close", "Clock",
        "Clock reverse", "Vertical blinds", "Horizontal blinds", "Checkerboard", "Random squares", "Triple bars", "Corner circle")

    val names: Map<String, List<String>> = mapOf(
        "FADE" to listOf("Dissolve", "Dip to black", "Dip to white", "Dip to red", "Dip to blue", "Dip to gold", "Slow fade", "Fast fade",
            "Flicker", "Fade + zoom in", "Fade + zoom out", "Fade + slide left", "Fade + slide right", "Fade + slide up", "Fade + slide down",
            "Fade + tilt", "Stutter fade", "Film burn", "Flash", "Cinematic"),
        "MERGE" to listOf("Push left", "Push right", "Push up", "Push down", "Slide in from right", "Slide in from left", "Slide in from bottom",
            "Slide in from top", "Slide off left", "Slide off right", "Slide off up", "Slide off down", "Squeeze sideways", "Squeeze flat",
            "Flip card", "Flip over", "Spin in", "Spin out", "Split sideways", "Split up and down") + wipeNames,
        "ZOOM" to listOf("Zoom through", "Zoom out", "Punch in", "Pop", "Shrink away", "Grow from centre", "Zoom rotate in", "Zoom rotate out",
            "Zoom slide left", "Zoom slide right", "Spiral in", "Spiral out", "Whip zoom", "Grow from top left", "Grow from top right",
            "Grow from bottom left", "Grow from bottom right", "Drop in", "Bounce in", "Crash zoom")
    )

    /** Section headings shown inside the style picker: (first index, title). */
    val sections: Map<String, List<Pair<Int, String>>> = mapOf("MERGE" to listOf(0 to "SLIDES, PUSHES AND FLIPS", 20 to "WIPES AND SHAPES"))

    private fun cl(x: Float) = x.coerceIn(0f, 1f)
    private fun sm(x: Float) = x * x * (3f - 2f * x)
    private fun min1(x: Float) = x.coerceAtLeast(0.01f)
    private fun backOut(p: Float): Float { val c1 = 1.70158f; val c3 = c1 + 1f; val q = p - 1f; return 1f + c3 * q * q * q + c1 * q * q }

    fun plan(group: String, style: Int, p0: Float, a: List<SLayer>, b: List<SLayer>): List<SGroup> {
        val p = p0.coerceIn(0f, 1f)
        val i = style.coerceIn(0, 39)
        return when (group) {
            "FADE" -> fade(i.coerceAtMost(19), p, a, b)
            "MERGE" -> if (i >= 20) wipe(i - 20, p, a, b) else merge(i, p, a, b)
            "ZOOM" -> zoom(i.coerceAtMost(19), p, a, b)
            "WIPE" -> wipe(i.coerceAtMost(19), p, a, b)
            else -> listOf(SGroup(a, 1f - p), SGroup(b, p))
        }
    }

    private fun fade(i: Int, p: Float, a: List<SLayer>, b: List<SLayer>): List<SGroup> {
        fun dip(color: Int): List<SGroup> = listOf(SGroup(if (p < 0.5f) a else b), SGroup(emptyList(), fillColor = color, fillA = 1f - Math.abs(2f * p - 1f)))
        fun cross(q: Float): List<SGroup> = listOf(SGroup(a, 1f - q), SGroup(b, q))
        return when (i) {
            0 -> cross(p)
            1 -> dip(Color.BLACK)
            2 -> dip(Color.WHITE)
            3 -> dip(0xFFE11D48.toInt())
            4 -> dip(0xFF2563EB.toInt())
            5 -> dip(0xFFF59E0B.toInt())
            6 -> cross(sm(p))
            7 -> cross(1f - (1f - p) * (1f - p))
            8 -> cross(cl(p + 0.25f * Math.sin(p * 40.0).toFloat() * (1f - p)))
            9 -> listOf(SGroup(a, 1f - p), SGroup(b, p, 1.15f - 0.15f * p))
            10 -> listOf(SGroup(a, 1f - p, 1f + 0.15f * p), SGroup(b, p))
            11 -> listOf(SGroup(a, 1f - p), SGroup(b, p, dx = 0.1f * (1f - p)))
            12 -> listOf(SGroup(a, 1f - p), SGroup(b, p, dx = -0.1f * (1f - p)))
            13 -> listOf(SGroup(a, 1f - p), SGroup(b, p, dy = 0.1f * (1f - p)))
            14 -> listOf(SGroup(a, 1f - p), SGroup(b, p, dy = -0.1f * (1f - p)))
            15 -> listOf(SGroup(a, 1f - p), SGroup(b, p, rot = 6f * (1f - p)))
            16 -> cross(Math.round(p * 6f) / 6f)
            17 -> listOf(SGroup(a, 1f - p), SGroup(b, p), SGroup(emptyList(), fillColor = 0xFFFF8A00.toInt(), fillA = 0.75f * Math.sin(Math.PI * p).toFloat()))
            18 -> listOf(SGroup(if (p < 0.5f) a else b), SGroup(emptyList(), fillColor = Color.WHITE, fillA = cl(1f - Math.abs(2f * p - 1f) * 4f)))
            else -> listOf(SGroup(a, 1f - cl(p / 0.35f)), SGroup(b, cl((p - 0.65f) / 0.35f)))
        }
    }

    private fun merge(i: Int, p: Float, a: List<SLayer>, b: List<SLayer>): List<SGroup> {
        val q = 1f - p
        return when (i) {
            0 -> listOf(SGroup(a, dx = -p), SGroup(b, dx = q))
            1 -> listOf(SGroup(a, dx = p), SGroup(b, dx = -q))
            2 -> listOf(SGroup(a, dy = -p), SGroup(b, dy = q))
            3 -> listOf(SGroup(a, dy = p), SGroup(b, dy = -q))
            4 -> listOf(SGroup(a), SGroup(b, dx = q))
            5 -> listOf(SGroup(a), SGroup(b, dx = -q))
            6 -> listOf(SGroup(a), SGroup(b, dy = q))
            7 -> listOf(SGroup(a), SGroup(b, dy = -q))
            8 -> listOf(SGroup(b), SGroup(a, dx = -p))
            9 -> listOf(SGroup(b), SGroup(a, dx = p))
            10 -> listOf(SGroup(b), SGroup(a, dy = -p))
            11 -> listOf(SGroup(b), SGroup(a, dy = p))
            12 -> listOf(SGroup(a, sx = min1(q)), SGroup(b, sx = min1(p)))
            13 -> listOf(SGroup(a, sy = min1(q)), SGroup(b, sy = min1(p)))
            14 -> if (p < 0.5f) listOf(SGroup(a, sx = min1(1f - 2f * p))) else listOf(SGroup(b, sx = min1(2f * p - 1f)))
            15 -> if (p < 0.5f) listOf(SGroup(a, sy = min1(1f - 2f * p))) else listOf(SGroup(b, sy = min1(2f * p - 1f)))
            16 -> listOf(SGroup(a), SGroup(b, p, 0.3f + 0.7f * p, rot = -180f * q))
            17 -> listOf(SGroup(b), SGroup(a, q, 1f - 0.7f * p, rot = 180f * p))
            18 -> listOf(SGroup(b), SGroup(a, dx = -p / 2f, clip = 21), SGroup(a, dx = p / 2f, clip = 22))
            else -> listOf(SGroup(b), SGroup(a, dy = -p / 2f, clip = 23), SGroup(a, dy = p / 2f, clip = 24))
        }
    }

    private fun zoom(i: Int, p: Float, a: List<SLayer>, b: List<SLayer>): List<SGroup> {
        val q = 1f - p
        return when (i) {
            0 -> listOf(SGroup(a, q, 1f + 0.6f * p), SGroup(b, p, 0.7f + 0.3f * p))
            1 -> listOf(SGroup(a, q, 1f - 0.4f * p), SGroup(b, p, 1.4f - 0.4f * p))
            2 -> listOf(SGroup(a), SGroup(b, cl(p * 2f), 0.3f + 0.7f * p))
            3 -> listOf(SGroup(a), SGroup(b, cl(p * 3f), min1(backOut(p))))
            4 -> listOf(SGroup(b), SGroup(a, 1f - p * p, min1(q)))
            5 -> listOf(SGroup(a), SGroup(b, 1f, min1(p)))
            6 -> listOf(SGroup(a), SGroup(b, p, 0.5f + 0.5f * p, rot = -90f * q))
            7 -> listOf(SGroup(b), SGroup(a, q, 1f + 0.6f * p, rot = 90f * p))
            8 -> listOf(SGroup(a, q, 1f + 0.4f * p, dx = -0.3f * p), SGroup(b, p, 1.2f - 0.2f * p, dx = 0.2f * q))
            9 -> listOf(SGroup(a, q, 1f + 0.4f * p, dx = 0.3f * p), SGroup(b, p, 1.2f - 0.2f * p, dx = -0.2f * q))
            10 -> listOf(SGroup(a), SGroup(b, p, min1(p), rot = -360f * q))
            11 -> listOf(SGroup(b), SGroup(a, q, min1(q), rot = 360f * p))
            12 -> listOf(SGroup(a, q, 1f + 2f * p * p), SGroup(b, p, 0.5f + 0.5f * p))
            13 -> listOf(SGroup(a), SGroup(b, 1f, min1(p), px = 0f, py = 0f))
            14 -> listOf(SGroup(a), SGroup(b, 1f, min1(p), px = 1f, py = 0f))
            15 -> listOf(SGroup(a), SGroup(b, 1f, min1(p), px = 0f, py = 1f))
            16 -> listOf(SGroup(a), SGroup(b, 1f, min1(p), px = 1f, py = 1f))
            17 -> listOf(SGroup(a), SGroup(b, cl(p * 2f), 1.3f - 0.3f * p, dy = -0.6f * q))
            18 -> listOf(SGroup(a), SGroup(b, cl(p * 4f), min1(1f - q * q * Math.cos(p * 12.0).toFloat())))
            else -> listOf(SGroup(a, q, 1f + 4f * p * p * p), SGroup(b, p * p, 2f - p))
        }
    }

    private fun wipe(i: Int, p: Float, a: List<SLayer>, b: List<SLayer>): List<SGroup> {
        val q = 1f - p
        return when (i) {
            in 0..8 -> listOf(SGroup(a), SGroup(b, clip = i + 1, clipP = p))
            9 -> listOf(SGroup(b), SGroup(a, clip = 9, clipP = q))
            10 -> listOf(SGroup(a), SGroup(b, clip = 10, clipP = p))
            11 -> listOf(SGroup(b), SGroup(a, clip = 10, clipP = q))
            12 -> listOf(SGroup(a), SGroup(b, clip = 11, clipP = p))
            13 -> listOf(SGroup(b), SGroup(a, clip = 11, clipP = q))
            14 -> listOf(SGroup(a), SGroup(b, clip = 12, clipP = p))
            15 -> listOf(SGroup(a), SGroup(b, clip = 13, clipP = p))
            16 -> listOf(SGroup(a), SGroup(b, clip = 14, clipP = p))
            17 -> listOf(SGroup(a), SGroup(b, clip = 15, clipP = p))
            18 -> listOf(SGroup(a), SGroup(b, clip = 16, clipP = p))
            else -> listOf(SGroup(a), SGroup(b, clip = 17, clipP = p))
        }
    }
}
