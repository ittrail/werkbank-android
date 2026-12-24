package at.ittrail.werkbank.terminal.emu

/** Eine Stelle im Puffer. [line] zählt vom allerersten Anfang und bleibt gleich, wenn oben Zeilen herausfallen. */
internal data class Spot(val line: Long, val col: Int) : Comparable<Spot> {
    override fun compareTo(other: Spot): Int = if (line != other.line) line.compareTo(other.line) else col.compareTo(other.col)
}

/** Von [from] bis vor [to] */
internal data class Range(val from: Spot, val to: Spot) {
    fun cols(line: Long, width: Int): IntRange? {
        if (line < from.line || line > to.line) return null
        val a = if (line == from.line) from.col else 0
        val b = if (line == to.line) to.col else width
        return if (b > a) a until b else null
    }
}

internal class FoundLink(val uri: String, val shown: String, val range: Range)

/** Was sich aus dem Puffer lesen lässt: Wörter, Verweise, Auswahl, Fundstellen */
internal object Text {
    private const val SEPARATORS = " ()[]{}',\"`"
    /** Wie das Addon `web-links` am Desktop */
    private val URL = Regex("""(https?|HTTPS?)://[^\s"'!*(){}|\\^<>`]*[^\s"':,.!?{}|\\^~\[\]`()<>]""")
    private const val MAX_WINDOW = 2048

    private fun Screen.index(line: Long): Int = (line - lines.trimmed).toInt()

    /** Die ganze Zeile samt ihren Umbrüchen. [spots] sagt zu jedem Zeichen, wo es steht. */
    private class Joined(val text: String, val spots: List<Spot>, val end: Spot)

    private fun joined(s: Screen, line: Long, limit: Int = Int.MAX_VALUE): Joined? {
        val at = s.index(line)
        if (at !in 0 until s.lines.size) return null
        var first = at
        while (first > 0 && s.lines[first].wrapped && (at - first) * s.cols < limit) first--
        var last = at
        while (last + 1 < s.lines.size && s.lines[last + 1].wrapped && (last - at) * s.cols < limit) last++
        val sb = StringBuilder()
        val spots = ArrayList<Spot>()
        val columns = ArrayList<Int>()
        var end = Spot(line, 0)
        for (i in first..last) {
            val n = i + s.lines.trimmed
            // Ganze Breite, außer am Schluss: Eine freie Spalte vor einem umbrochenen breiten Zeichen gehört nicht zum Text
            val row = s.lines[i]
            val to = if (i == last) row.trimmedLength() else if (!row.hasContent(s.cols - 1) && s.lines[i + 1].width(0) == 2) s.cols - 1 else s.cols
            sb.append(row.toText(0, to, trim = false, columns = columns))
            for (k in 0 until columns.size - 1) spots.add(Spot(n, columns[k]))
            end = Spot(n, columns.last())
        }
        return Joined(sb.toString(), spots, end)
    }
    private fun Joined.range(from: Int, to: Int) = Range(spots[from], if (to < spots.size) spots[to] else end)
    private fun Joined.at(spot: Spot): Int = spots.binarySearch(spot).let { if (it >= 0) it else -it - 2 }

    fun word(s: Screen, spot: Spot): Range? {
        link(s, spot)?.let { return it.range }
        val j = joined(s, spot.line, MAX_WINDOW) ?: return null
        val at = j.at(spot)
        if (at !in j.text.indices || spot >= j.end) return null
        fun inWord(i: Int) = j.text[i] !in SEPARATORS && !j.text[i].isWhitespace()
        if (!inWord(at)) return j.range(at, at + 1)
        var a = at
        while (a > 0 && inWord(a - 1)) a--
        var b = at + 1
        while (b < j.text.length && inWord(b)) b++
        return j.range(a, b)
    }

    fun line(s: Screen, line: Long): Range? = joined(s, line)?.let { j -> if (j.spots.isEmpty()) null else Range(j.spots[0], j.end) }

    fun link(s: Screen, spot: Spot): FoundLink? {
        val row = s.lines.getOrNull(s.index(spot.line)) ?: return null
        val own = row.ext(spot.col).link
        if (own != null) {
            // Alle Nachbarn mit demselben Verweis, auch über Zeilen hinweg
            var from = spot
            var to = spot
            fun same(p: Spot): Boolean = p.col in 0 until s.cols && s.lines.getOrNull(s.index(p.line))?.ext(p.col)?.link === own
            while (true) { val p = if (from.col > 0) Spot(from.line, from.col - 1) else Spot(from.line - 1, s.cols - 1); if (same(p)) from = p else break }
            while (true) { val p = if (to.col < s.cols - 1) Spot(to.line, to.col + 1) else Spot(to.line + 1, 0); if (same(p)) to = p else break }
            val range = Range(from, Spot(to.line, to.col + 1))
            return FoundLink(own.uri, copy(s, range).replace("\n", ""), range)
        }
        val j = joined(s, spot.line, MAX_WINDOW) ?: return null
        for (m in URL.findAll(j.text)) {
            val range = j.range(m.range.first, m.range.last + 1)
            if (spot >= range.from && spot < range.to) return FoundLink(m.value, m.value, range)
        }
        return null
    }

    /** Auswahl als Text: Umbrochenes wieder in einer Zeile, ohne Leerzeichen am Zeilenende */
    fun copy(s: Screen, range: Range): String {
        val sb = StringBuilder()
        for (n in maxOf(range.from.line, s.lines.trimmed)..minOf(range.to.line, s.lines.trimmed + s.lines.size - 1)) {
            val row = s.lines[s.index(n)]
            if (n > range.from.line && !row.wrapped) sb.append('\n')
            val cols = range.cols(n, s.cols) ?: continue
            val next = s.lines.getOrNull(s.index(n) + 1)
            val goesOn = n < range.to.line && next?.wrapped == true
            // Geht der Text in der nächsten Zeile weiter, sind Leerzeichen am Ende echt; eine Lücke vor einem breiten Zeichen ist es nicht
            val gap = goesOn && !row.hasContent(s.cols - 1) && next.width(0) == 2
            val text = row.toText(cols.first, cols.last + 1 - (if (gap && cols.last == s.cols - 1) 1 else 0), trim = !goesOn)
            sb.append(if (n < range.to.line && !goesOn) text.trimEnd(' ') else text)
        }
        return sb.toString().replace('\u00a0', ' ')
    }

    /** Sucht ohne Unterschied zwischen groß und klein in [lines] Zeilen ab [first]. Gibt die Funde und die nächste Zeile zurück. */
    fun find(s: Screen, query: String, first: Long, lines: Int, max: Int, into: MutableList<Range>): Long {
        var n = maxOf(first, s.lines.trimmed)
        val stop = s.lines.trimmed + s.lines.size
        val until = minOf(stop, n + lines)
        while (n < until && into.size < max) {
            val j = joined(s, n) ?: break
            var at = j.text.indexOf(query, 0, ignoreCase = true)
            while (at >= 0 && into.size < max) {
                into.add(j.range(at, at + query.length))
                at = j.text.indexOf(query, at + query.length, ignoreCase = true)
            }
            n = j.end.line + 1
        }
        return n
    }
}
