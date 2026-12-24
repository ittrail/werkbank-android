package at.ittrail.werkbank.terminal.emu

/** Was der Emulator nach außen meldet. Kommt auf dem Thread, der [Emulator.feed] ruft. */
internal interface Host {
    /** Antwort des Terminals auf eine Frage des Programms */
    fun reply(text: String)
    fun title(text: String)
    /** Eine zusammengehörige Ausgabe (DEC 2026) ist fertig, das Bild stimmt jetzt */
    fun frame()
}

internal enum class Mouse { NONE, X10, PRESS, DRAG, ANY }
internal enum class MouseCoding { DEFAULT, SGR, SGR_PIXELS }
internal enum class CursorShape { BLOCK, UNDERLINE, BAR }

/**
 * Terminal ohne Oberfläche. Liest, was das Programm schickt, und führt Buch über Bildschirm und Verlauf. Das Verhalten folgt
 * `InputHandler.ts` aus xterm.js 6 (MIT), denn der Desktop zeigt dieselben Bytes damit.
 *
 * Nicht threadsicher: Nur ein Thread schreibt, gelesen wird unter derselben Sperre.
 */
internal class Emulator(cols: Int, rows: Int, scrollback: Int, conpty: Boolean, private val host: Host) : Commands {
    var cols = cols.coerceIn(MIN_COLS, MAX_COLS)
        private set
    var rows = rows.coerceIn(MIN_ROWS, MAX_ROWS)
        private set
    private val normal = Screen(this.cols, this.rows, scrollback, conpty).apply { fill() }
    private val alternate = Screen(this.cols, this.rows, 0, conpty)
    var screen = normal
        private set
    /** Die gerade verdeckte Ansicht */
    val hidden: Screen get() = if (onAlternate) normal else alternate
    val onAlternate: Boolean get() = screen === alternate

    private val parser = Parser(this)
    private val utf8 = Utf8()
    private val pen = Pen()
    private val charsets = arrayOfNulls<CharArray>(4)
    private var level = 0
    private var charset: CharArray? = null
    private val links = object : LinkedHashMap<String, Link>(16, .75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Link>) = size > 256
    }

    private var insert = false
    private var newline = false
    private var origin = false
    private var wrap = true
    private var reverseWrap = false
    var applicationCursor = false
        private set
    var applicationKeypad = false
        private set
    var bracketedPaste = false
        private set
    var sendFocus = false
        private set
    var mouse = Mouse.NONE
        private set
    var mouseCoding = MouseCoding.DEFAULT
        private set
    var cursorHidden = false
        private set
    var cursorShape = CursorShape.BLOCK
        private set
    var cursorBlink = true
        private set
    /** Das Programm zeichnet gerade um: bis zum Ende das alte Bild stehen lassen */
    var synchronized = false

    val palette = Palette()

    private var title = ""
    /** Zählt alles, was Zeilennummern durcheinanderbringt: Auswahl und Fundstellen gelten danach nicht mehr */
    var layout = 0
        private set

    fun feed(data: ByteArray, from: Int = 0, to: Int = data.size) {
        val n = utf8.decode(data, from, to)
        if (n > 0) parser.parse(utf8.codes, n)
    }

    /** Nach einem Fehler in [feed]: Angefangenes vergessen, der Bildschirm bleibt */
    fun recover() {
        utf8.reset(); parser.reset()
        screen.x = screen.x.coerceIn(0, cols); screen.y = screen.y.coerceIn(0, rows - 1)
    }

    fun resize(newCols: Int, newRows: Int) {
        val c = newCols.coerceIn(MIN_COLS, MAX_COLS)
        val r = newRows.coerceIn(MIN_ROWS, MAX_ROWS)
        if (c == cols && r == rows) return
        if (c != cols) layout++
        cols = c; rows = r
        normal.resize(c, r); alternate.resize(c, r)
    }

    /** Alles auf Anfang, auch angefangene Zeichen und Folgen */
    fun reset() { utf8.reset(); parser.reset(); restart() }

    private fun restart() {
        pen.reset()
        normal.clear(); normal.fill()
        alternate.clear()
        for (s in arrayOf(normal, alternate)) { s.savedX = 0; s.savedY = 0; s.savedFg = 0; s.savedBg = 0; s.savedCharset = null }
        screen = normal
        resetCharsets(); resetModes()
        mouse = Mouse.NONE; mouseCoding = MouseCoding.DEFAULT
        cursorHidden = false
        links.clear()
        layout++
    }
    private fun resetCharsets() { charsets.fill(null); level = 0; charset = null }
    private fun resetModes() {
        insert = false; origin = false; wrap = true; reverseWrap = false
        applicationCursor = false; applicationKeypad = false; bracketedPaste = false; sendFocus = false
        cursorShape = CursorShape.BLOCK; cursorBlink = true
        if (synchronized) { synchronized = false; host.frame() }
    }

    /** Gelöscht wird mit der gerade eingestellten Hintergrundfarbe, ohne andere Merkmale */
    private val eraseBg: Int get() = pen.bg and (Color.MODE or Color.VALUE)

    // Schreiben

    override fun print(codes: IntArray, start: Int, end: Int) {
        val s = screen
        val cols = cols
        val fg = pen.fg
        val bg = pen.bg
        val extended = bg and Bg.EXTENDED != 0
        val ext = if (extended) pen.ext else Ext.NONE
        var row = s.current
        row.inflate()
        if (s.x > 0 && row.width(s.x - 1) == 2) row.set(s.x - 1, Cell.EMPTY, fg, bg, ext)
        var joined = parser.joined
        val set = charset
        var i = start
        while (i < end) {
            var code = codes[i++]
            // Der häufige Fall zuerst: gewöhnlicher Text, eine Spalte, passt noch in die Zeile
            if (code < 127 && set == null && !insert && s.x < cols) {
                val cells = row.cells
                var at = s.x * Cell.SIZE
                val room = minOf(end, i - 1 + cols - s.x)
                var k = i - 1
                while (true) {
                    cells[at] = code or Cell.EMPTY; cells[at + 1] = fg; cells[at + 2] = bg
                    if (extended) row.putExt(s.x + k - i + 1, ext)
                    at += Cell.SIZE; k++
                    if (k >= room) break
                    code = codes[k]
                    if (code >= 127) break
                }
                s.x += k - i + 1
                i = k
                joined = JOIN_ONE
                continue
            }
            if (set != null && code < 127) set[code].let { if (it.code != 0) code = it.code }
            var width = Widths.of(code)
            var join = width == 0 && joined != 0
            val had = joined shr 1
            if (join) { if (had == 0) join = false else if (had > width) width = had }
            val oldWidth = if (join) had else 0
            joined = (width shl 1) or (if (join) 1 else 0)
            if (s.x + width - oldWidth > cols) {
                if (wrap) {
                    val oldRow = row
                    var oldCol = s.x - oldWidth
                    s.x = oldWidth
                    s.y++
                    if (s.y == s.bottom + 1) { s.y--; oldRow.touch(); s.scroll(eraseBg, true) }
                    else { if (s.y >= rows) s.y = rows - 1; s.current.wrapped = true }
                    row = s.current
                    row.inflate()
                    if (oldWidth > 0) row.copyFrom(oldRow, oldCol, 0, oldWidth)
                    if (oldCol < cols) oldRow.inflate()
                    while (oldCol < cols) oldRow.set(oldCol++, Cell.EMPTY, fg, bg, ext)
                    oldRow.touch()
                } else {
                    s.x = cols - 1
                    if (width == 2) continue
                }
            }
            if (join && s.x > 0) {
                row.append(s.x - (if (row.width(s.x - 1) != 0) 1 else 2), code, width)
                var more = width - oldWidth
                while (--more >= 0) row.set(s.x++, 0, fg, bg, ext)
                continue
            }
            if (insert) {
                row.insert(s.x, width - oldWidth, fg, bg, ext)
                if (row.width(cols - 1) == 2) row.set(cols - 1, Cell.EMPTY, fg, bg, ext)
            }
            row.set(s.x++, code or (width shl Cell.WIDTH_SHIFT), fg, bg, ext)
            if (width == 2) row.set(s.x++, 0, fg, bg, ext)
        }
        parser.joined = joined
        if (s.x < cols && row.width(s.x) == 0 && !row.hasContent(s.x)) row.set(s.x, Cell.EMPTY, fg, bg, ext)
        row.touch()
    }

    override fun control(code: Int) {
        val s = screen
        when (code) {
            0x0A, 0x0B, 0x0C -> lineFeed()
            0x0D -> s.x = 0
            0x08 -> backspace()
            0x09 -> if (s.x < cols) s.x = s.nextStop(s.x)
            0x0E -> useLevel(1)
            0x0F -> useLevel(0)
            0x84 -> index()
            0x85 -> { s.x = 0; index() }
            0x88 -> s.setStop(s.x)
        }
    }

    private fun lineFeed() {
        val s = screen
        if (newline) s.x = 0
        s.y++
        if (s.y == s.bottom + 1) { s.y--; s.scroll(eraseBg) }
        else if (s.y >= rows) s.y = rows - 1
        else s.current.wrapped = false
        if (s.x >= cols) s.x--
    }

    private fun backspace() {
        val s = screen
        if (!reverseWrap) { clamp(); if (s.x > 0) s.x--; return }
        clamp(cols)
        if (s.x > 0) s.x--
        else if (s.y > s.top && s.y <= s.bottom && s.current.wrapped) {
            s.current.wrapped = false
            s.y--; s.x = cols - 1
            // Am Ende kann eine Spalte frei sein, weil das breite Zeichen dahinter nicht mehr passte
            val row = s.current
            if (row.width(s.x) != 0 && !row.hasContent(s.x)) s.x--
        }
        clamp()
    }

    private fun index() {
        val s = screen
        clamp()
        s.y++
        if (s.y == s.bottom + 1) { s.y--; s.scroll(eraseBg) } else if (s.y >= rows) s.y = rows - 1
        clamp()
    }

    private fun reverseIndex() {
        val s = screen
        clamp()
        if (s.y == s.top) {
            for (i in s.base + s.bottom downTo s.base + s.y + 1) s.lines[i] = s.lines[i - 1]
            s.lines[s.base + s.y] = s.blank(eraseBg)
        } else { s.y--; clamp() }
    }

    // Schreibmarke

    private fun clamp(max: Int = cols - 1) {
        val s = screen
        s.x = s.x.coerceIn(0, max)
        s.y = if (origin) minOf(s.bottom, maxOf(s.top, s.y)) else s.y.coerceIn(0, rows - 1)
    }
    private fun moveTo(x: Int, y: Int) {
        screen.x = x; screen.y = if (origin) add(screen.top, y) else y
        clamp()
    }
    private fun moveBy(dx: Int, dy: Int) { clamp(); moveTo(add(screen.x, dx), add(screen.y, dy)) }
    /** Ohne Überlauf: Ein Programm darf auch um zwei Milliarden Spalten rücken wollen */
    private fun add(a: Int, b: Int): Int = (a.toLong() + b).coerceIn(-1_000_000, 1_000_000).toInt()

    private fun up(n: Int) { val d = screen.y - screen.top; moveBy(0, -(if (d >= 0) minOf(d, n) else n)) }
    private fun down(n: Int) { val d = screen.bottom - screen.y; moveBy(0, if (d >= 0) minOf(d, n) else n) }

    private fun save() {
        val s = screen
        s.savedX = s.x; s.savedY = s.base + s.y
        s.savedFg = pen.fg; s.savedBg = pen.bg; s.savedCharset = charset
    }
    private fun restore() {
        val s = screen
        s.x = s.savedX; s.y = maxOf(s.savedY - s.base, 0)
        pen.fg = s.savedFg; pen.bg = s.savedBg
        charset = s.savedCharset
        clamp()
    }

    // Löschen und Verschieben

    private fun wipe(y: Int, from: Int, to: Int, unwrap: Boolean, keep: Boolean) {
        val row = screen.line(y)
        row.erase(from, to, 0, eraseBg, Ext.NONE, keep)
        if (unwrap) row.wrapped = false
    }
    private fun wipeAll(y: Int, keep: Boolean) { val row = screen.line(y); row.clear(0, eraseBg, Ext.NONE, keep); row.wrapped = false }

    private fun eraseDisplay(what: Int, keep: Boolean) {
        val s = screen
        clamp(cols)
        when (what) {
            0 -> { wipe(s.y, s.x, cols, s.x == 0, keep); for (y in s.y + 1 until rows) wipeAll(y, keep) }
            1 -> {
                wipe(s.y, 0, s.x + 1, true, keep)
                // Ist die ganze Zeile weg, kann die nächste keine Fortsetzung mehr sein
                if (s.x + 1 >= cols && s.y + 1 < rows) s.line(s.y + 1).wrapped = false
                for (y in 0 until s.y) wipeAll(y, keep)
            }
            2 -> for (y in 0 until rows) wipeAll(y, keep)
            3 -> { val n = s.lines.size - rows; if (n > 0) { s.lines.dropFirst(n); s.base = maxOf(s.base - n, 0) } }
        }
    }
    private fun eraseLine(what: Int, keep: Boolean) {
        val s = screen
        clamp(cols)
        when (what) {
            0 -> wipe(s.y, s.x, cols, s.x == 0, keep)
            1 -> wipe(s.y, 0, s.x + 1, false, keep)
            2 -> wipe(s.y, 0, cols, true, keep)
        }
    }

    /** Verschiebt den Bereich um [n] Zeilen, positiv nach unten. Was herausfällt, ist weg, auch oben: Das ist kein Verlauf. */
    private fun shift(first: Int, n: Int, bg: Int) {
        val s = screen
        val height = s.bottom - first + 1
        if (height <= 0) return
        val k = minOf(kotlin.math.abs(n), height)
        val from = s.base + first
        val to = s.base + s.bottom
        if (n > 0) {
            for (i in to downTo from + k) s.lines[i] = s.lines[i - k]
            for (i in from until from + k) s.lines[i] = s.blank(bg)
        } else {
            for (i in from..to - k) s.lines[i] = s.lines[i + k]
            for (i in to - k + 1..to) s.lines[i] = s.blank(bg)
        }
    }
    private val inRegion: Boolean get() = screen.y in screen.top..screen.bottom
    private inline fun eachInRegion(change: (Line) -> Unit) {
        if (!inRegion) return
        for (y in screen.top..screen.bottom) { val row = screen.line(y); change(row); row.wrapped = false }
    }

    override fun csi(id: Int, p: Params) {
        val s = screen
        when (id) {
            'm'.code -> style(p)
            'H'.code, 'f'.code -> moveTo((if (p.size >= 2) p.count(1) else 1) - 1, p.count() - 1)
            'A'.code -> up(p.count())
            'B'.code -> down(p.count())
            'C'.code, 'a'.code -> moveBy(p.count(), 0)
            'D'.code -> moveBy(-p.count(), 0)
            'E'.code -> { down(p.count()); s.x = 0 }
            'F'.code -> { up(p.count()); s.x = 0 }
            'G'.code, '`'.code -> moveTo(p.count() - 1, s.y)
            'd'.code -> moveTo(s.x, p.count() - 1)
            'e'.code -> moveBy(0, p.count())
            'I'.code -> if (s.x < cols) repeat(minOf(p.count(), cols)) { s.x = s.nextStop(s.x) }
            'Z'.code -> if (s.x < cols) repeat(minOf(p.count(), cols)) { s.x = s.previousStop(s.x) }
            'J'.code -> eraseDisplay(p[0], false)
            Q or 'J'.code -> eraseDisplay(p[0], true)
            'K'.code -> eraseLine(p[0], false)
            Q or 'K'.code -> eraseLine(p[0], true)
            'L'.code -> { clamp(); if (inRegion) { shift(s.y, p.count(), eraseBg); s.x = 0 } }
            'M'.code -> { clamp(); if (inRegion) { shift(s.y, -p.count(), eraseBg); s.x = 0 } }
            'S'.code -> shift(s.top, -p.count(), eraseBg)
            'T'.code -> shift(s.top, p.count(), 0)
            '@'.code -> { clamp(); s.current.insert(s.x, p.count(), 0, eraseBg, Ext.NONE) }
            'P'.code -> { clamp(); s.current.delete(s.x, p.count(), 0, eraseBg, Ext.NONE) }
            'X'.code -> { clamp(); s.current.erase(s.x, add(s.x, p.count()), 0, eraseBg, Ext.NONE) }
            SPACE or '@'.code -> eachInRegion { it.delete(0, p.count(), 0, eraseBg, Ext.NONE) }
            SPACE or 'A'.code -> eachInRegion { it.insert(0, p.count(), 0, eraseBg, Ext.NONE) }
            QUOTE or '}'.code -> eachInRegion { it.insert(s.x, p.count(), 0, eraseBg, Ext.NONE) }
            QUOTE or '~'.code -> eachInRegion { it.delete(s.x, p.count(), 0, eraseBg, Ext.NONE) }
            'b'.code -> repeatLast(p.count())
            'g'.code -> if (p[0] == 0) s.clearStop(s.x) else if (p[0] == 3) s.clearStops()
            'h'.code -> mode(p, true)
            'l'.code -> mode(p, false)
            Q or 'h'.code -> for (i in 0 until p.size) privateMode(p[i], true)
            Q or 'l'.code -> for (i in 0 until p.size) privateMode(p[i], false)
            'r'.code -> {
                val top = p.count()
                val bottom = if (p.size < 2 || p[1] > rows || p[1] == 0) rows else p[1]
                if (bottom > top) { s.top = top - 1; s.bottom = bottom - 1; moveTo(0, 0) }
            }
            's'.code -> save()
            'u'.code -> restore()
            'n'.code -> when (p[0]) { 5 -> host.reply("\u001b[0n"); 6 -> host.reply("\u001b[${s.y + 1};${s.x + 1}R") }
            Q or 'n'.code -> if (p[0] == 6) host.reply("\u001b[?${s.y + 1};${s.x + 1}R")
            'c'.code -> if (p[0] == 0) host.reply("\u001b[?1;2c")
            ('>'.code shl 8) or 'c'.code -> if (p[0] == 0) host.reply("\u001b[>0;276;0c")
            ('!'.code shl 8) or 'p'.code -> softReset()
            SPACE or 'q'.code -> cursorStyle(p[0])
            ('"'.code shl 8) or 'q'.code -> when (p[0]) { 1 -> pen.bg = pen.bg or Bg.PROTECTED; 0, 2 -> pen.bg = pen.bg and Bg.PROTECTED.inv() }
            DOLLAR or 'p'.code -> host.reply("\u001b[${p[0]};${modeState(p[0])}\$y")
            (Q shl 8) or DOLLAR or 'p'.code -> host.reply("\u001b[?${p[0]};${privateModeState(p[0])}\$y")
        }
    }

    private fun repeatLast(count: Int) {
        val width = parser.joined shr 1
        if (parser.joined == 0 || width == 0) return
        val s = screen
        if (s.x < width) return
        val codes = s.current.text(s.x - width).codePoints().toArray()
        if (codes.isEmpty()) return
        // Mehr als ein Schirm voll schöbe nur noch Gleiches in den Verlauf. Ohne diese Grenze hielten wenige Bytes den Zeichner sekundenlang auf.
        val n = minOf(count, cols * rows)
        print(IntArray(codes.size * n) { codes[it % codes.size] }, 0, codes.size * n)
    }

    private fun softReset() {
        val s = screen
        cursorHidden = false
        s.top = 0; s.bottom = rows - 1
        pen.reset(); resetModes(); resetCharsets()
        s.savedX = 0; s.savedY = s.base; s.savedFg = 0; s.savedBg = 0; s.savedCharset = null
    }

    private fun cursorStyle(n: Int) {
        cursorShape = when (n) { 0, 1, 2 -> CursorShape.BLOCK; 3, 4 -> CursorShape.UNDERLINE; 5, 6 -> CursorShape.BAR; else -> cursorShape }
        cursorBlink = n == 0 || n % 2 == 1
    }

    private fun mode(p: Params, on: Boolean) { for (i in 0 until p.size) when (p[i]) { 4 -> insert = on; 20 -> newline = on } }

    private fun privateMode(n: Int, on: Boolean) {
        when (n) {
            1 -> applicationCursor = on
            2 -> if (on) { charsets.fill(null); charset = null }
            6 -> { origin = on; moveTo(0, 0) }
            7 -> wrap = on
            12 -> cursorBlink = on
            45 -> reverseWrap = on
            66 -> applicationKeypad = on
            9 -> mouse = if (on) Mouse.X10 else Mouse.NONE
            1000 -> mouse = if (on) Mouse.PRESS else Mouse.NONE
            1002 -> mouse = if (on) Mouse.DRAG else Mouse.NONE
            1003 -> mouse = if (on) Mouse.ANY else Mouse.NONE
            1004 -> sendFocus = on
            1006 -> mouseCoding = if (on) MouseCoding.SGR else MouseCoding.DEFAULT
            1016 -> mouseCoding = if (on) MouseCoding.SGR_PIXELS else MouseCoding.DEFAULT
            25 -> cursorHidden = !on
            1048 -> if (on) save() else restore()
            47, 1047, 1049 -> if (on) { if (n == 1049) save(); toAlternate() } else { toNormal(); if (n == 1049) restore() }
            2004 -> bracketedPaste = on
            2026 -> { val was = synchronized; synchronized = on; if (was && !on) host.frame() }
        }
    }
    private fun toAlternate() {
        if (onAlternate) return
        alternate.fill(eraseBg)
        alternate.x = normal.x; alternate.y = normal.y
        screen = alternate; layout++
    }
    private fun toNormal() {
        if (!onAlternate) return
        normal.x = alternate.x; normal.y = alternate.y
        alternate.clear()
        screen = normal; layout++
    }

    private fun modeState(n: Int): Int = when (n) { 2 -> 4; 4 -> if (insert) 1 else 2; 12 -> 3; 20 -> if (newline) 1 else 2; else -> 0 }
    private fun privateModeState(n: Int): Int {
        val on = when (n) {
            1 -> applicationCursor
            6 -> origin
            7 -> wrap
            8 -> return 3
            9 -> mouse == Mouse.X10
            12 -> cursorBlink
            25 -> !cursorHidden
            45 -> reverseWrap
            66 -> applicationKeypad
            67, 1005, 1015 -> return 4
            1000 -> mouse == Mouse.PRESS
            1002 -> mouse == Mouse.DRAG
            1003 -> mouse == Mouse.ANY
            1004 -> sendFocus
            1006 -> mouseCoding == MouseCoding.SGR
            1016 -> mouseCoding == MouseCoding.SGR_PIXELS
            1048 -> true
            47, 1047, 1049 -> onAlternate
            2004 -> bracketedPaste
            2026 -> synchronized
            else -> return 0
        }
        return if (on) 1 else 2
    }

    // Farben und Schriftschnitte

    private fun style(p: Params) {
        val a = pen
        var i = 0
        while (i < p.size) {
            when (val n = p[i]) {
                0 -> { a.fg = 0; a.bg = 0; a.ext = Ext(Underline.NONE, 0, a.ext.link) }
                1 -> a.fg = a.fg or Fg.BOLD
                2 -> a.bg = a.bg or Bg.DIM
                3 -> a.bg = a.bg or Bg.ITALIC
                4 -> underline(if (p.hasSubs(i)) p.sub(i, 0) else Underline.SINGLE)
                5 -> a.fg = a.fg or Fg.BLINK
                7 -> a.fg = a.fg or Fg.INVERSE
                8 -> a.fg = a.fg or Fg.INVISIBLE
                9 -> a.fg = a.fg or Fg.STRIKE
                21 -> underline(Underline.DOUBLE)
                22 -> { a.fg = a.fg and Fg.BOLD.inv(); a.bg = a.bg and Bg.DIM.inv() }
                23 -> a.bg = a.bg and Bg.ITALIC.inv()
                24 -> underline(Underline.NONE)
                25 -> a.fg = a.fg and Fg.BLINK.inv()
                27 -> a.fg = a.fg and Fg.INVERSE.inv()
                28 -> a.fg = a.fg and Fg.INVISIBLE.inv()
                29 -> a.fg = a.fg and Fg.STRIKE.inv()
                in 30..37 -> a.fg = indexed(a.fg, n - 30)
                in 90..97 -> a.fg = indexed(a.fg, n - 90 + 8)
                in 40..47 -> a.bg = indexed(a.bg, n - 40)
                in 100..107 -> a.bg = indexed(a.bg, n - 100 + 8)
                39 -> a.fg = a.fg and (Color.MODE or Color.VALUE).inv()
                49 -> a.bg = a.bg and (Color.MODE or Color.VALUE).inv()
                38, 48, 58 -> i += extendedColor(p, i)
                53 -> a.bg = a.bg or Bg.OVERLINE
                55 -> a.bg = a.bg and Bg.OVERLINE.inv()
                59 -> a.ext = Ext(a.ext.underline, 0, a.ext.link)
            }
            i++
        }
    }
    private fun indexed(word: Int, n: Int): Int = (word and (Color.MODE or Color.INDEX).inv()) or Color.P16 or n
    private fun underline(style: Int) {
        val u = if (style !in 0..5) Underline.SINGLE else style
        pen.ext = Ext(u, pen.ext.color, pen.ext.link)
        pen.fg = if (u == Underline.NONE) pen.fg and Fg.UNDERLINE.inv() else pen.fg or Fg.UNDERLINE
    }

    /** `38;2;r;g;b`, `38;5;n` und dasselbe mit Doppelpunkten, auch mit leerem Farbraum. Gibt zurück, wie viele Zahlen dazugehören. */
    private fun extendedColor(p: Params, at: Int): Int {
        val v = intArrayOf(0, 0, -1, 0, 0, 0)
        var space = 0
        var n = 0
        do {
            v[n + space] = p[at + n]
            if (p.hasSubs(at + n)) {
                var k = 0
                do {
                    if (v[1] == 5) space = 1
                    // Nach fünf Werten kann noch einer mit Doppelpunkt kommen (38;2;1;2;3:4), für den ist kein Platz mehr. JavaScript stört das nicht.
                    if (n + k + 1 + space < v.size) v[n + k + 1 + space] = p.sub(at + n, k)
                } while (++k < p.subCount(at + n) && k + n + 1 + space < v.size)
                break
            }
            if ((v[1] == 5 && n + space >= 2) || (v[1] == 2 && n + space >= 5)) break
            if (v[1] != 0) space = 1
        } while (++n + at < p.size && n + space < v.size)
        for (k in 2 until v.size) if (v[k] == -1) v[k] = 0
        fun mixed(word: Int): Int = when (v[1]) {
            2 -> (word and Color.VALUE.inv()) or Color.RGB or ((v[3] and 255) shl 16) or ((v[4] and 255) shl 8) or (v[5] and 255)
            5 -> (word and (Color.MODE or Color.INDEX).inv()) or Color.P256 or (v[3] and 255)
            else -> word
        }
        when (v[0]) {
            38 -> pen.fg = mixed(pen.fg)
            48 -> pen.bg = mixed(pen.bg)
            58 -> pen.underlineColor(mixed(pen.ext.color))
        }
        return n
    }

    // Übrige Folgen

    private fun useLevel(n: Int) { level = n; charset = charsets[n] }
    private fun setCharset(slot: Int, set: CharArray?) { charsets[slot] = set; if (level == slot) charset = set }

    override fun esc(id: Int) {
        val s = screen
        when (id) {
            '7'.code -> save()
            '8'.code -> restore()
            'D'.code -> index()
            'E'.code -> { s.x = 0; index() }
            'H'.code -> s.setStop(s.x)
            'M'.code -> reverseIndex()
            '='.code -> applicationKeypad = true
            '>'.code -> applicationKeypad = false
            'c'.code -> { parser.reset(); restart() }
            'n'.code, '}'.code -> useLevel(2)
            'o'.code, '|'.code -> useLevel(3)
            '~'.code -> useLevel(1)
            ('%'.code shl 8) or '@'.code, ('%'.code shl 8) or 'G'.code -> { useLevel(0); setCharset(0, null) }
            ('#'.code shl 8) or '8'.code -> {
                moveTo(0, 0)
                for (y in 0 until rows) s.line(y).let { it.fill('E'.code or Cell.EMPTY, pen.fg, pen.bg and Bg.EXTENDED.inv()); it.wrapped = false }
                moveTo(0, 0)
            }
            else -> {
                val slot = when (id shr 8) { '('.code -> 0; ')'.code, '-'.code -> 1; '*'.code, '.'.code -> 2; '+'.code -> 3; else -> return }
                val set = Charsets.of(id and 0xFF)
                if (set != null || id and 0xFF == 'B'.code) setCharset(slot, set)
            }
        }
    }

    override fun osc(id: Int, text: String) {
        when (id) {
            0, 2 -> if (text != title) { title = text.take(MAX_TITLE); host.title(title) }
            8 -> hyperlink(text)
            4 -> { val parts = text.split(';'); for (i in 0 until parts.size - 1 step 2) parts[i].toIntOrNull()?.takeIf { it in 0..255 }?.let { color(it, "4;$it", parts[i + 1]) } }
            10, 11, 12 -> text.split(';').forEachIndexed { i, spec -> val n = id + i; if (n <= 12) color(Palette.FOREGROUND + n - 10, "$n", spec) }
            104 -> if (text.isEmpty()) palette.restoreAll() else for (n in text.split(';')) n.toIntOrNull()?.takeIf { it in 0..255 }?.let(palette::restore)
            110, 111, 112 -> palette.restore(Palette.FOREGROUND + id - 110)
        }
    }
    private fun color(slot: Int, name: String, spec: String) {
        if (spec == "?") host.reply("\u001b]$name;${Palette.describe(palette[slot])}\u001b\\") else Palette.parse(spec)?.let { palette[slot] = it }
    }
    private fun hyperlink(text: String) {
        val cut = text.indexOf(';')
        if (cut < 0) return
        val uri = text.substring(cut + 1)
        if (uri.isEmpty()) { if (text.substring(0, cut).isBlank()) pen.ext = Ext(pen.ext.underline, pen.ext.color, null); return }
        val id = text.substring(0, cut).split(':').firstOrNull { it.startsWith("id=") }?.substring(3).orEmpty()
        // Gleiche Kennung, gleiche Adresse: ein Verweis, auch wenn er über mehrere Zeilen verteilt ist
        val link = if (id.isEmpty()) Link(uri) else links.getOrPut("$id;$uri") { Link(uri) }
        pen.ext = Ext(pen.ext.underline, pen.ext.color, link)
    }

    override fun dcs(id: Int, text: String) {
        if (id != DOLLAR or 'q'.code) return
        val s = screen
        host.reply("\u001bP" + when (text) {
            "\"q" -> "1\$r${if (pen.bg and Bg.PROTECTED != 0) 1 else 0}\"q"
            "\"p" -> "1\$r61;1\"p"
            "r" -> "1\$r${s.top + 1};${s.bottom + 1}r"
            "m" -> "1\$r0m"
            " q" -> "1\$r${(when (cursorShape) { CursorShape.BLOCK -> 2; CursorShape.UNDERLINE -> 4; CursorShape.BAR -> 6 }) - (if (cursorBlink) 1 else 0)} q"
            else -> "0\$r"
        } + "\u001b\\")
    }

    companion object {
        const val MIN_COLS = 2
        const val MIN_ROWS = 1
        /** Die Größe kommt auch von fremden Geräten. Größer ist kein Bildschirm, und jede Zelle kostet Speicher. */
        const val MAX_COLS = 1000
        const val MAX_ROWS = 500
        private const val MAX_TITLE = 1000
        /** Breite 1, ohne Verbund */
        private const val JOIN_ONE = 1 shl 1
        private const val Q = '?'.code shl 8
        private const val SPACE = ' '.code shl 8
        private const val QUOTE = '\''.code shl 8
        private const val DOLLAR = '$'.code shl 8
    }
}
