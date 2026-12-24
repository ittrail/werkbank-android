package at.ittrail.werkbank.terminal.emu

import kotlin.math.ceil
import kotlin.math.pow
import kotlin.math.roundToInt

/** 256 Farben, dazu Schrift, Grund und Schreibmarke. Programme dürfen sie ändern und abfragen. Werte sind 0xRRGGBB. */
internal class Palette {
    private var base = IntArray(SIZE)
    private val now = IntArray(SIZE)
    /** Zählt Änderungen: Danach muss alles neu gezeichnet werden */
    var version = 0
        private set

    operator fun get(slot: Int): Int = now[slot]
    operator fun set(slot: Int, rgb: Int) { if (now[slot] != rgb) { now[slot] = rgb; version++ } }
    fun restore(slot: Int) = set(slot, base[slot])
    fun restoreAll() { for (i in 0 until 256) restore(i) }

    /** Setzt das Thema. Was ein Programm selbst eingestellt hat, bleibt. */
    fun theme(ansi: IntArray, foreground: Int, background: Int, cursor: Int) {
        val next = IntArray(SIZE)
        ansi.copyInto(next, 0, 0, 16)
        for (i in 0 until 216) next[16 + i] = (LEVELS[i / 36] shl 16) or (LEVELS[i / 6 % 6] shl 8) or LEVELS[i % 6]
        for (i in 0 until 24) next[232 + i] = (8 + i * 10) * 0x010101
        next[FOREGROUND] = foreground; next[BACKGROUND] = background; next[CURSOR] = cursor
        for (i in 0 until SIZE) if (now[i] == base[i]) now[i] = next[i]
        base = next; version++
    }

    companion object {
        const val FOREGROUND = 256
        const val BACKGROUND = 257
        const val CURSOR = 258
        private const val SIZE = 259
        private val LEVELS = intArrayOf(0, 0x5F, 0x87, 0xAF, 0xD7, 0xFF)

        fun describe(rgb: Int): String {
            fun part(v: Int) = (v and 255).toString(16).padStart(2, '0').let { it + it }
            return "rgb:${part(rgb shr 16)}/${part(rgb shr 8)}/${part(rgb)}"
        }

        /** `rgb:r/g/b` mit ein bis vier Stellen je Teil, oder `#rgb` in denselben Längen */
        fun parse(spec: String): Int? {
            val low = spec.lowercase()
            if (low.startsWith("rgb:")) {
                val parts = low.substring(4).split('/')
                val n = parts[0].length
                if (parts.size != 3 || n !in 1..4 || parts.any { it.length != n || !it.all(::hex) }) return null
                val top = (1 shl (4 * n)) - 1
                return parts.fold(0) { sum, s -> (sum shl 8) or (s.toInt(16) / top.toDouble() * 255).roundToInt() }
            }
            if (!low.startsWith("#")) return null
            val s = low.substring(1)
            if (s.length !in intArrayOf(3, 6, 9, 12) || !s.all(::hex)) return null
            val n = s.length / 3
            return (0..2).fold(0) { sum, i ->
                val v = s.substring(i * n, i * n + n).toInt(16)
                (sum shl 8) or when (n) { 1 -> v shl 4; 2 -> v; 3 -> v shr 4; else -> v shr 8 }
            }
        }
        private fun hex(c: Char) = c in '0'..'9' || c in 'a'..'f'
    }
}

/** Hebt schwach lesbare Farben an, mit denselben Schritten wie `ensureContrastRatio` in xterm.js */
internal object Contrast {
    private val linear = DoubleArray(256) { val s = it / 255.0; if (s <= 0.03928) s / 12.92 else ((s + 0.055) / 1.055).pow(2.4) }

    private fun luminance(rgb: Int): Double = linear[rgb shr 16 and 255] * 0.2126 + linear[rgb shr 8 and 255] * 0.7152 + linear[rgb and 255] * 0.0722
    private fun ratio(a: Double, b: Double): Double = if (a < b) (b + 0.05) / (a + 0.05) else (a + 0.05) / (b + 0.05)
    fun ratio(a: Int, b: Int): Double = ratio(luminance(a), luminance(b))

    fun ensure(background: Int, foreground: Int, wanted: Double): Int {
        val bg = luminance(background)
        val fg = luminance(foreground)
        if (ratio(bg, fg) >= wanted) return foreground
        val first = shift(bg, foreground, wanted, up = fg >= bg)
        val got = ratio(bg, luminance(first))
        if (got >= wanted) return first
        val second = shift(bg, foreground, wanted, up = fg < bg)
        return if (got > ratio(bg, luminance(second))) first else second
    }
    private fun shift(bg: Double, from: Int, wanted: Double, up: Boolean): Int {
        var r = from shr 16 and 255
        var g = from shr 8 and 255
        var b = from and 255
        val end = if (up) 255 else 0
        while (ratio(bg, luminance((r shl 16) or (g shl 8) or b)) < wanted && (r != end || g != end || b != end)) {
            r = step(r, up); g = step(g, up); b = step(b, up)
        }
        return (r shl 16) or (g shl 8) or b
    }
    private fun step(v: Int, up: Boolean): Int = if (up) minOf(255, v + ceil((255 - v) * 0.1).toInt()) else v - ceil(v * 0.1).toInt()
}
