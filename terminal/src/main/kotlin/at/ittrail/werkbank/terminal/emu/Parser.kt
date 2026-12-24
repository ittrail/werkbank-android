package at.ittrail.werkbank.terminal.emu

/** Empfängt, was der Parser erkannt hat. [id] ist wie in xterm.js aus Vorzeichen, Zwischenzeichen und Endzeichen zusammengesetzt. */
internal interface Commands {
    fun print(codes: IntArray, start: Int, end: Int)
    fun control(code: Int)
    fun csi(id: Int, p: Params)
    fun esc(id: Int)
    fun osc(id: Int, text: String)
    fun dcs(id: Int, text: String)
}

/** Zahlen einer Steuerfolge, mit Unterwerten hinter Doppelpunkten */
internal class Params {
    val values = IntArray(MAX)
    var size = 0
        private set
    private val subs = IntArray(MAX)
    private var subSize = 0
    private val subFrom = IntArray(MAX)
    private val subTo = IntArray(MAX)
    private var full = false
    private var subFull = false
    private var inSub = false

    operator fun get(i: Int): Int = if (i < size) values[i] else 0
    /** Der Wert, wobei 0 und nichts dasselbe wie 1 heißen */
    fun count(i: Int = 0): Int = this[i].let { if (it == 0) 1 else it }
    fun hasSubs(i: Int): Boolean = subTo[i] > subFrom[i]
    fun subCount(i: Int): Int = subTo[i] - subFrom[i]
    fun sub(i: Int, k: Int): Int = subs[subFrom[i] + k]

    fun reset() { size = 0; subSize = 0; full = false; subFull = false; inSub = false; add() }
    fun add() {
        inSub = false
        if (size >= MAX) { full = true; return }
        subFrom[size] = subSize; subTo[size] = subSize
        values[size++] = 0
    }
    fun addSub() {
        inSub = true
        if (size == 0) return
        if (full || subSize >= MAX) { subFull = true; return }
        subs[subSize++] = -1
        subTo[size - 1]++
    }
    fun digit(d: Int) {
        if (full || (inSub && (subFull || subSize == 0))) return
        val store = if (inSub) subs else values
        val i = (if (inSub) subSize else size) - 1
        val had = store[i]
        store[i] = if (had == -1) d else minOf(had.toLong() * 10 + d, Int.MAX_VALUE.toLong()).toInt()
    }
    private companion object { const val MAX = 32 }
}

/** Zustandsautomat für VT500-Folgen nach https://vt100.net/emu/dec_ansi_parser, Übergänge wie in xterm.js */
internal class Parser(private val out: Commands) {
    private var state = GROUND
    private val params = Params().apply { reset() }
    private var collect = 0
    /** Breite und Verbund des letzten Zeichens, damit Beizeichen über zwei Aufrufe hinweg richtig landen */
    var joined = 0

    private val text = StringBuilder()
    private var textFull = false
    private var oscId = -1
    private var oscPart = OSC_ID
    private var dcsId = 0

    fun reset() { state = GROUND; params.reset(); collect = 0; joined = 0; text.setLength(0); oscPart = OSC_ID; oscId = -1 }

    private fun clear() { params.reset(); collect = 0 }

    fun parse(data: IntArray, length: Int) {
        var i = 0
        while (i < length) {
            var code = data[i]
            val t = TABLE[(state shl 8) or (if (code < 0xA0) code else 0xA0)].toInt()
            var next = t and 15
            when (t shr 4) {
                PRINT -> {
                    var j = i + 1
                    while (j < length) { val c = data[j]; if (c < 0x20 || (c > 0x7E && c < 0xA0)) break; j++ }
                    out.print(data, i, j)
                    i = j - 1
                }
                EXECUTE -> { out.control(code); joined = 0 }
                CSI -> { out.csi((collect shl 8) or code, params); joined = 0 }
                PARAM -> {
                    while (true) {
                        when (code) { 0x3B -> params.add(); 0x3A -> params.addSub(); else -> params.digit(code - 48) }
                        if (++i >= length) break
                        code = data[i]
                        if (code < 0x30 || code > 0x3B) break
                    }
                    i--
                }
                COLLECT -> collect = (collect shl 8) or code
                ESC -> { out.esc((collect shl 8) or code); joined = 0 }
                CLEAR -> clear()
                DCS_HOOK -> { dcsId = (collect shl 8) or code; text.setLength(0); textFull = false }
                DCS_PUT -> {
                    var j = i + 1
                    while (j < length) { val c = data[j]; if (c == 0x18 || c == 0x1A || c == 0x1B || (c > 0x7F && c < 0xA0)) break; j++ }
                    put(data, i, j)
                    i = j - 1
                }
                DCS_END -> {
                    if (code != 0x18 && code != 0x1A && !textFull) out.dcs(dcsId, text.toString())
                    text.setLength(0)
                    if (code == 0x1B) next = ESCAPE
                    clear(); joined = 0
                }
                OSC_START -> { text.setLength(0); textFull = false; oscId = -1; oscPart = OSC_ID }
                OSC_PUT -> {
                    var j = i + 1
                    while (j < length) { val c = data[j]; if (c < 0x20 || (c > 0x7F && c < 0xA0)) break; j++ }
                    osc(data, i, j)
                    i = j - 1
                }
                OSC_END -> {
                    if (code != 0x18 && code != 0x1A && !textFull && oscPart != OSC_BROKEN) out.osc(oscId, text.toString())
                    text.setLength(0); oscId = -1; oscPart = OSC_ID
                    if (code == 0x1B) next = ESCAPE
                    clear(); joined = 0
                }
            }
            state = next
            i++
        }
    }

    private fun osc(data: IntArray, start: Int, end: Int) {
        var i = start
        if (oscPart == OSC_BROKEN) return
        while (oscPart == OSC_ID && i < end) {
            val c = data[i++]
            if (c == 0x3B) { oscPart = OSC_TEXT; break }
            if (c < 0x30 || c > 0x39) { oscPart = OSC_BROKEN; return }
            oscId = minOf(maxOf(oscId, 0).toLong() * 10 + c - 48, Int.MAX_VALUE.toLong()).toInt()
        }
        put(data, i, end)
    }

    private fun put(data: IntArray, start: Int, end: Int) {
        if (textFull) return
        for (i in start until end) text.appendCodePoint(data[i])
        if (text.length > MAX_TEXT) { text.setLength(0); text.trimToSize(); textFull = true }
    }

    private companion object {
        /** xterm.js erlaubt 10 MB. Am Handy ist das zu viel, und kein bekannter Befehl braucht mehr als eine Webadresse. */
        const val MAX_TEXT = 100_000
        const val OSC_ID = 0
        const val OSC_TEXT = 1
        const val OSC_BROKEN = 2

        const val GROUND = 0
        const val ESCAPE = 1
        const val ESCAPE_INTERMEDIATE = 2
        const val CSI_ENTRY = 3
        const val CSI_PARAM = 4
        const val CSI_INTERMEDIATE = 5
        const val CSI_IGNORE = 6
        const val STRING = 7 // SOS, PM, APC: wird überlesen
        const val OSC_STRING = 8
        const val DCS_ENTRY = 9
        const val DCS_PARAM = 10
        const val DCS_IGNORE = 11
        const val DCS_INTERMEDIATE = 12
        const val DCS_PASSTHROUGH = 13

        const val IGNORE = 0
        const val PRINT = 1
        const val EXECUTE = 2
        const val OSC_START = 3
        const val OSC_PUT = 4
        const val OSC_END = 5
        const val CSI = 6
        const val PARAM = 7
        const val COLLECT = 8
        const val ESC = 9
        const val CLEAR = 10
        const val DCS_HOOK = 11
        const val DCS_PUT = 12
        const val DCS_END = 13

        val TABLE = ShortArray(14 * 256).also { t ->
            fun put(state: Int, codes: Iterable<Int>, action: Int, next: Int) { for (c in codes) t[(state shl 8) or c] = ((action shl 4) or next).toShort() }
            fun put(state: Int, code: Int, action: Int, next: Int) = put(state, listOf(code), action, next)
            val print = 0x20..0x7E
            val control = (0x00..0x17) + 0x19 + (0x1C..0x1F)
            val digits = 0x30..0x3B
            val marks = 0x3C..0x3F
            val between = 0x20..0x2F
            val finals = 0x40..0x7E
            val all = 0..0xFF

            // Was nirgends vorkommt, wird überlesen und führt zurück an den Anfang
            for (s in 0..13) put(s, all, IGNORE, GROUND)
            put(GROUND, print, PRINT, GROUND)
            for (s in 0..13) {
                put(s, listOf(0x18, 0x1A, 0x99, 0x9A) + (0x80..0x97), EXECUTE, GROUND)
                put(s, 0x9C, IGNORE, GROUND)
                put(s, 0x1B, CLEAR, ESCAPE)
                put(s, 0x9D, OSC_START, OSC_STRING)
                put(s, listOf(0x98, 0x9E, 0x9F), IGNORE, STRING)
                put(s, 0x9B, CLEAR, CSI_ENTRY)
                put(s, 0x90, CLEAR, DCS_ENTRY)
            }
            for (s in intArrayOf(GROUND, ESCAPE, CSI_ENTRY, CSI_PARAM, CSI_IGNORE, CSI_INTERMEDIATE, ESCAPE_INTERMEDIATE)) put(s, control, EXECUTE, s)
            for (s in intArrayOf(ESCAPE, CSI_ENTRY, CSI_PARAM, CSI_INTERMEDIATE, ESCAPE_INTERMEDIATE)) put(s, 0x7F, IGNORE, s)
            // OSC
            put(ESCAPE, 0x5D, OSC_START, OSC_STRING)
            put(OSC_STRING, control, IGNORE, OSC_STRING)
            put(OSC_STRING, 0x20..0x7F, OSC_PUT, OSC_STRING)
            put(OSC_STRING, listOf(0x9C, 0x1B, 0x18, 0x1A, 0x07), OSC_END, GROUND)
            // SOS, PM, APC
            put(ESCAPE, listOf(0x58, 0x5E, 0x5F), IGNORE, STRING)
            put(STRING, control + (0x20..0x7F), IGNORE, STRING)
            // CSI
            put(ESCAPE, 0x5B, CLEAR, CSI_ENTRY)
            put(CSI_ENTRY, finals, CSI, GROUND)
            put(CSI_ENTRY, digits, PARAM, CSI_PARAM)
            put(CSI_ENTRY, marks, COLLECT, CSI_PARAM)
            put(CSI_PARAM, digits, PARAM, CSI_PARAM)
            put(CSI_PARAM, finals, CSI, GROUND)
            put(CSI_PARAM, marks, IGNORE, CSI_IGNORE)
            put(CSI_IGNORE, (0x20..0x3F) + 0x7F, IGNORE, CSI_IGNORE)
            put(CSI_IGNORE, finals, IGNORE, GROUND)
            put(CSI_ENTRY, between, COLLECT, CSI_INTERMEDIATE)
            put(CSI_INTERMEDIATE, between, COLLECT, CSI_INTERMEDIATE)
            put(CSI_INTERMEDIATE, 0x30..0x3F, IGNORE, CSI_IGNORE)
            put(CSI_INTERMEDIATE, finals, CSI, GROUND)
            put(CSI_PARAM, between, COLLECT, CSI_INTERMEDIATE)
            // ESC
            put(ESCAPE, between, COLLECT, ESCAPE_INTERMEDIATE)
            put(ESCAPE_INTERMEDIATE, between, COLLECT, ESCAPE_INTERMEDIATE)
            put(ESCAPE_INTERMEDIATE, 0x30..0x7E, ESC, GROUND)
            put(ESCAPE, (0x30..0x4F) + (0x51..0x57) + listOf(0x59, 0x5A, 0x5C) + (0x60..0x7E), ESC, GROUND)
            // DCS
            put(ESCAPE, 0x50, CLEAR, DCS_ENTRY)
            for (s in intArrayOf(DCS_ENTRY, DCS_IGNORE, DCS_PARAM, DCS_INTERMEDIATE)) put(s, control + 0x7F, IGNORE, s)
            put(DCS_IGNORE, 0x20..0x7F, IGNORE, DCS_IGNORE)
            put(DCS_ENTRY, between, COLLECT, DCS_INTERMEDIATE)
            put(DCS_ENTRY, digits, PARAM, DCS_PARAM)
            put(DCS_ENTRY, marks, COLLECT, DCS_PARAM)
            put(DCS_PARAM, digits, PARAM, DCS_PARAM)
            put(DCS_PARAM, marks, IGNORE, DCS_IGNORE)
            put(DCS_PARAM, between, COLLECT, DCS_INTERMEDIATE)
            put(DCS_INTERMEDIATE, between, COLLECT, DCS_INTERMEDIATE)
            put(DCS_INTERMEDIATE, 0x30..0x3F, IGNORE, DCS_IGNORE)
            for (s in intArrayOf(DCS_ENTRY, DCS_PARAM, DCS_INTERMEDIATE)) put(s, finals, DCS_HOOK, DCS_PASSTHROUGH)
            put(DCS_PASSTHROUGH, control + print, DCS_PUT, DCS_PASSTHROUGH)
            put(DCS_PASSTHROUGH, 0x7F, IGNORE, DCS_PASSTHROUGH)
            put(DCS_PASSTHROUGH, listOf(0x1B, 0x9C, 0x18, 0x1A), DCS_END, GROUND)
            // Alles ab 0xA0 zählt als druckbar
            put(GROUND, 0xA0, PRINT, GROUND)
            put(OSC_STRING, 0xA0, OSC_PUT, OSC_STRING)
            put(CSI_IGNORE, 0xA0, IGNORE, CSI_IGNORE)
            put(DCS_IGNORE, 0xA0, IGNORE, DCS_IGNORE)
            put(DCS_PASSTHROUGH, 0xA0, DCS_PUT, DCS_PASSTHROUGH)
        }
    }
}

/** Macht aus UTF-8 Zeichennummern. Ungültiges fällt weg wie in xterm.js; ein angefangenes Zeichen wartet auf den nächsten Aufruf. */
internal class Utf8 {
    private var buf = ByteArray(0)
    private var kept = 0
    var codes = IntArray(0)
        private set

    fun reset() { kept = 0 }

    fun decode(input: ByteArray, from: Int, to: Int): Int {
        val n = kept + to - from
        if (buf.size < n) { buf = buf.copyOf(n + 3); codes = IntArray(n + 3) }
        System.arraycopy(input, from, buf, kept, to - from)
        val b = buf
        val out = codes
        var i = 0
        var size = 0
        kept = 0
        while (i < n) {
            val a = b[i].toInt()
            if (a >= 0) { out[size++] = a; i++; continue }
            val need = when { a and 0xE0 == 0xC0 -> 2; a and 0xF0 == 0xE0 -> 3; a and 0xF8 == 0xF0 -> 4; else -> 1 }
            var code = when (need) { 2 -> a and 0x1F; 3 -> a and 0x0F; 4 -> a and 0x07; else -> -1 }
            var k = 1
            while (k < need && i + k < n) {
                val c = b[i + k].toInt()
                if (c and 0xC0 != 0x80) break
                code = (code shl 6) or (c and 0x3F); k++
            }
            if (k < need && i + k >= n) { kept = n - i; System.arraycopy(b, i, b, 0, kept); return size }
            if (k < need || need == 1) { i += k; continue }
            // Zu kurz geschriebene zweistellige Folge: xterm.js verwirft nur das erste Byte und sieht sich das zweite noch einmal an
            if (need == 2 && code < 0x80) { i++; continue }
            i += need
            if (need == 3 && (code < 0x800 || code in 0xD800..0xDFFF || code == 0xFEFF)) continue
            if (need == 4 && (code < 0x10000 || code > 0x10FFFF)) continue
            out[size++] = code
        }
        return size
    }
}
