package at.ittrail.werkbank

import at.ittrail.werkbank.kern.AgentRun
import at.ittrail.werkbank.kern.AgentStatus
import at.ittrail.werkbank.kern.Asset
import at.ittrail.werkbank.kern.AssetKind
import at.ittrail.werkbank.kern.Author
import at.ittrail.werkbank.kern.Meanwhile
import at.ittrail.werkbank.kern.Turn
import at.ittrail.werkbank.state.Known
import at.ittrail.werkbank.state.Line
import at.ittrail.werkbank.state.Unfolded
import at.ittrail.werkbank.state.goalIn
import at.ittrail.werkbank.state.lay
import at.ittrail.werkbank.state.prepend
import at.ittrail.werkbank.state.threaded
import at.ittrail.werkbank.ui.screens.keep
import at.ittrail.werkbank.ui.screens.rowsOf
import at.ittrail.werkbank.ui.screens.yoursIn
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Subagents und Dateien in den Zeilen des Verlaufs */
class LinesTest {
  private fun you(at: Long, text: String, images: Int = 0, assets: List<String> = emptyList()) = Turn(Author.YOU, text, at, 0u, images.toUInt(), emptyList(), assets)
  private fun claude(at: Long, text: String, vararg agents: AgentRun, assets: List<String> = emptyList()) = Turn(Author.CLAUDE, text, at, 0u, 0u, agents.toList(), assets)
  private fun agent(id: String, status: AgentStatus = AgentStatus.DONE) = AgentRun(id, "Titel $id", "Explore", "Sonnet 5.6", 10, 20, status, 3u)
  private fun file(id: String, kind: AssetKind = AssetKind.IMAGE) = Asset(id, "p", "$id.x", "", kind, Author.CLAUDE, 1, 1uL, null, false)
  /** Wie man es liest, von oben nach unten */
  private fun List<Line>.read() = asReversed().map { "${it.key} ${it.depth}" }

  private val nested = Known(
    listOf(you(1, "Frage"), claude(2, "A\n\nB", agent("x"), agent("y", AgentStatus.STOPPED))), null,
    mapOf("x" to Unfolded(listOf(you(5, "Auftrag"), claude(6, "Bericht", agent("z")))), "z" to Unfolded(listOf(claude(7, "Innen"))), "fort" to Unfolded()),
  )

  @Test fun `Subagents stehen über dem Text ihrer Antwort, Aufgeklappte mit allem darin`() {
    val x = lay(nested)
    assertEquals(listOf("1y 0", "2c 0", "a/x 0", "a/x/5y 1", "a/x/6c 1", "a/z 1", "a/z/7c 2", "a/z/7c/0 2", "a/x/6c/0 1", "a/y 0", "2c/0 0", "2c/1 0"), x.lines.read()); assertTrue(x.doing.isEmpty())
    assertEquals(listOf(true, true, false), x.lines.asReversed().filterIsInstance<Line.Agent>().map { it.open }); assertEquals("Titel x", x.lines.filterIsInstance<Line.Lead>().single { it.depth == 1 }.agent)
    // Wer von einem etwas sieht, sieht auch die, in denen er steht
    assertEquals(listOf("x", "z"), x.within["a/z/7c/0"]); assertEquals(listOf("x"), x.within["a/x"]); assertNull(x.within["a/y"]); assertNull(x.within["2c/0"]); assertTrue(x.running.isEmpty())
  }
  @Test fun `Der Auftrag ist für sich zugeklappt`() {
    val shut = lay(nested).lines; assertFalse(shut.filterIsInstance<Line.Brief>().single().open); assertTrue(shut.none { it is Line.Task })
    val open = lay(nested.copy(open = nested.open + ("x" to nested.open.getValue("x").copy(briefs = setOf("a/x/5y"))))).lines; val i = open.indexOfFirst { it is Line.Brief }
    assertTrue((open[i] as Line.Brief).open); assertEquals("Auftrag", (open[i - 1] as Line.Task).text); assertEquals(shut.map { it.key }, open.map { it.key } - open[i - 1].key)
  }
  @Test fun `Dateien stehen unter ihrer Nachricht, soweit sie jemand kennt`() {
    val all = listOf(file("a"), file("b", AssetKind.PDF), file("c")).associateBy { it.id }
    val turns = listOf(you(1, "Schau", 2, listOf("c", "fehlt")), claude(2, "Da", agent("x"), assets = listOf("b", "fehlt", "a")), claude(3, "Nichts", assets = listOf("fehlt")))
    val l = lay(Known(turns)) { all[it] }.lines; assertEquals(listOf("1y 0", "1y/f 0", "2c 0", "a/x 0", "2c/0 0", "2c/f 0", "3c 0", "3c/0 0"), l.read())
    assertEquals(listOf(listOf("c"), listOf("b", "a")), l.asReversed().filterIsInstance<Line.Files>().map { x -> x.files.map { it.id } })
    // Eins der beiden Bilder steht darunter, vom anderen sagt die Zeile, dass es dabei war
    assertEquals(1, l.filterIsInstance<Line.You>().single().hidden); assertEquals(2, lay(Known(turns)).lines.filterIsInstance<Line.You>().single().hidden)
  }
  @Test fun `Wird aus dem, was gerade geschieht, eine Antwort, bleiben die Zeilen dieselben`() {
    val turns = listOf(you(1, "Frage"), claude(2, "Antwort")); val open = mapOf("x" to Unfolded(listOf(you(5, "Auftrag"), claude(6, "Halb"))))
    val a = lay(Known(turns, Meanwhile(3, 4u, listOf(agent("x", AgentStatus.RUNNING))), open)); assertEquals(lay(Known(turns)).lines.read(), a.lines.read()); assertEquals(setOf("x"), a.running)
    assertEquals(listOf("a/x 0", "a/x/5y 1", "a/x/6c 1", "a/x/6c/0 1", "a/x/w 1"), a.doing.read())
    val b = lay(Known(turns + claude(9, "Fertig", agent("x")), null, open)); assertTrue(b.doing.isEmpty()); assertTrue(b.running.isEmpty())
    assertEquals(listOf("1y 0", "2c 0", "2c/0 0", "9c 0") + (a.doing.read() - "a/x/w 1") + "9c/0 0", b.lines.read())
  }
  @Test fun `Kein Schlüssel kommt zweimal vor`() {
    // Derselbe in der Antwort und schon wieder an der Arbeit, und einer, der sich selbst nennt
    val open = mapOf("x" to Unfolded(listOf(claude(6, "a\n\nb", agent("x")), claude(6, "a\n\nb")), 4uL, Meanwhile(7, 0u, listOf(agent("x")))))
    val k = lay(Known(listOf(claude(2, "A", agent("x"), agent("x"))), Meanwhile(3, 0u, listOf(agent("x", AgentStatus.RUNNING))), open)); val keys = (k.lines + k.doing).map { it.key }; assertEquals(keys.size, keys.toSet().size)
  }
  @Test fun `Solange nichts da ist, steht da, warum`() {
    fun of(u: Unfolded, status: AgentStatus = AgentStatus.DONE) = lay(Known(listOf(claude(2, "A", agent("x", status))), null, mapOf("x" to u))).lines.asReversed().filter { it.depth == 1 }
    assertFalse((of(Unfolded()).single() as Line.Blank).loaded); assertTrue((of(Unfolded(emptyList())).single() as Line.Blank).loaded)
    // Eben erst losgeschickt: Gespeichert ist noch nichts, aber er arbeitet
    assertEquals(5u, (of(Unfolded(emptyList(), now = Meanwhile(1, 5u, emptyList())), AgentStatus.RUNNING).single() as Line.Works).tools)
    // Früheres gehört hinter den Auftrag, der vor jedem Abschnitt steht
    assertEquals(listOf("a/x/5y", "a/x/o", "a/x/6c", "a/x/6c/0"), of(Unfolded(listOf(you(5, "Auftrag"), claude(6, "B")), 9uL)).map { it.key })
  }
  @Test fun `Treffer und Sprünge finden ihre Zeile auch zwischen Subagents und Dateien`() {
    val turns = listOf(you(1, "Frage"), claude(2, "Am Hang.\n\nDer Mast steht oben.", agent("x"), assets = listOf("a")))
    val l = lay(Known(turns, null, mapOf("x" to Unfolded(listOf(you(5, "Such den Mast"), claude(6, "Mast gefunden")))))) { file(it) }.lines
    val g = checkNotNull(goalIn(l, 2, "mast")); assertEquals("2c", l[g.lead].key); assertEquals("2c/1", l[checkNotNull(g.word)].key); assertNull("Gesucht wird nur in Claudes Antworten", goalIn(l, 6, "mast"))
    // Der Auftrag eines Subagents ist keine Nachricht von dir
    assertEquals(listOf(2, 11), yoursIn(l, 1, 2)); assertEquals("1y", l[8].key)
  }
  @Test fun `Der Auftrag steht vor jedem Abschnitt und im Verlauf nur einmal`() {
    val brief = you(5, "Auftrag"); val (l, joined) = threaded(listOf(brief, claude(6, "1"), claude(7, "2")), listOf(brief, claude(7, "2 ganz"), claude(8, "3")))
    assertTrue(joined); assertEquals(listOf("Auftrag", "1", "2 ganz", "3"), l.map { it.text })
    // Lange nicht hingesehen: Dazwischen fehlte etwas, und das sähe man nicht
    assertFalse(threaded(l, listOf(brief, claude(20, "9"))).second); assertEquals(listOf("Auftrag", "0", "1"), prepend(listOf(brief, claude(6, "1")), listOf(brief, claude(4, "0"))).map { it.text })
    assertEquals(listOf("0", "1"), prepend(listOf(claude(6, "1")), listOf(claude(4, "0"))).map { it.text })
  }

  @Test fun `Beim Auf- und Zuklappen bleibt stehen, was darüber zu sehen ist`() {
    val seen = listOf("d" to -20, "c" to 80, "b" to 180, "a" to 280); val after = listOf("e", "d", "neu", "c", "b", "a")
    fun List<String>.at(k: Any) = indexOfFirst { it == k }.takeIf { it >= 0 }
    assertEquals(5 to -280, keep(seen, null) { after.at(it) }); assertEquals("Die oberste ist fort", 4 to -180, keep(seen, null) { (after - "a").at(it) }); assertNull(keep(seen, null) { null })
    // Früheres kam unter „b“ dazu: Gelesen wird darunter
    assertEquals(3 to -80, keep(seen, "b") { after.at(it) })
  }
  @Test fun `Bilder hintereinander teilen sich eine Reihe`() {
    val l = listOf(file("a"), file("b"), file("c"), file("d", AssetKind.PDF), file("e", AssetKind.VIDEO), file("f")); assertEquals(listOf("ab", "c", "d", "e", "f"), rowsOf(l, 2).map { x -> x.joinToString("") { it.id } }); assertEquals(6, rowsOf(l, 1).size)
  }
}
