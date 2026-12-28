package at.ittrail.werkbank

import at.ittrail.werkbank.kern.Author
import at.ittrail.werkbank.kern.Turn
import at.ittrail.werkbank.state.Known
import at.ittrail.werkbank.state.goalIn
import at.ittrail.werkbank.state.lay
import at.ittrail.werkbank.text.marks
import at.ittrail.werkbank.text.terms
import at.ittrail.werkbank.ui.screens.excerpt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Was eine Suche hervorhebt und wohin ein Treffer führt */
class FindTest {
  private fun found(text: String, q: String) = marks(text, terms(q, listOf(text))).map { text.substring(it.first, it.last + 1) }
  private fun turn(at: Long, text: String, by: Author = Author.CLAUDE) = Turn(by, text, at, 0u, 0u)
  private fun lines(turns: List<Turn>) = lay(Known(turns)).lines

  @Test fun `Groß und klein, Akzente und Leerraum zählen nicht`() {
    assertEquals(listOf("Größe"), found("Die Größe passt", "GROSSE")); assertEquals(listOf("Straße"), found("Straße 9", "strasse")); assertEquals(listOf("Cafe\u0301"), found("Im Cafe\u0301 um drei", "café").map { it }); assertEquals(listOf("neuen\n  Mast"), found("den neuen\n  Mast", "neuen mast"))
    // Fugen, an denen lange Wörter umbrechen dürfen, sieht niemand
    assertEquals(listOf("src/\u2060main"), found("in src/\u2060main dort", "src/main"))
  }
  @Test fun `Steht die Eingabe wörtlich da, zählt nur sie, sonst jedes ihrer Wörter`() {
    assertEquals(listOf("letzte Meldung"), found("die letzte Meldung, eine Meldung", "letzte meldung")); assertEquals(listOf("Meldung", "letzte"), found("Meldung, die letzte", "letzte  Meldung"))
    // Einzelne Buchstaben höben die halbe Antwort hervor
    assertEquals(listOf("Meldung"), found("a Meldung", "Meldung a")); assertEquals(emptyList<String>(), found("nichts", "Mast")); assertEquals(emptyList<String>(), found("etwas", " "))
  }
  @Test fun `Was sich überlappt, wird eine Stelle`() = assertEquals(listOf("Störmeldungen"), found("Störmeldungen", "meldungen störmeldung"))
  @Test fun `Der Ausschnitt beginnt kurz vor der Stelle`() {
    val x = excerpt("Anfang " + "wort ".repeat(60) + "Blitzableiter und Ende", "blitzableiter"); assertTrue(x.text.startsWith("… ")); assertTrue(x.text.indexOf("Blitzableiter") < 60); assertEquals("Blitzableiter", x.spanStyles.single().let { x.text.substring(it.start, it.end) })
    assertEquals("kurz", excerpt("  kurz ", "Mast").text)
  }

  @Test fun `Ein Treffer führt zum Kopf der Antwort und zum Block mit dem Wort`() {
    val l = lines(listOf(turn(1, "Wo ist der Mast?", Author.YOU), turn(2, "Am Hang.\n\nDer Mast steht oben.\n\nFertig."), turn(3, "Danach", Author.YOU), turn(4, "Der Mast ist weg."))); val g = checkNotNull(goalIn(l, 2, "mast"))
    assertEquals(2L, g.turn.at); assertEquals(l[g.lead].key, l.first { it is at.ittrail.werkbank.state.Line.Lead && it.turn.at == 2L }.key); assertEquals(g.lead - 2, g.word); assertEquals(listOf("mast"), g.terms)
    assertNull(goalIn(l, 9, "mast")); assertNull("Deine Nachricht ist keine Antwort", goalIn(l, 1, "mast")); assertNull(checkNotNull(goalIn(l, 2, "Brücke")).word)
  }
  @Test fun `Bei gleicher Zeit gilt die Antwort, in der es steht`() { val l = lines(listOf(turn(5, "Der Mast"), turn(5, "Etwas anderes"))); assertEquals("Der Mast", goalIn(l, 5, "Mast")?.turn?.text); assertEquals("Etwas anderes", goalIn(l, 5, "anderes")?.turn?.text) }
}
