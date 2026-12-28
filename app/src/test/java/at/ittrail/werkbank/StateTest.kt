package at.ittrail.werkbank

import at.ittrail.werkbank.kern.Author
import at.ittrail.werkbank.kern.Level
import at.ittrail.werkbank.kern.Project
import at.ittrail.werkbank.kern.Turn
import at.ittrail.werkbank.state.Entry
import at.ittrail.werkbank.state.Known
import at.ittrail.werkbank.state.Line
import at.ittrail.werkbank.state.Nav
import at.ittrail.werkbank.state.Place
import at.ittrail.werkbank.state.Sent
import at.ittrail.werkbank.state.Shown
import at.ittrail.werkbank.state.bare
import at.ittrail.werkbank.state.join
import at.ittrail.werkbank.state.lay
import at.ittrail.werkbank.state.peerOf
import at.ittrail.werkbank.text.DayGroup
import at.ittrail.werkbank.text.clock
import at.ittrail.werkbank.text.csv
import at.ittrail.werkbank.text.dayGroup
import at.ittrail.werkbank.text.host
import at.ittrail.werkbank.text.leaf
import at.ittrail.werkbank.ui.screens.Seen
import at.ittrail.werkbank.ui.screens.Tape
import at.ittrail.werkbank.ui.screens.pegs
import at.ittrail.werkbank.ui.screens.shelf
import at.ittrail.werkbank.ui.screens.yoursIn
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

class StateTest {
  private fun turn(at: Long, text: String = "$at", by: Author = Author.CLAUDE) = Turn(by, text, at, 0u, 0u)
  private fun lines(turns: List<Turn>) = lay(Known(turns)).lines

  @Test fun `Neues Ende hängt sich an, Gewachsenes ersetzt das Alte`() {
    val (l, joined) = join(listOf(turn(1), turn(2), turn(3, "halb")), listOf(turn(2), turn(3, "ganz"), turn(4)))
    assertTrue(joined); assertEquals(listOf("1", "2", "ganz", "4"), l.map { it.text })
  }
  @Test fun `Ohne Überlappung zählt nur das Neue`() { val (l, joined) = join(listOf(turn(1), turn(2)), listOf(turn(8), turn(9))); assertFalse(joined); assertEquals(listOf(8L, 9L), l.map { it.at }) }
  @Test fun `Ohne Uhrzeit entscheidet der Text, sonst ginge dazwischen etwas verloren`() {
    val (l, joined) = join(listOf(turn(0, "alt"), turn(5), turn(0, "neu"), turn(7)), listOf(turn(0, "neu"), turn(7), turn(9))); assertTrue(joined); assertEquals(listOf(0L, 5L, 0L, 7L, 9L), l.map { it.at }); assertEquals("alt", l[0].text)
  }
  /** Die Uhr des Handys geht eine Stunde vor: Trotzdem ist die Nachricht angekommen, und eine gleiche von vorhin zählt nicht */
  @Test fun `Unterwegs heißt eine Nachricht, bis der PC sie nennt`() {
    val old = listOf(turn(1_000, "weiter", Author.YOU), turn(2_000)); val x = Sent(turn(3_600_000, "weiter", Author.YOU), 1_000)
    assertFalse(x.arrived(old)); assertFalse(x.arrived(old + turn(3_000, "weiter"))); assertTrue(x.arrived(old + turn(3_000, "weiter\n", Author.YOU)))
    // In der Eingabe am PC stand schon eine Ziffer: Angekommen ist beides zusammen
    val y = Sent(turn(9_000, "Nenne einen\nVogel", Author.YOU), 1_000); assertTrue(y.arrived(old + turn(3_000, "1Nenne einen Vogel", Author.YOU))); assertFalse(y.arrived(old + turn(3_000, "Nenne einen Fisch", Author.YOU)))
  }
  @Test fun `Zieht eine Sitzung um, bleibt ihr Terminal gemeldet, bis die letzte Ansicht geht`() {
    val x = Shown(); x.add("a"); x.add("a"); x.remove("a"); assertTrue("a" in x); x.remove("a"); assertFalse("a" in x); x.remove("a"); x.add("a"); assertTrue("a" in x)
  }
  @Test fun `Lädt eine Spur, steht die Zeit der Aufnahme`() {
    var now = 0L; val x = Tape { now }; x.seek(10.0)
    now = 500; assertEquals(10.5, x.step(false, null), 1e-6); now = 6_000; assertEquals(10.5, x.step(true, 9.0), 1e-6); now = 6_100; assertEquals(10.6, x.step(false, null), 1e-6)
    assertEquals(11.0, x.step(false, 11.0), 1e-6); now = 6_300; assertEquals(11.2, x.step(false, null), 1e-6)
  }
  @Test fun `Derselbe Code vor der Kamera zählt einmal, auch wenn das Bild dazwischen weg war`() {
    val x = Seen(); x.start(0); assertTrue(x.fresh(100, "a")); assertFalse(x.fresh(200, "a"))
    // Gewählt, gescheitert, die Kamera läuft wieder an und sieht erst nichts
    x.start(40_000); assertFalse(x.fresh(40_100, null)); assertFalse(x.fresh(41_000, "a")); assertTrue(x.fresh(41_100, "b")); assertFalse(x.fresh(41_200, "b"))
    // Weggenommen und wieder davorgehalten
    assertFalse(x.fresh(43_000, null)); assertFalse(x.fresh(44_300, null)); assertTrue(x.fresh(44_400, "b"))
  }

  @Test fun `Nichts Neues lässt alles stehen`() { val old = listOf(turn(1)); assertEquals(old to true, join(old, emptyList())) }

  @Test fun `Zeilen stehen verkehrt herum und haben eindeutige Schlüssel`() {
    val l = lines(listOf(turn(1, "Frage", Author.YOU), turn(2, "# A\n\nb"), turn(2, "# A\n\nb")))
    assertEquals(7, l.size); assertTrue(l.last() is Line.You); assertTrue(l.first() is Line.Piece); assertEquals(l.size, l.map { it.key }.toSet().size)
  }

  @Test fun `Die Sprünge kennen jede deiner Nachrichten, auch die noch unterwegs`() {
    val l = lines(listOf(turn(1, "Frage", Author.YOU), turn(2, "a\n\nb"), turn(3, "Noch eine", Author.YOU), turn(4, "c")))
    assertEquals(listOf(2, 6), yoursIn(l, 0, 0)); assertEquals(listOf(1, 2, 5, 9), yoursIn(l, 2, 1)); assertEquals(emptyList<Int>(), yoursIn(emptyList(), 0, 1))
  }

  @Test fun `Tage zählen nach dem Kalender, nicht nach Stunden`() {
    val zone = ZoneId.of("Europe/Vienna")
    fun ms(d: Int, h: Int, m: Int = 12) = LocalDateTime.of(2026, m, d, h, 0).atZone(zone).toInstant().toEpochMilli()
    val now = ms(23, 1)
    assertEquals(DayGroup.Today, dayGroup(ms(23, 0), now, zone)); assertEquals(DayGroup.Yesterday, dayGroup(ms(22, 23), now, zone)); assertEquals(DayGroup.Yesterday, dayGroup(ms(22, 0), now, zone)); assertEquals(DayGroup.Week, dayGroup(ms(17, 12), now, zone))
    assertEquals(DayGroup.Month, dayGroup(ms(16, 12), now, zone)); assertEquals(DayGroup.Older, dayGroup(ms(1, 12, 11), now, zone))
    // Die Uhren der Geräte gehen nicht gleich
    assertEquals(DayGroup.Today, dayGroup(ms(24, 12), now, zone))
  }
  @Test fun `Uhrzeit, Ordner, Adresse, Kennung`() {
    assertEquals("00:07", clock(7.9)); assertEquals("1:01:01", clock(3661.0)); assertEquals("00:00", clock(-3.0))
    assertEquals("werkbank", leaf("C:\\Projects\\werkbank\\")); assertEquals("b", leaf("/a/b")); assertEquals("/", leaf("/")); assertEquals("example.org", host("https://www.example.org/x")); assertEquals("kein Link", host("kein Link"))
    assertEquals("abc", peerOf("@abc~xy~z")); assertEquals("xy~z", bare("@abc~xy~z")); assertEquals("", peerOf("xy")); assertEquals("xy", bare("xy"))
  }
  @Test fun `CSV mit Anführungszeichen, Umbruch in der Zelle und Strichpunkt`() {
    assertEquals(listOf(listOf("Name", "Ort"), listOf("Moser; Sohn", "Linz\nUrfahr"), listOf("a\"b", "")), csv("\uFEFFName;Ort\r\n\"Moser; Sohn\";\"Linz\nUrfahr\"\r\n\"a\"\"b\";\r\n"))
    assertEquals(listOf(listOf("a", "b")), csv("a\tb")); assertEquals(emptyList<List<String>>(), csv(""))
  }

  @Test fun `Öffnen wächst nicht im Kreis`() {
    val n = Nav(); val a = Place.OfSession("a"); val p = Place.OfProject("p"); n.open(a); n.open(p); n.open(a); assertEquals(listOf(Place.Board, a), n.pane.stack.map { it.place })
    n.back(); n.back(); n.back(); assertEquals(Place.Board, n.top)
  }
  @Test fun `Höchstens zwei Bereiche, und einer bleibt immer`() {
    val n = Nav(); val a = Place.OfSession("a"); val b = Place.OfSession("b"); val c = Place.OfSession("c"); n.open(a); n.open(b, side = true); assertEquals(2, n.panes.size); assertEquals(1, n.active)
    n.open(c, side = true); assertEquals(2, n.panes.size); assertEquals(0, n.active); assertEquals(c, n.top)
    // Was schon zu sehen ist, wird nach vorn geholt statt doppelt geöffnet
    n.open(b); assertEquals(1, n.active); n.closePane(1); n.closePane(0); assertEquals(1, n.panes.size); assertEquals(Place.Board, n.top)
  }
  @Test fun `Trennen nimmt nur die Ansichten dieses PCs weg`() {
    val n = Nav(); n.open(Place.OfSession("@aaaaaaaaaa~1")); n.open(Place.OfProject("@bbbbbbbbbb~2")); n.open(Place.OfAsset("@aaaaaaaaaa~3")); n.forget("aaaaaaaaaaaaaaaa")
    assertEquals(listOf(Place.Board, Place.OfProject("@bbbbbbbbbb~2")), n.pane.stack.map(Entry::place))
  }

  @Test fun `ein eben verbundener PC ist zu sehen, auch wenn dort lange nichts lief`() {
    val now = System.currentTimeMillis(); fun p(id: String, peer: String, days: Int) = Project(id, peer, id, "C:/$id", emptyList(), 0u, id.take(2), false, false, now - days * 86_400_000L, false, Level.WORK)
    val all = listOf(p("frisch", "buero", 1), p("alt", "buero", 90), p("server", "neu", 200), p("ablage", "neu", 400))
    assertEquals(listOf("frisch", "server", "ablage"), pegs(all, emptyMap()).map { it.first.id })
    val s = shelf(all, emptyMap(), false); assertEquals(listOf("frisch", "server", "ablage"), s.fresh.map { it.id }); assertEquals(listOf("alt"), s.old.map { it.id })
  }
}
