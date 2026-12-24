package at.ittrail.werkbank.terminal.emu

/** Ringspeicher für die Zeilen: Vorn fällt heraus, was über das Ende hinausgeht. */
internal class Ring(max: Int) {
    private var items = arrayOfNulls<Line>(max)
    private var start = 0
    var size = 0
        private set
    /** Wie viele Zeilen vorn schon herausgefallen sind. Damit hat jede Zeile eine Nummer, die beim Nachrücken gleich bleibt. */
    var trimmed = 0L
        private set
    var max = max
        set(value) {
            if (value == field) return
            val next = arrayOfNulls<Line>(value)
            for (i in 0 until minOf(value, size)) next[i] = items[at(i)]
            items = next; field = value; start = 0; size = minOf(size, value)
        }
    val full: Boolean get() = size == max

    private fun at(i: Int): Int { val k = start + i; return if (k >= max) k - max else k }
    operator fun get(i: Int): Line = items[at(i)]!!
    fun getOrNull(i: Int): Line? = if (i in 0 until size) items[at(i)] else null
    operator fun set(i: Int, line: Line) { items[at(i)] = line }

    fun push(line: Line) {
        if (size == max) { items[start] = line; start = at(1); trimmed++ } else { items[at(size)] = line; size++ }
    }
    fun pop() { size--; items[at(size)] = null }
    fun dropFirst(n: Int) {
        val k = minOf(n, size)
        repeat(k) { items[start] = null; start = at(1) }
        size -= k; trimmed += k
    }
    fun remove(i: Int) {
        for (k in i until size - 1) items[at(k)] = items[at(k + 1)]
        pop()
    }
    fun insert(i: Int, line: Line) {
        if (size == max) {
            // Vorn fällt eine heraus, also rückt alles vor der Lücke um eins nach vorn
            for (k in 0 until i - 1) items[at(k)] = items[at(k + 1)]
            if (i > 0) items[at(i - 1)] = line
            trimmed++
            return
        }
        size++
        for (k in size - 1 downTo i + 1) items[at(k)] = items[at(k - 1)]
        items[at(i)] = line
    }
    /** Ersetzt den ganzen Inhalt, nach dem Neuumbruch */
    fun replace(lines: List<Line>, dropped: Int) {
        items.fill(null); start = 0; size = lines.size; trimmed += dropped
        for (i in lines.indices) items[i] = lines[i]
    }
}
