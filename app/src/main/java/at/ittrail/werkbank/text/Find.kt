package at.ittrail.werkbank.text

import java.text.Normalizer

/* Fundstellen in einem Text, so großzügig wie die Suche im Kern: Groß und klein, Akzente und Leerraum zählen nicht. */

/** at führt jedes Zeichen zurück an seine Stelle im Text: Leerraum fällt zusammen, und aus ß werden zwei. */
private class Folded(from: CharSequence) {
  val text: String; private val at = IntArray(from.length * 2 + 1); private val end = from.length
  init {
    val b = StringBuilder(from.length)
    fun put(c: Char, i: Int) { at[b.length] = i; b.append(c) }
    for ((i, c) in from.withIndex()) when {
      // Unsichtbare Fugen zum Umbrechen und lose Akzente zählen nicht
      c == '\u200B' || c == '\u2060' || c in '\u0300'..'\u036F' -> {}
      c.isWhitespace() -> if (b.isNotEmpty() && b.last() != ' ') put(' ', i)
      c.code < 0x80 -> put(c.lowercaseChar(), i)
      c == 'ß' || c == 'ẞ' -> { put('s', i); put('s', i) }
      else -> put(if (c.isLetter()) Normalizer.normalize(c.lowercase(), Normalizer.Form.NFD)[0] else c, i)
    }
    text = b.toString(); at[b.length] = end
  }
  /** Bis vor das nächste Zeichen, damit ein loser Akzent bei seinem Buchstaben bleibt */
  fun range(i: Int, n: Int) = at[i]..maxOf(at[i + n - 1], at[i + n] - 1)
}
private fun fold(s: String) = Folded(s).text.trim()

/** Was hervorzuheben ist: die ganze Eingabe, wenn sie irgendwo wörtlich steht, sonst jedes ihrer Wörter */
fun terms(q: String, texts: List<String>): List<String> {
  val whole = fold(q); if (whole.isEmpty()) return emptyList()
  return if (texts.any { whole in Folded(it).text }) listOf(whole) else whole.split(' ').filter { it.length > 1 }.distinct()
}
/** Stellen dieser Wörter der Reihe nach. Was sich überlappt, wird eine. */
fun marks(text: CharSequence, terms: List<String>): List<IntRange> {
  if (terms.isEmpty()) return emptyList()
  val f = Folded(text); val out = ArrayList<IntRange>()
  for (w in terms) { var i = f.text.indexOf(w); while (i >= 0) { out += f.range(i, w.length); i = f.text.indexOf(w, i + w.length) } }
  out.sortBy { it.first }; val one = ArrayList<IntRange>()
  for (r in out) { val last = one.lastOrNull(); if (last != null && r.first <= last.last) one[one.lastIndex] = last.first..maxOf(last.last, r.last) else one += r }
  return one
}
