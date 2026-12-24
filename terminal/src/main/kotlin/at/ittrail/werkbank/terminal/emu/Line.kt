package at.ittrail.werkbank.terminal.emu

/**
 * Eine Zeile. [cells] darf kürzer sein als [length]: Was fehlt, ist leer. So kostet der Verlauf nur, was wirklich dasteht,
 * und breiter werden kostet gar nichts.
 */
internal class Line(var length: Int, var wrapped: Boolean = false) {
    var cells: IntArray = NOTHING
        private set
    private var texts: Array<String?>? = null
    private var exts: Array<Ext?>? = null
    /** Zählt Änderungen, damit nur neu gezeichnet wird, was sich geändert hat */
    var version = 0
        private set

    fun touch() { version++ }

    /** Bringt die Zeile auf volle Breite. Vor jedem Schreiben nötig. */
    fun inflate() {
        val from = cells.size
        val to = length * Cell.SIZE
        if (from >= to) return
        val big = cells.copyOf(to)
        var i = from
        while (i < to) { big[i] = Cell.EMPTY; i += Cell.SIZE }
        cells = big
    }

    /** Gibt den Platz rechts vom letzten Zeichen her, sobald die Zeile in den Verlauf wandert */
    fun compact() {
        var n = cells.size / Cell.SIZE
        while (n > 0) {
            val i = (n - 1) * Cell.SIZE
            if (cells[i] != Cell.EMPTY || cells[i + 1] != 0 || cells[i + 2] != 0) break
            n--
        }
        if (cells.size / Cell.SIZE - n < 4) return
        cells = if (n == 0) NOTHING else cells.copyOf(n * Cell.SIZE)
        texts = texts?.let { if (n == 0) null else it.copyOf(minOf(n, it.size)) }
        exts = exts?.let { if (n == 0) null else it.copyOf(minOf(n, it.size)) }
    }

    /** Hinter dem Zeilenende steht nichts, auch keine leere Zelle: Dorthin darf die Schreibmarke, aber kein Zeichen */
    fun content(x: Int): Int { val i = x * Cell.SIZE; return if (i in cells.indices) cells[i] else if (x in 0 until length) Cell.EMPTY else 0 }
    fun fg(x: Int): Int { val i = x * Cell.SIZE + 1; return if (i in cells.indices) cells[i] else 0 }
    fun bg(x: Int): Int { val i = x * Cell.SIZE + 2; return if (i in cells.indices) cells[i] else 0 }
    fun width(x: Int): Int = content(x) ushr Cell.WIDTH_SHIFT
    fun hasContent(x: Int): Boolean = content(x) and Cell.HAS_CONTENT != 0
    fun ext(x: Int): Ext = if (bg(x) and Bg.EXTENDED != 0) exts?.getOrNull(x) ?: Ext.NONE else Ext.NONE

    fun text(x: Int): String {
        val c = content(x)
        return when {
            c and Cell.COMBINED != 0 -> texts?.getOrNull(x) ?: ""
            c and Cell.CODE != 0 -> String(Character.toChars(c and Cell.CODE))
            else -> ""
        }
    }

    fun set(x: Int, content: Int, fg: Int, bg: Int, ext: Ext) {
        val i = x * Cell.SIZE
        if (i >= cells.size) return
        cells[i] = content; cells[i + 1] = fg; cells[i + 2] = bg
        if (bg and Bg.EXTENDED != 0) putExt(x, ext)
    }
    fun putExt(x: Int, ext: Ext) { (exts?.takeIf { it.size > x } ?: grown(exts).also { exts = it })[x] = ext }
    private fun putText(x: Int, s: String) { (texts?.takeIf { it.size > x } ?: grown(texts).also { texts = it })[x] = s }
    private inline fun <reified T> grown(old: Array<T?>?): Array<T?> = old?.copyOf(length) ?: arrayOfNulls(length)

    /** Hängt ein Zeichen ohne eigene Breite an das in der Zelle an */
    fun append(x: Int, code: Int, width: Int) {
        val i = x * Cell.SIZE
        if (i !in cells.indices) return
        var c = cells[i]
        val add = String(Character.toChars(code))
        when {
            c and Cell.COMBINED != 0 -> { val had = texts?.getOrNull(x) ?: ""; if (had.length < MAX_JOINED) putText(x, had + add) }
            c and Cell.CODE != 0 -> { putText(x, String(Character.toChars(c and Cell.CODE)) + add); c = (c and Cell.CODE.inv()) or Cell.COMBINED }
            else -> c = code or Cell.EMPTY
        }
        if (width != 0) c = (c and Cell.WIDTH.inv()) or (width shl Cell.WIDTH_SHIFT)
        cells[i] = c
    }

    private fun blank(x: Int, fg: Int, bg: Int, ext: Ext) = set(x, Cell.EMPTY, fg, bg, ext)

    fun insert(at: Int, n: Int, fg: Int, bg: Int, ext: Ext) {
        inflate()
        val pos = at % length
        if (pos > 0 && width(pos - 1) == 2) blank(pos - 1, fg, bg, ext)
        if (n < length - pos) {
            move(pos, pos + n, length - pos - n)
            for (x in pos until pos + n) blank(x, fg, bg, ext)
        } else for (x in pos until length) blank(x, fg, bg, ext)
        if (width(length - 1) == 2) blank(length - 1, fg, bg, ext)
        touch()
    }

    fun delete(at: Int, n: Int, fg: Int, bg: Int, ext: Ext) {
        inflate()
        val pos = at % length
        if (n < length - pos) {
            move(pos + n, pos, length - pos - n)
            for (x in length - n until length) blank(x, fg, bg, ext)
        } else for (x in pos until length) blank(x, fg, bg, ext)
        if (pos > 0 && width(pos - 1) == 2) blank(pos - 1, fg, bg, ext)
        if (width(pos) == 0 && !hasContent(pos)) blank(pos, fg, bg, ext)
        touch()
    }

    private fun move(from: Int, to: Int, n: Int) {
        System.arraycopy(cells, from * Cell.SIZE, cells, to * Cell.SIZE, n * Cell.SIZE)
        texts?.let { val t = if (it.size < length) it.copyOf(length).also { g -> texts = g } else it; System.arraycopy(t, from, t, to, n) }
        exts?.let { val e = if (it.size < length) it.copyOf(length).also { g -> exts = g } else it; System.arraycopy(e, from, e, to, n) }
    }

    /** Überschreibt [start] bis vor [end] mit Leere. [keep]: geschützte Zellen bleiben stehen. */
    fun erase(start: Int, end: Int, fg: Int, bg: Int, ext: Ext, keep: Boolean = false) {
        inflate()
        fun locked(x: Int) = keep && this.bg(x) and Bg.PROTECTED != 0
        if (start in 1..length && width(start - 1) == 2 && !locked(start - 1)) blank(start - 1, fg, bg, ext)
        if (end in 1 until length && width(end - 1) == 2 && !locked(end)) blank(end, fg, bg, ext)
        var x = start
        val to = minOf(end, length)
        while (x < to) { if (!locked(x)) blank(x, fg, bg, ext); x++ }
        touch()
    }

    /** Ganze Zeile leeren */
    fun clear(fg: Int, bg: Int, ext: Ext, keep: Boolean = false) {
        if (keep) { inflate(); for (x in 0 until length) if (this.bg(x) and Bg.PROTECTED == 0) blank(x, fg, bg, ext); touch(); return }
        texts = null; exts = null
        if (fg == 0 && bg == 0) cells.let { c -> var i = 0; while (i < c.size) { c[i] = Cell.EMPTY; c[i + 1] = 0; c[i + 2] = 0; i += Cell.SIZE } }
        else { inflate(); for (x in 0 until length) blank(x, fg, bg, ext) }
        touch()
    }

    fun fill(content: Int, fg: Int, bg: Int) {
        inflate(); texts = null; exts = null
        for (x in 0 until length) set(x, content, fg, bg, Ext.NONE)
        touch()
    }

    fun resize(cols: Int) {
        if (cols == length) return
        if (cells.size > cols * Cell.SIZE) cells = cells.copyOf(cols * Cell.SIZE)
        length = cols
        touch()
    }

    /** Länge bis hinter das letzte Zeichen */
    fun trimmedLength(): Int {
        var x = minOf(length, cells.size / Cell.SIZE) - 1
        while (x >= 0) {
            val c = cells[x * Cell.SIZE]
            if (c and Cell.HAS_CONTENT != 0) return x + (c ushr Cell.WIDTH_SHIFT)
            x--
        }
        return 0
    }

    val isBlank: Boolean get() = trimmedLength() == 0 && (0 until length).all { bg(it) == 0 }

    /** Kopiert Zellen aus [src]. Quelle und Ziel dürfen dieselbe Zeile sein. */
    fun copyFrom(src: Line, from: Int, to: Int, n: Int) {
        if (n <= 0) return
        src.inflate(); inflate()
        // Ein breites Zeichen in der letzten Spalte ragt über die Quelle hinaus, seine zweite Hälfte ist dann leer
        val have = minOf(n, src.length - from)
        System.arraycopy(src.cells, from * Cell.SIZE, cells, to * Cell.SIZE, have * Cell.SIZE)
        for (x in to + have until to + n) set(x, 0, 0, 0, Ext.NONE)
        val t = src.texts; val e = src.exts
        if (t != null || e != null) {
            val order = if (src === this && to > from) have - 1 downTo 0 else 0 until have
            for (i in order) {
                if (t != null && content(to + i) and Cell.COMBINED != 0) t.getOrNull(from + i)?.let { putText(to + i, it) }
                if (e != null && bg(to + i) and Bg.EXTENDED != 0) e.getOrNull(from + i)?.let { putExt(to + i, it) }
            }
        }
        touch()
    }

    /**
     * Text der Zeile. In [columns] steht danach je Zeichen (UTF-16) die Spalte, aus der es stammt, und am Ende die hinter dem letzten.
     */
    fun toText(from: Int = 0, to: Int = length, trim: Boolean = true, columns: MutableList<Int>? = null): String {
        val end = if (trim) minOf(to, trimmedLength()) else to
        val sb = StringBuilder(maxOf(0, end - from))
        columns?.clear()
        var x = from
        while (x < end) {
            val c = content(x)
            val before = sb.length
            when {
                c and Cell.COMBINED != 0 -> sb.append(texts?.getOrNull(x) ?: " ")
                c and Cell.CODE != 0 -> sb.appendCodePoint(c and Cell.CODE)
                else -> sb.append(' ')
            }
            if (columns != null) repeat(sb.length - before) { columns.add(x) }
            x += maxOf(1, c ushr Cell.WIDTH_SHIFT)
        }
        columns?.add(x)
        return sb.toString()
    }

    companion object {
        private val NOTHING = IntArray(0)
        /** Mehr Beizeichen braucht keine Schrift; ohne Grenze könnte ein Programm eine Zelle endlos wachsen lassen */
        private const val MAX_JOINED = 64
    }
}
