package at.ittrail.werkbank.terminal.emu

import java.text.BreakIterator

/**
 * Bildschirmtastaturen bearbeiten ein Textfeld: Sie ersetzen Wörter, löschen, setzen die Schreibmarke. Ein Terminal kennt nur Tasten.
 * Das hier rechnet aus, mit welchen Tasten aus dem einen Text der andere wird.
 */
internal object Edit {
    /** Erst [move] Zeichen gehen (nach links negativ), [delete] mal zurück löschen, [insert] schreiben, am Ende [after] gehen */
    data class Steps(val move: Int, val delete: Int, val insert: String, val after: Int)

    fun between(old: String, at: Int, new: String, to: Int): Steps {
        val a = marks(old)
        val b = marks(new)
        // Verglichen werden ganze Zeichen, wie man sie sieht: Ein halbes Emoji lässt sich nicht löschen
        var head = 0
        while (head < a.size - 1 && head < b.size - 1 && same(old, a, head, new, b, head)) head++
        var tail = 0
        while (tail < a.size - 1 - head && tail < b.size - 1 - head && same(old, a, a.size - 2 - tail, new, b, b.size - 2 - tail)) tail++
        val deleteTo = a.size - 1 - tail
        val insertTo = b.size - 1 - tail
        if (head == deleteTo && head == insertTo) return Steps(0, 0, "", index(b, to) - index(a, at))
        return Steps(deleteTo - index(a, at), deleteTo - head, new.substring(b[head], b[insertTo]), index(b, to) - insertTo)
    }

    /** Wie viele sichtbare Zeichen [text] hat */
    fun length(text: String): Int = marks(text).size - 1
    /** Wo das letzte sichtbare Zeichen vor [at] beginnt */
    fun before(text: String, at: Int): Int = marks(text).let { it[maxOf(0, index(it, at) - 1)] }

    private fun index(marks: IntArray, at: Int): Int = marks.binarySearch(at).let { if (it >= 0) it else -it - 2 }
    private fun same(s: String, a: IntArray, i: Int, t: String, b: IntArray, k: Int): Boolean {
        val n = a[i + 1] - a[i]
        return n == b[k + 1] - b[k] && s.regionMatches(a[i], t, b[k], n)
    }
    private fun marks(text: String): IntArray {
        if (text.isEmpty()) return intArrayOf(0)
        val it = BreakIterator.getCharacterInstance()
        it.setText(text)
        val out = ArrayList<Int>(text.length + 1)
        var p = it.first()
        while (p != BreakIterator.DONE) { out.add(p); p = it.next() }
        return out.toIntArray()
    }
}
