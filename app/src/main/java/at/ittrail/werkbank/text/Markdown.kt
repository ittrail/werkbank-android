package at.ittrail.werkbank.text

/** Ein Stück Fließtext mit seinem Schriftbild */
data class Run(val text: String, val bold: Boolean = false, val italic: Boolean = false, val strike: Boolean = false, val code: Boolean = false, val url: String? = null)
sealed interface Block {
  data class Head(val level: Int, val runs: List<Run>) : Block
  data class Para(val runs: List<Run>) : Block
  /** mark: „•“, „1.“ oder „☐“/„☑“ für Aufgaben */
  data class Item(val depth: Int, val mark: String, val runs: List<Run>) : Block
  data class Code(val lang: String, val text: String) : Block
  data class Quote(val blocks: List<Block>) : Block
  data class Table(val head: List<List<Run>>, val align: List<Align>, val rows: List<List<List<Run>>>) : Block
  data object Rule : Block
}
enum class Align { Start, Center, End }

/**
 * Liest das Markdown, das Claude schreibt: Überschriften, Absätze, Listen, Aufgaben, Code, Zitate, Tabellen und Links. HTML bleibt Text, Bilder werden
 * zu ihrer Beschreibung. Was sich nicht deuten lässt, steht da, wie es geschrieben wurde; verloren geht nie etwas.
 */
object Markdown {
  private val fence = Regex("^( {0,3})(`{3,}|~{3,})\\s*([^`\\s]*)[^`]*$")
  private val heading = Regex("^ {0,3}(#{1,6})\\s+(.*?)\\s*#*\\s*$")
  private val item = Regex("^(\\s*)([-*+]|\\d{1,9}[.)])(\\s+)(.*)$")
  private val task = Regex("^\\[([ xX])]\\s+(.*)$")
  private val dashes = Regex("^:?-+:?$")
  // Ohne Regex: Wiederholte Gruppen liefen bei Zeilen aus tausenden Strichen über den Stapel
  private fun isRule(l: String): Boolean { val s = l.filterNot { it.isWhitespace() }; return s.length > 2 && s[0] in "-*_" && s.all { it == s[0] } && l.length - l.trimStart().length < 4 }
  private fun isDelimiter(l: String): Boolean = l.all { it in "|:- \t" } && cells(l).all { dashes.matches(it) }

  fun parse(text: String): List<Block> = blocks(text.replace("\r\n", "\n").split('\n').map { it.replace("\t", "    ") }, 0)

  private fun blocks(lines: List<String>, nest: Int): List<Block> {
    val out = ArrayList<Block>(); val para = ArrayList<String>(); var i = 0
    // Einrückungen der offenen Listen, damit Kinder ihre Tiefe finden
    val indents = ArrayList<Int>()
    fun flush() { if (para.isNotEmpty()) { out += Block.Para(inline(para.joinToString("\n") { it.trim() })); para.clear() } }
    while (i < lines.size) {
      val l = lines[i]
      val f = fence.find(l)
      if (f != null || (indents.isNotEmpty() && fence.find(l.trimStart()) != null)) {
        flush(); val m = f ?: fence.find(l.trimStart())!!; val pad = l.length - l.trimStart().length; val end = m.groupValues[2]; val code = ArrayList<String>(); i++
        while (i < lines.size && !(lines[i].trim().startsWith(end) && lines[i].trim().all { it == end[0] })) { code += lines[i].let { s -> s.drop(minOf(pad, s.length - s.trimStart().length)) }; i++ }
        out += Block.Code(m.groupValues[3], code.joinToString("\n")); i++; continue
      }
      if (l.isBlank()) { flush(); i++; continue }
      val h = heading.find(l)
      if (h != null) { flush(); indents.clear(); out += Block.Head(h.groupValues[1].length, inline(h.groupValues[2])); i++ }
      else {
        if (isRule(l)) { flush(); indents.clear(); out += Block.Rule; i++ }
        else if (l.trimStart().startsWith(">") && nest < 6) {
          flush(); val q = ArrayList<String>()
          while (i < lines.size && lines[i].isNotBlank() && (lines[i].trimStart().startsWith(">") || q.isNotEmpty() && item.find(lines[i]) == null && fence.find(lines[i]) == null)) { q += lines[i].trimStart().removePrefix(">").removePrefix(" "); i++ }
          out += Block.Quote(blocks(q, nest + 1))
        } else if (l.contains('|') && i + 1 < lines.size && lines[i + 1].contains('-') && isDelimiter(lines[i + 1]) && cells(l).size == cells(lines[i + 1]).size) {
          flush(); val head = cells(l); val align = cells(lines[i + 1]).map { c -> if (c.startsWith(":") && c.endsWith(":")) Align.Center else if (c.endsWith(":")) Align.End else Align.Start }; val rows = ArrayList<List<List<Run>>>(); i += 2
          while (i < lines.size && lines[i].isNotBlank() && lines[i].contains('|')) { val c = cells(lines[i]); rows += List(head.size) { n -> inline(c.getOrElse(n) { "" }) }; i++ }
          out += Block.Table(head.map(::inline), align, rows)
        } else {
          val m = item.find(l); val pad = l.length - l.trimStart().length
          if (m != null && !(para.isNotEmpty() && m.groupValues[2][0].isDigit() && m.groupValues[2].dropLast(1) != "1")) {
            flush(); val at = m.groupValues[1].length
            while (indents.isNotEmpty() && at < indents.last()) indents.removeAt(indents.lastIndex)
            if (indents.isEmpty() || at > indents.last() + 1) indents += at
            val body = ArrayList<String>(); body += m.groupValues[4]; i++
            // Fortsetzungen des Punkts bis zur nächsten Leerzeile oder zum nächsten Block
            while (i < lines.size && lines[i].isNotBlank() && item.find(lines[i]) == null && fence.find(lines[i].trimStart()) == null && heading.find(lines[i]) == null && !lines[i].trimStart().startsWith(">") && !lines[i].trimStart().startsWith("|")) { body += lines[i].trim(); i++ }
            val t = task.find(body[0]); if (t != null) body[0] = t.groupValues[2]
            val mark = if (t != null) (if (t.groupValues[1] == " ") "☐" else "☑") else if (m.groupValues[2][0].isDigit()) m.groupValues[2].dropLast(1) + "." else "•"
            out += Block.Item((indents.size - 1).coerceAtMost(5), mark, inline(body.joinToString("\n")))
          } else if (para.isEmpty() && pad >= 2 && indents.isNotEmpty() && pad > indents.last()) {
            // Weiterer Absatz im selben Punkt
            val body = ArrayList<String>(); while (i < lines.size && lines[i].isNotBlank() && item.find(lines[i]) == null && fence.find(lines[i].trimStart()) == null) { body += lines[i].trim(); i++ }
            out += Block.Item((indents.size - 1).coerceAtMost(5), "", inline(body.joinToString("\n")))
          } else { if (pad == 0 && para.isEmpty()) indents.clear(); para += l; i++ }
        }
      }
    }
    flush(); return out
  }
  private fun cells(l: String): List<String> {
    val s = l.trim().removePrefix("|").let { if (it.endsWith("|") && !it.endsWith("\\|")) it.dropLast(1) else it }; val out = ArrayList<String>(); val b = StringBuilder(); var code = false; var i = 0
    while (i < s.length) { val c = s[i]; if (c == '\\' && i + 1 < s.length && s[i + 1] == '|') { b.append('|'); i += 2; continue }; if (c == '`') code = !code; if (c == '|' && !code) { out += b.toString().trim(); b.clear() } else b.append(c); i++ }
    out += b.toString().trim(); return out
  }

  private data class Look(val bold: Boolean = false, val italic: Boolean = false, val strike: Boolean = false, val url: String? = null)
  private const val PUNCT = "\\`*_{}[]()#+-.!|<>~\"'"
  private val auto = Regex("(https?://|www\\.)[^\\s<>\"`|]+")

  fun inline(s: String): List<Run> { val out = ArrayList<Run>(); inline(s, Look(), out, 0); return merge(out) }
  private fun inline(s: String, look: Look, out: MutableList<Run>, depth: Int) {
    val b = StringBuilder(); var i = 0; val ends = Ends(s)
    fun put(t: String, code: Boolean = false, l: Look = look) { if (t.isNotEmpty()) out += Run(t, l.bold, l.italic, l.strike, code, l.url) }
    fun flush() { put(b.toString()); b.clear() }
    while (i < s.length) {
      val c = s[i]
      if (c == '\\' && i + 1 < s.length && s[i + 1] in PUNCT) { b.append(s[i + 1]); i += 2; continue }
      if (c == '`') {
        val n = s.run(i, '`'); val end = ends.code(i + n, n)
        if (end >= 0) { flush(); val t = s.substring(i + n, end); put(if (t.length > 2 && t.startsWith(" ") && t.endsWith(" ") && t.isNotBlank()) t.substring(1, t.length - 1) else t, true); i = end + n } else { b.append(s, i, i + n); i += n }
        continue
      }
      if (depth < 8 && (c == '*' || c == '_' || c == '~')) {
        val n = s.run(i, c); val take = if (c == '~') (if (n == 2) 2 else 0) else minOf(n, 3)
        val open = take > 0 && i + n < s.length && !s[i + n].isWhitespace() && !(c == '_' && i > 0 && s[i - 1].isLetterOrDigit())
        val end = if (open) ends.emphasis(i + take, c, take) else -1
        if (end > i + take) { flush(); inline(s.substring(i + take, end), if (c == '~') look.copy(strike = true) else look.copy(bold = look.bold || take >= 2, italic = look.italic || take != 2), out, depth + 1); i = end + take } else { b.append(s, i, i + n); i += n }
        continue
      }
      if (c == '!' && i + 1 < s.length && s[i + 1] == '[') { val l = link(s, i + 1); if (l != null) { b.append(l.first.ifEmpty { l.second }); i = l.third; continue } }
      if (c == '[' && look.url == null) { val l = link(s, i); if (l != null) { flush(); val web = l.second.startsWith("http://") || l.second.startsWith("https://") || l.second.startsWith("mailto:"); inline(l.first, if (web) look.copy(url = l.second) else look, out, depth + 1); i = l.third; continue } }
      if (c == '<') { val end = s.subSequence(i, minOf(s.length, i + FAR)).indexOf('>') + i; if (end > i) { val u = s.substring(i + 1, end); if (Regex("https?://\\S+").matches(u)) { flush(); put(u, l = look.copy(url = u)); i = end + 1; continue }; if (u == "br" || u == "br/" || u == "br /") { b.append('\n'); i = end + 1; continue } } }
      if ((c == 'h' || c == 'w') && look.url == null && (i == 0 || !s[i - 1].isLetterOrDigit())) {
        val m = auto.matchAt(s, i)
        if (m != null) {
          var u = m.value.trimEnd('.', ',', ';', ':', '!', '?', '*', '_', '\'', '~'); while (u.endsWith(')') && u.count { it == ')' } > u.count { it == '(' }) u = u.dropLast(1)
          if (u.length > 8) { flush(); put(u, l = look.copy(url = if (u.startsWith("www.")) "https://$u" else u)); i += u.length; continue }
        }
      }
      if (c == '\n') { if (b.endsWith("  ")) { while (b.endsWith(" ")) b.setLength(b.length - 1) }; b.append('\n'); i++; continue }
      b.append(c); i++
    }
    flush()
  }
  private fun String.run(i: Int, c: Char): Int { var n = i; while (n < length && this[n] == c) n++; return n - i }
  /** So weit wird nach dem Ende eines Links gesucht. Ohne Grenze kostete jede offene Klammer einmal den ganzen Rest der Antwort. */
  private const val FAR = 4_000

  /** Sucht Enden und merkt sich, wovon es bis zum Schluss keines mehr gibt: Sonst liefe jedes offene Zeichen einer langen Antwort bis an ihr Ende */
  private class Ends(private val s: String) {
    private val none = HashSet<Int>()
    fun code(from: Int, n: Int): Int {
      if (n in none) return -1
      var i = from; while (i < s.length) { if (s[i] == '`') { val m = s.run(i, '`'); if (m == n) return i; i += m } else i++ }
      none += n; return -1
    }
    /** Ende einer Hervorhebung: gleich viele Zeichen, davor kein Leerraum, nicht in Code */
    fun emphasis(from: Int, c: Char, n: Int): Int {
      val key = -(c.code * 4 + n); if (key in none) return -1
      var i = from
      while (i < s.length) {
        if (s[i] == '\\') { i += 2; continue }
        if (s[i] == '`') { val m = s.run(i, '`'); val e = code(i + m, m); i = if (e >= 0) e + m else i + m; continue }
        if (s[i] == c) { val m = s.run(i, c); if (m >= n && !s[i - 1].isWhitespace() && (n == 3 || m == n || m == 3) && !(c == '_' && i + m < s.length && s[i + m].isLetterOrDigit())) return if (m > n) i + m - n else i; i += m; continue }
        i++
      }
      none += key; return -1
    }
  }
  /** `[Text](Adresse "Titel")` ab der Klammer: Text, Adresse, Ende */
  private fun link(s: String, at: Int): Triple<String, String, Int>? {
    val most = minOf(s.length, at + FAR); var i = at + 1; var deep = 1; while (i < most && deep > 0) { when (s[i]) { '\\' -> i++; '[' -> deep++; ']' -> deep-- }; i++ }
    if (deep != 0 || i >= s.length || s[i] != '(') return null
    val text = s.substring(at + 1, i - 1); val from = i + 1; var j = from; deep = 1
    val last = minOf(s.length, from + FAR); while (j < last && deep > 0) { when (s[j]) { '\n' -> return null; '(' -> deep++; ')' -> deep-- }; j++ }
    if (deep != 0) return null
    return Triple(text, s.substring(from, j - 1).trim().replace(Regex("\\s+\"[^\"]*\"$"), "").removeSurrounding("<", ">"), j)
  }
  private fun merge(l: List<Run>): List<Run> {
    val out = ArrayList<Run>(); val b = StringBuilder(); var last: Run? = null
    for (r in l) { val p = last; if (p != null && p.copy(text = r.text) == r) b.append(r.text) else { if (p != null) out += p.copy(text = b.toString()); b.setLength(0); b.append(r.text); last = r } }
    last?.let { out += it.copy(text = b.toString()) }; return out
  }

  /** Nur der Text, etwa für eine Zeile in einer Liste */
  fun plain(s: String): String = parse(s).joinToString(" ") { it.words() }
  fun textOf(b: Block): String = b.words()
  private fun List<Run>.words() = joinToString("") { it.text }
  private fun Block.words(): String = when (this) { is Block.Head -> runs.words(); is Block.Para -> runs.words(); is Block.Item -> runs.words(); is Block.Code -> text; is Block.Quote -> blocks.joinToString(" ") { it.words() }; is Block.Table -> (listOf(head) + rows).joinToString(" ") { r -> r.joinToString(" ") { it.words() } }; Block.Rule -> "" }
}
