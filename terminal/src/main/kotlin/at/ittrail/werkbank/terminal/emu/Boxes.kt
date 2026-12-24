package at.ittrail.werkbank.terminal.emu

/**
 * Kästchen- und Blockzeichen aus Rechtecken, auf ganze Pixel gerechnet. Aus einer Schrift kämen sie mit Lücken zwischen den Zeilen, weil
 * die Zeile höher ist als das Zeichen.
 */
internal object Boxes {
    /** Je Zeichen ab U+2500 vier Ziffern für links, oben, rechts, unten: 0 nichts, 1 dünn, 2 dick, 3 doppelt. Aus den Unicode-Namen erzeugt. */
    private const val ARMS =
        "1010202001010202000000000000000000000000000000000011002100120022" +
        "1001200110022002011001200210022011002100120022000111012102110112" +
        "0212022101220222110121011201110212022201210222021011201110212021" +
        "1012201210222022111021101120212012102210122022201111211111212121" +
        "1211111212122211122121121122222121222212122222220000000000000000" +
        "3030030300310013003330011003300301300310033031001300330001310313" +
        "0333310113033303303110133033313013103330313113133333000000000000" +
        "0000000000000000100001000010000120000200002000021020010220100201"
    /** Teile des Quadrats ab U+2596: 1 oben links, 2 oben rechts, 4 unten links, 8 unten rechts */
    private val QUARTERS = intArrayOf(4, 8, 1, 13, 9, 7, 11, 2, 6, 14)

    /** Rechtecke zu [code] in einer Zelle [w] mal [h], je vier Zahlen: links, oben, rechts, unten. `null`: Das zeichnet jemand anderes. */
    fun rects(code: Int, w: Int, h: Int, thin: Int): IntArray? = when (code) {
        0x2504, 0x2505 -> dashes(3, w, h, thin, code and 1 == 1, false)
        0x2506, 0x2507 -> dashes(3, w, h, thin, code and 1 == 1, true)
        0x2508, 0x2509 -> dashes(4, w, h, thin, code and 1 == 1, false)
        0x250A, 0x250B -> dashes(4, w, h, thin, code and 1 == 1, true)
        0x254C, 0x254D -> dashes(2, w, h, thin, code and 1 == 1, false)
        0x254E, 0x254F -> dashes(2, w, h, thin, code and 1 == 1, true)
        in 0x256D..0x2573 -> null
        in 0x2500..0x257F -> lines(code - 0x2500, w, h, thin)
        0x2580 -> intArrayOf(0, 0, w, h - part(h, 4))
        in 0x2581..0x2588 -> intArrayOf(0, h - part(h, code - 0x2580), w, h)
        in 0x2589..0x258F -> intArrayOf(0, 0, part(w, 0x2590 - code), h)
        0x2590 -> intArrayOf(part(w, 4), 0, w, h)
        0x2594 -> intArrayOf(0, 0, w, part(h, 1))
        0x2595 -> intArrayOf(w - part(w, 1), 0, w, h)
        in 0x2596..0x259F -> quarters(QUARTERS[code - 0x2596], w, h)
        else -> null
    }
    /** Deckkraft der Raster ░▒▓, sonst 0 */
    fun shade(code: Int): Float = if (code in 0x2591..0x2593) (code - 0x2590) / 4f else 0f

    fun heavy(thin: Int): Int = thin + 2 * maxOf(1, thin / 2)
    private fun part(n: Int, eighths: Int): Int = maxOf(1, (n * eighths + 4) / 8)

    private fun quarters(which: Int, w: Int, h: Int): IntArray {
        val x = part(w, 4)
        val y = h - part(h, 4)
        val out = Out()
        if (which and 1 != 0) out.add(0, 0, x, y)
        if (which and 2 != 0) out.add(x, 0, w, y)
        if (which and 4 != 0) out.add(0, y, x, h)
        if (which and 8 != 0) out.add(x, y, w, h)
        return out.done()
    }

    private fun dashes(n: Int, w: Int, h: Int, thin: Int, heavy: Boolean, upright: Boolean): IntArray {
        val long = if (upright) h else w
        val t = if (heavy) heavy(thin) else thin
        val at = ((if (upright) w else h) - t) / 2
        val gap = maxOf(1, long / (n * 4))
        val out = Out()
        for (i in 0 until n) {
            val a = i * long / n + gap / 2
            val b = (i + 1) * long / n - (gap - gap / 2)
            if (upright) out.add(at, a, at + t, b) else out.add(a, at, b, at + t)
        }
        return out.done()
    }

    private fun lines(i: Int, w: Int, h: Int, t: Int): IntArray {
        fun arm(k: Int) = ARMS[i * 4 + k] - '0'
        val left = arm(0); val up = arm(1); val right = arm(2); val down = arm(3)
        val out = Out()
        arm(left, right, up, down, w, h, t, false) { a, b, from, to -> out.add(from, a, to, b) }
        arm(right, left, up, down, w, h, t, true) { a, b, from, to -> out.add(from, a, to, b) }
        arm(up, down, left, right, h, w, t, false) { a, b, from, to -> out.add(a, from, b, to) }
        arm(down, up, left, right, h, w, t, true) { a, b, from, to -> out.add(a, from, b, to) }
        return out.done()
    }

    /**
     * Ein Arm vom Rand zur Mitte. [before] und [after] sind die Arme quer dazu, [n] ist die Länge der Zelle in Richtung des Arms, [m] quer.
     * [far]: Der Arm kommt vom rechten oder unteren Rand.
     */
    private inline fun arm(weight: Int, opposite: Int, before: Int, after: Int, n: Int, m: Int, t: Int, far: Boolean, add: (Int, Int, Int, Int) -> Unit) {
        if (weight == 0) return
        for (side in if (weight == 3) DOUBLE else SINGLE) {
            val here = if (side < 0) before else after
            val there = if (side < 0) after else before
            val end = when {
                side == 0 && opposite != 0 -> n / 2
                side == 0 && before != 0 && after != 0 -> near(maxOf(before, after), n, t, far)
                side == 0 -> if (before + after != 0) beyond(maxOf(before, after), n, t, far) else n / 2
                here != 0 -> near(here, n, t, far)
                opposite != 0 -> n / 2
                there != 0 -> beyond(there, n, t, far)
                else -> n / 2
            }
            val thick = if (weight == 2) heavy(t) else t
            val a = (m - thick) / 2 + side * t
            if (far) add(a, a + thick, end, n) else add(a, a + thick, 0, end)
        }
    }
    /** Bis zur nächsten Linie des Querarms */
    private fun near(cross: Int, n: Int, t: Int, far: Boolean): Int {
        if (cross == 3) return (n - t) / 2 + (if (far) t else 0)
        val c = if (cross == 2) heavy(t) else t
        return (n - c) / 2 + (if (far) 0 else c)
    }
    /** Bis hinter seine letzte Linie, damit die Ecke gefüllt ist */
    private fun beyond(cross: Int, n: Int, t: Int, far: Boolean): Int = if (cross != 3) near(cross, n, t, far) else (n - t) / 2 + (if (far) -t else 2 * t)

    private val SINGLE = intArrayOf(0)
    private val DOUBLE = intArrayOf(-1, 1)

    private class Out {
        private var all = IntArray(16)
        private var n = 0
        fun add(l: Int, t: Int, r: Int, b: Int) {
            if (r <= l || b <= t) return
            if (n + 4 > all.size) all = all.copyOf(all.size * 2)
            all[n++] = l; all[n++] = t; all[n++] = r; all[n++] = b
        }
        fun done(): IntArray = all.copyOf(n)
    }
}
