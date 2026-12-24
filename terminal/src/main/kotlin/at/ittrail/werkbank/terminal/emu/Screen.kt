package at.ittrail.werkbank.terminal.emu

/**
 * Bildschirm samt Verlauf. Neuumbruch und Verhalten bei Größenwechsel folgen `Buffer.ts` und `BufferReflow.ts` von xterm.js,
 * weil der PC davon ausgeht: Er zeichnet nach einem Größenwechsel nur neu, was sein Terminal nicht selbst umbricht.
 */
internal class Screen(var cols: Int, var rows: Int, private val scrollback: Int, private val conpty: Boolean) {
    private val keepsHistory = scrollback > 0
    var lines = Ring(rows + scrollback)
        private set
    /** Erste Zeile des Bildschirms, alles davor ist Verlauf */
    var base = 0
    var x = 0
    var y = 0
    var top = 0
    var bottom = rows - 1
    var savedX = 0
    var savedY = 0
    var savedFg = 0
    var savedBg = 0
    var savedCharset: CharArray? = null
    private var tabs = java.util.BitSet()

    init { stops(0) }

    val current: Line get() = lines[base + y]
    fun line(row: Int): Line = lines[base + row]

    fun blank(bg: Int, wrapped: Boolean = false): Line = Line(cols, wrapped).also { if (bg != 0) it.clear(0, bg, Ext.NONE) }

    fun fill(bg: Int = 0) { if (lines.size == 0) repeat(rows) { lines.push(blank(bg)) } }

    /** Leere Zeilen am unteren Rand. Auch eine Schreibmarke oder eine gefärbte Fläche ist nicht leer. */
    fun freeBelow(): Int { var r = rows - 1; while (r > y && line(r).isBlank) r--; return rows - 1 - r }

    /** Leert den Schirm, die Nummern der Zeilen laufen weiter */
    fun clear() {
        base = 0; x = 0; y = 0
        lines.dropFirst(lines.size)
        lines.max = rows + scrollback
        top = 0; bottom = rows - 1
        tabs.clear(); stops(0)
    }

    /** Rückt um eine Zeile weiter. Was oben hinausgeht, kommt in den Verlauf, außer ein Rollbereich beginnt weiter unten. */
    fun scroll(bg: Int, wrapped: Boolean = false) {
        val fresh = blank(bg, wrapped)
        val last = base + bottom
        if (top == 0) {
            val full = lines.full
            if (last == lines.size - 1) lines.push(fresh) else lines.insert(last + 1, fresh)
            if (!full) base++
            if (base > 0) lines[base - 1].compact()
        } else {
            val first = base + top
            for (i in first until last) lines[i] = lines[i + 1]
            lines[last] = fresh
        }
    }

    fun stops(from: Int) { var i = from; while (i < cols) { tabs.set(i); i += TAB } }
    fun setStop(at: Int) = tabs.set(at)
    fun clearStop(at: Int) = tabs.clear(at)
    fun clearStops() = tabs.clear()
    fun nextStop(from: Int): Int { val n = tabs.nextSetBit(from + 1); return if (n < 0 || n >= cols) cols - 1 else n }
    fun previousStop(from: Int): Int = if (from <= 0) 0 else maxOf(0, tabs.previousSetBit(from - 1)).coerceAtMost(cols - 1)

    fun resize(newCols: Int, newRows: Int) {
        val oldCols = cols
        val oldRows = rows
        val max = newRows + scrollback
        if (max > lines.max) lines.max = max
        if (lines.size > 0) {
            if (oldCols < newCols) for (i in 0 until lines.size) lines[i].resize(newCols)
            var down = 0
            if (oldRows < newRows) {
                for (r in oldRows until newRows) {
                    if (lines.size >= newRows + base) continue
                    // Unter Windows zeichnet ConPTY den Schirm neu. Was einmal im Verlauf ist, bleibt dort, sonst stünde es doppelt da.
                    if (!conpty && base > 0 && lines.size <= base + y + down + 1) { base--; down++ } else lines.push(Line(newCols))
                }
            } else {
                for (r in oldRows downTo newRows + 1) {
                    if (lines.size <= newRows + base) continue
                    if (lines.size > base + y + 1) lines.pop() else base++
                }
            }
            if (max < lines.max) {
                val drop = lines.size - max
                if (drop > 0) { lines.dropFirst(drop); base = maxOf(base - drop, 0); savedY = maxOf(savedY - drop, 0) }
                lines.max = max
            }
            x = minOf(x, newCols - 1)
            y = minOf(y, newRows - 1) + down
            savedX = minOf(savedX, newCols - 1)
            top = 0
        } else lines.max = max
        bottom = newRows - 1
        cols = newCols; rows = newRows
        if (keepsHistory && lines.size > 0) {
            if (newCols > oldCols) widen(oldCols, newCols, newRows) else if (newCols < oldCols) narrow(oldCols, newCols, newRows)
            for (i in 0 until base) lines[i].compact()
        }
        // Die alternative Ansicht behält, was rechts übersteht, wie xterm.js: Wird sie wieder breiter, ist es noch da
        if (keepsHistory && oldCols > newCols) for (i in 0 until lines.size) lines[i].resize(newCols)
        stops(if (tabs[newCols]) newCols else previousStop(newCols))
    }

    private fun widen(oldCols: Int, newCols: Int, newRows: Int) {
        val gone = java.util.BitSet()
        var count = 0
        val cursor = base + y
        var first = 0
        while (first < lines.size - 1) {
            var end = first + 1
            if (!lines[end].wrapped) { first++; continue }
            val group = arrayListOf(lines[first])
            while (end < lines.size && lines[end].wrapped) group.add(lines[end++])
            // Die Zeile mit der Schreibmarke gehört dem Programm, es zeichnet sie selbst neu
            if (cursor in first until end) { first = end; continue }
            var to = 0
            var toCol = usedCols(group, 0, oldCols)
            var from = 1
            var fromCol = 0
            while (from < group.size) {
                val have = usedCols(group, from, oldCols)
                val n = minOf(have - fromCol, newCols - toCol)
                group[to].copyFrom(group[from], fromCol, toCol, n)
                toCol += n
                if (toCol == newCols) { to++; toCol = 0 }
                fromCol += n
                if (fromCol == have) { from++; fromCol = 0 }
                // Ein breites Zeichen passt nicht mehr ans Ende: Es rückt ganz in die nächste Zeile
                if (toCol == 0 && to != 0 && group[to - 1].width(newCols - 1) == 2) {
                    group[to].copyFrom(group[to - 1], newCols - 1, toCol++, 1)
                    group[to - 1].set(newCols - 1, Cell.EMPTY, 0, 0, Ext.NONE)
                }
            }
            if (to < group.size) group[to].erase(toCol, newCols, 0, 0, Ext.NONE)
            var i = group.size - 1
            while (i > 0 && (i > to || group[i].trimmedLength() == 0)) { gone.set(first + i); count++; i-- }
            first = end
        }
        if (count == 0) return
        val keep = ArrayList<Line>(lines.size - count)
        for (i in 0 until lines.size) if (!gone[i]) keep.add(lines[i])
        lines.replace(keep, 0)
        repeat(count) {
            if (base == 0) { if (y > 0) y--; if (lines.size < newRows) lines.push(Line(newCols)) } else base--
        }
        savedY = maxOf(savedY - count, 0)
    }

    private fun narrow(oldCols: Int, newCols: Int, newRows: Int) {
        /** Neue Zeilen, je hinter welcher bisherigen sie stehen */
        val added = HashMap<Int, List<Line>>()
        var count = 0
        // Zeilen, die unten wegfallen, weil der Schirm noch nicht voll ist
        var size = lines.size
        var last = size - 1
        while (last >= 0) {
            val end = last
            if (!lines[end].wrapped && lines[end].trimmedLength() <= newCols) { last--; continue }
            var first = end
            while (first > 0 && lines[first].wrapped) first--
            last = first - 1
            if (base + y in first..end) continue
            val group = ArrayList<Line>(end - first + 2)
            for (i in first..end) group.add(lines[i])
            val lastLength = group.last().trimmedLength()
            val lengths = newLengths(group, oldCols, newCols)
            val more = lengths.size - group.size
            val dropped = if (base == 0 && y != size - 1) maxOf(0, y - lines.max + more) else maxOf(0, size - lines.max + more)
            if (more > 0) {
                val fresh = List(more) { Line(newCols, true) }
                added[end] = fresh
                group.addAll(fresh)
                count += more
            }
            var to = lengths.size - 1
            var toCol = lengths.getOrElse(to) { 0 }
            if (toCol == 0) { to--; toCol = lengths.getOrElse(to) { 0 } }
            var from = group.size - maxOf(more, 0) - 1
            var fromCol = lastLength
            while (from >= 0 && to >= 0) {
                val n = minOf(fromCol, toCol)
                group[to].copyFrom(group[from], fromCol - n, toCol - n, n)
                toCol -= n
                if (toCol == 0) { to--; toCol = lengths.getOrElse(to) { 0 } }
                fromCol -= n
                if (fromCol == 0) { from--; fromCol = usedCols(group, maxOf(from, 0), oldCols) }
            }
            for (i in lengths.indices) if (lengths[i] < newCols) { group[i].inflate(); group[i].set(lengths[i], Cell.EMPTY, 0, 0, Ext.NONE); group[i].touch() }
            var shift = more - dropped
            while (shift-- > 0) {
                if (base == 0) { if (y < newRows - 1) { y++; size-- } else base++ }
                else if (base < minOf(lines.max, size + count) - newRows) base++
            }
            savedY = minOf(savedY + more, base + newRows - 1)
        }
        if (count == 0) return
        val all = ArrayList<Line>(size + count)
        for (i in 0 until size) { all.add(lines[i]); added[i]?.let(all::addAll) }
        // Umbrochenes unter Zeilen, die eben unten weggefallen sind
        for (i in size until lines.size) added[i]?.let(all::addAll)
        val drop = maxOf(0, all.size - lines.max)
        lines.replace(if (drop > 0) all.subList(drop, all.size) else all, drop)
    }

    /** Wie viele Spalten einer umbrochenen Zeile wirklich belegt sind: Vor einem breiten Zeichen bleibt am Ende eine frei. */
    private fun usedCols(group: List<Line>, i: Int, cols: Int): Int {
        if (i == group.size - 1) return group[i].trimmedLength()
        val free = !group[i].hasContent(cols - 1) && group[i].width(cols - 1) == 1
        return if (free && group[i + 1].width(0) == 2) cols - 1 else cols
    }

    private fun newLengths(group: List<Line>, oldCols: Int, newCols: Int): List<Int> {
        val need = group.indices.sumOf { usedCols(group, it, oldCols) }
        val out = ArrayList<Int>()
        var col = 0
        var line = 0
        var done = 0
        while (done < need) {
            if (need - done < newCols) { out.add(need - done); break }
            col += newCols
            val have = usedCols(group, line, oldCols)
            if (col > have) { col -= have; line++ }
            val wide = group.getOrNull(line)?.width(col - 1) == 2
            if (wide) col--
            val n = if (wide) newCols - 1 else newCols
            out.add(n); done += n
        }
        return out
    }

    private companion object { const val TAB = 8 }
}
