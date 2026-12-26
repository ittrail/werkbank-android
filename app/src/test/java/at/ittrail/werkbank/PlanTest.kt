package at.ittrail.werkbank

import at.ittrail.werkbank.kern.Repeat
import at.ittrail.werkbank.text.REPEATS
import at.ittrail.werkbank.text.dateOf
import at.ittrail.werkbank.text.freshPlan
import at.ittrail.werkbank.text.tidy
import at.ittrail.werkbank.text.timeOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime

class PlanTest {
  @Test fun `Ein neuer Zeitplan beginnt werktags um sieben, der Tag für einmal ist morgen`() { val p = freshPlan("p", LocalDate.of(2026, 12, 31)); assertEquals("07:00", p.time); assertEquals(Repeat.WORKDAYS, p.repeat); assertEquals("2027-01-01", p.date); assertEquals(listOf(1), p.days); assertTrue(p.on); assertNull(p.id) }
  @Test fun `Was zu einer anderen Wiederholung gehört, geht nicht mit`() {
    val p = freshPlan("p", LocalDate.of(2026, 12, 25)).copy(prompt = " Prüf die Pakete\n", title = " ", days = listOf(1, 4))
    p.tidy().let { assertEquals("Prüf die Pakete", it.prompt); assertEquals("", it.title); assertEquals(emptyList<Int>(), it.days); assertEquals("", it.date) }
    assertEquals(listOf(1, 4), p.copy(repeat = Repeat.WEEKLY).tidy().days); assertEquals("2026-12-26", p.copy(repeat = Repeat.ONCE).tidy().date); assertEquals("", p.copy(repeat = Repeat.WEEKLY).tidy().date)
  }
  @Test fun `Uhrzeit und Tag kommen als Text, auch einmal unlesbar`() { assertEquals(LocalTime.of(6, 30), timeOf("06:30")); assertNull(timeOf("")); assertNull(timeOf("6 Uhr")); assertEquals(LocalDate.of(2026, 12, 26), dateOf("2026-12-26")); assertNull(dateOf("")) }
  @Test fun `Jede Wiederholung steht zur Wahl`() = assertEquals(Repeat.entries.toSet(), REPEATS.map { it.first }.toSet())
}
