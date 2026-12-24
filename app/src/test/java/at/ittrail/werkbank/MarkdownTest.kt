package at.ittrail.werkbank

import at.ittrail.werkbank.text.Align
import at.ittrail.werkbank.text.Block
import at.ittrail.werkbank.text.Markdown
import at.ittrail.werkbank.text.Run
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class MarkdownTest {
  private fun parse(s: String) = Markdown.parse(s)
  private fun inline(s: String) = Markdown.inline(s)
  private fun plain(runs: List<Run>) = runs.joinToString("") { it.text }

  @Test fun `Überschrift, Absatz und Trennlinie`() {
    assertEquals(listOf(Block.Head(2, listOf(Run("Ergebnis"))), Block.Para(listOf(Run("Zeile eins\nZeile zwei"))), Block.Rule, Block.Para(listOf(Run("Ende")))), parse("## Ergebnis ##\nZeile eins\n  Zeile zwei\n\n---\nEnde"))
  }
  @Test fun `Rauten ohne Leerzeichen sind keine Überschrift`() = assertEquals(listOf(Block.Para(listOf(Run("#123 ist behoben")))), parse("#123 ist behoben"))

  @Test fun `Listen mit Tiefe, Zahlen und Aufgaben`() {
    val l = parse("- eins\n  - zwei\n    weiter\n- drei\n\n1. erst\n2) dann\n- [x] fertig\n- [ ] offen").map { it as Block.Item }
    assertEquals(listOf(0, 1, 0, 0, 0, 0, 0), l.map { it.depth }); assertEquals(listOf("•", "•", "•", "1.", "2.", "☑", "☐"), l.map { it.mark }); assertEquals("zwei\nweiter", plain(l[1].runs)); assertEquals("offen", plain(l[6].runs))
  }
  @Test fun `Jahreszahl am Zeilenanfang bleibt im Absatz`() = assertEquals(1, parse("Das war im Herbst\n2026. Danach kam nichts.").size)

  @Test fun `Codeblock behält Einrückung und Inhalt`() {
    assertEquals(listOf(Block.Code("kotlin", "fun a() {\n  **b**\n}\n")), parse("```kotlin\nfun a() {\n  **b**\n}\n\n```"))
    assertEquals(listOf(Block.Item(0, "•", listOf(Run("so:"))), Block.Code("", "npm test\n  -x")), parse("- so:\n  ```\n  npm test\n    -x\n  ```"))
    // Beim Mitlesen ist das Ende oft noch nicht da
    assertEquals(listOf(Block.Code("sh", "npm test")), parse("```sh\nnpm test"))
  }
  @Test fun `Code mit vier Strichen enthält einen mit drei`() = assertEquals(listOf(Block.Code("md", "```\nx\n```")), parse("````md\n```\nx\n```\n````"))

  @Test fun `Tabelle mit Ausrichtung, Strich in Code und fehlenden Zellen`() {
    val t = parse("| Datei | Zeilen |\n|:--|--:|\n| `a|b` | 12 |\n| c \\| d |\n\nDanach").first() as Block.Table
    assertEquals(listOf(Align.Start, Align.End), t.align); assertEquals(listOf(listOf("a|b", "12"), listOf("c | d", "")), t.rows.map { r -> r.map(::plain) }); assertTrue(t.rows[0][0][0].code)
  }
  @Test fun `Ein Strich im Satz ist keine Tabelle`() = assertTrue(parse("a | b\nund weiter").single() is Block.Para)

  @Test fun `Zitat mit Liste darin`() = assertEquals(listOf(Block.Quote(listOf(Block.Para(listOf(Run("Er sagte:"))), Block.Item(0, "•", listOf(Run("ja")))))), parse("> Er sagte:\n>\n> - ja"))

  @Test fun `Hervorhebungen, auch verschachtelt`() {
    assertEquals(listOf(Run("a "), Run("b ", bold = true), Run("c", bold = true, italic = true), Run(" d", bold = true), Run(" e")), inline("a **b *c* d** e"))
    assertEquals(listOf(Run("weg", strike = true), Run(" "), Run("beides", bold = true, italic = true)), inline("~~weg~~ ***beides***"))
  }
  @Test fun `Namen mit Unterstrich und lose Sterne bleiben, wie sie sind`() {
    for (s in listOf("status_waiting_for", "2 * 3 * 4", "**offen", "a ** b", "__init", "~5 Minuten", "*", "`halb")) assertEquals(s, plain(inline(s)))
    assertEquals(1, inline("status_waiting_for").size)
  }
  @Test fun `Code im Satz`() {
    assertEquals(listOf(Run("Führ "), Run("npm **run**", code = true), Run(" aus")), inline("Führ `npm **run**` aus")); assertEquals(listOf(Run("a`b", code = true)), inline("``a`b``"))
  }
  @Test fun `Links nur ins Netz, alles andere bleibt Text`() {
    assertEquals(listOf(Run("Seite", url = "https://example.org/a_(b)")), inline("[Seite](https://example.org/a_(b))"))
    assertEquals(listOf(Run("App.kt")), inline("[App.kt](src/App.kt)")); assertEquals(listOf(Run("böse")), inline("[böse](javascript:alert(1))")); assertEquals(listOf(Run("böse")), inline("[böse](file:///data)"))
    assertEquals(listOf(Run("Siehe "), Run("https://example.org/x?a=1", url = "https://example.org/x?a=1"), Run(".")), inline("Siehe https://example.org/x?a=1."))
    assertEquals(listOf(Run("("), Run("www.example.org", url = "https://www.example.org"), Run(")")), inline("(www.example.org)"))
  }
  @Test fun `Bild wird zu seiner Beschreibung`() = assertEquals("Skizze vom Dach", plain(inline("![Skizze vom Dach](https://example.org/x.png)")))
  @Test fun `Maskiertes verliert nur den Schrägstrich`() = assertEquals("*kein* C:\\Projects", plain(inline("\\*kein\\* C:\\Projects")))

  /** Was sich nicht deuten lässt, bleibt stehen: Buchstaben und Ziffern gehen nie verloren, und nichts läuft endlos */
  @Test(timeout = 20_000) fun `Zufälliges verliert keine Buchstaben`() {
    val r = Random(7); val bits = listOf("*", "**", "_", "`", "```", "\n", "\n\n", "  ", "- ", "1. ", "> ", "|", "|--|--|\n", "[", "](", ")", "~~", "#", "# ", "\\", "<", ">", "https://", "wort", "Zeile ", "9")
    repeat(6000) {
      val s = buildString { repeat(r.nextInt(1, 30)) { append(bits.random(r)) } }
      fun words(b: List<Block>): String = b.joinToString("") { x -> when (x) { is Block.Head -> plain(x.runs); is Block.Para -> plain(x.runs); is Block.Item -> x.mark + plain(x.runs); is Block.Code -> x.lang + x.text; is Block.Quote -> words(x.blocks); is Block.Table -> (listOf(x.head) + x.rows).joinToString("") { l -> l.joinToString("", transform = ::plain) }; Block.Rule -> "" } }
      // Adressen in Klammern und überzählige Tabellenspalten dürfen fehlen, darum nur ohne beides
      if ("](" !in s && "|" !in s && "```" !in s) assertEquals(s, Regex("wort|Zeile").findAll(s).count(), Regex("wort|Zeile").findAll(words(parse(s))).count()) else parse(s)
    }
  }
  /** Gezählt wird Rechenzeit, nicht die Uhr: Auf einem vollen Rechner sagte die Uhr nichts über den Parser */
  @Test(timeout = 120_000) fun `Sehr lange Antworten bleiben schnell`() {
    val cpu = java.lang.management.ManagementFactory.getThreadMXBean()
    for ((name, text) in listOf("Auszeichnung" to "**a `b` [c](d) ".repeat(20_000), "Sterne" to "*".repeat(50_000), "Klammern" to "[".repeat(50_000), "Links" to "[a](b".repeat(20_000), "Spitze" to "<a ".repeat(50_000) + ">", "Striche" to "`".repeat(3) + " ` `` a ".repeat(20_000), "Unterstriche" to "_a *b ~~c ".repeat(20_000), "Zitate" to "> ".repeat(2_000) + "x", "Tabelle" to "|a|b|\n|--|--|\n" + "|1|`2|\n".repeat(20_000))) {
      val from = cpu.currentThreadCpuTime; parse(text); val ms = (cpu.currentThreadCpuTime - from) / 1_000_000; println("$name $ms ms"); assertTrue("$name braucht $ms ms", ms < 2_500)
    }
  }
}
