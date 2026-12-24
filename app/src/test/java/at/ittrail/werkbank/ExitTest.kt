package at.ittrail.werkbank

import at.ittrail.werkbank.state.Exit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ExitTest {
  private var now = 100_000L
  private val exit = Exit { now }
  private val far = "https://example.org/a?b=1"

  @Test fun `ohne Tippen keine Frage`() { exit.ask(far, gesture = false); assertNull(exit.asking); exit.ask(far, gesture = true); assertNull(exit.asking); exit.tapped(); exit.ask(far, gesture = false); assertNull(exit.asking) }
  @Test fun `nach dem Tippen die volle Adresse`() { exit.tapped(); now += 300; exit.ask(far, true); assertEquals(far, exit.asking) }
  @Test fun `ein Tippen, eine Frage`() {
    exit.tapped(); exit.ask(far, true); exit.ask("https://example.org/zweite", true); assertEquals(far, exit.asking)
    exit.done(); exit.ask("https://example.org/dritte", true); assertNull(exit.asking)
    exit.tapped(); exit.ask("https://example.org/vierte", true); assertEquals("https://example.org/vierte", exit.asking)
  }
  @Test fun `altes Tippen zählt nicht mehr`() { exit.tapped(); now += 2_001; exit.ask(far, true); assertNull(exit.asking) }
  @Test fun `nur http und https`() {
    for (x in listOf("intent://x#Intent;scheme=tel;end", "tel:+431", "mailto:a@example.org", "javascript:alert(1)", "file:///data/data", "content://x/y", "werkbank://koppeln/x#y", "https:///", " https://example.org")) { exit.tapped(); exit.ask(x, true); assertNull(x, exit.asking) }
    exit.tapped(); exit.ask("HTTP://EXAMPLE.ORG/", true); assertEquals("HTTP://EXAMPLE.ORG/", exit.asking)
  }
  @Test fun `endlos lange Adressen fallen weg`() { exit.tapped(); exit.ask("https://example.org/" + "a".repeat(9_000), true); assertNull(exit.asking) }
  @Test fun `mit Bedienungshilfe zählt ihr Aktivieren wie ein Tippen`() {
    exit.tapped(spoken = true); exit.ask(far, false); assertEquals(far, exit.asking); exit.done(); exit.ask(far, false); assertNull(exit.asking)
    exit.tapped(spoken = true); now += 2_001; exit.ask(far, false); assertNull(exit.asking); exit.tapped(); exit.ask(far, false); assertNull(exit.asking)
  }
}
