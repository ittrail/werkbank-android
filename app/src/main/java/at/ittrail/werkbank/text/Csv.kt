package at.ittrail.werkbank.text

/** Liest CSV und TSV mit Anführungszeichen; das Trennzeichen ist das, das in der ersten Zeile am häufigsten steht. */
fun csv(s: String): List<List<String>> {
  val text = s.removePrefix("\uFEFF"); val first = text.lineSequence().firstOrNull().orEmpty(); val by = listOf(';', ',', '\t', '|').maxBy { c -> first.count { it == c } }
  val rows = ArrayList<List<String>>(); var row = ArrayList<String>(); val b = StringBuilder(); var quoted = false; var i = 0
  while (i < text.length) {
    val c = text[i]
    when {
      quoted -> if (c == '"') { if (text.getOrNull(i + 1) == '"') { b.append('"'); i++ } else quoted = false } else b.append(c)
      c == '"' && b.isEmpty() -> quoted = true
      c == by -> { row += b.toString(); b.clear() }
      c == '\n' || c == '\r' -> { if (c == '\r' && text.getOrNull(i + 1) == '\n') i++; row += b.toString(); b.clear(); if (row.size > 1 || row[0].isNotEmpty()) rows += row; row = ArrayList() }
      else -> b.append(c)
    }
    i++
  }
  if (b.isNotEmpty() || row.isNotEmpty()) { row += b.toString(); rows += row }
  return rows
}
