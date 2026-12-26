package at.ittrail.werkbank

import at.ittrail.werkbank.text.HOUR
import at.ittrail.werkbank.text.Period
import at.ittrail.werkbank.text.Step
import at.ittrail.werkbank.text.edges
import at.ittrail.werkbank.text.range
import at.ittrail.werkbank.text.ticks
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

/** Dieselben Fälle wie werkbank/test/verbrauch.test.ts */
class UsageTest {
  private val vienna = ZoneId.of("Europe/Vienna")
  private fun ms(y: Int, m: Int, d: Int, h: Int = 0, min: Int = 0) = LocalDateTime.of(y, m, d, h, min).atZone(vienna).toInstant().toEpochMilli()
  private val now = ms(2026, 12, 25, 14, 20)
  private fun Period.on(since: Long = 0, free: Pair<Long, Long>? = null) = range(now, since, free, vienna)

  @Test fun `Zeiträume beginnen und enden mit dem Tag am Ort`() {
    assertEquals(ms(2026, 12, 25, 14) to ms(2026, 12, 25, 15), Period.Hour.on())
    assertEquals(ms(2026, 12, 25) to ms(2026, 12, 26), Period.Today.on()); assertEquals(ms(2026, 12, 24) to ms(2026, 12, 25), Period.Yesterday.on())
    // Freitag: Die Woche beginnt am Montag davor
    assertEquals(ms(2026, 12, 21) to ms(2026, 12, 28), Period.Week.on())
    assertEquals(ms(2026, 12, 19) to ms(2026, 12, 26), Period.Days7.on()); assertEquals(ms(2026, 11, 26) to ms(2026, 12, 26), Period.Days30.on())
    assertEquals(ms(2026, 12, 1) to ms(2027, 1, 1), Period.Month.on())
    assertEquals(ms(2026, 7, 11) to ms(2026, 12, 26), Period.All.on(ms(2026, 7, 11, 9))); assertEquals(Period.Today.on(), Period.All.on())
    // Verkehrt herum gewählt zählt trotzdem, beide Tage ganz
    assertEquals(ms(2026, 12, 3) to ms(2026, 12, 6), Period.Free.on(free = ms(2026, 12, 5, 12) to ms(2026, 12, 3, 12)))
  }
  @Test fun `Tage haben auch bei der Zeitumstellung ihre eigenen Grenzen`() {
    val e = edges(ms(2026, 3, 28), ms(2026, 3, 31), Step.Day, zone = vienna)!!
    assertEquals(listOf(ms(2026, 3, 28), ms(2026, 3, 29), ms(2026, 3, 30), ms(2026, 3, 31)), e); assertEquals(23 * HOUR, e[2] - e[1])
    assertEquals(24, edges(ms(2026, 3, 29), ms(2026, 3, 30), Step.Hour, zone = vienna)!!.size)
  }
  @Test fun `Wochen und Monate werden am Rand gekürzt, zu viele Abschnitte gibt es nicht`() {
    assertEquals(listOf(ms(2026, 12, 1), ms(2026, 12, 7), ms(2026, 12, 14), ms(2026, 12, 21), ms(2026, 12, 28), ms(2027, 1, 1)), edges(ms(2026, 12, 1), ms(2027, 1, 1), Step.Week, zone = vienna))
    assertEquals(listOf(ms(2026, 11, 26), ms(2026, 12, 1), ms(2026, 12, 26)), edges(ms(2026, 11, 26), ms(2026, 12, 26), Step.Month, zone = vienna))
    assertNull(edges(ms(2026, 11, 26), ms(2026, 12, 26), Step.Hour, zone = vienna)); assertNull(edges(ms(2026, 11, 26), ms(2026, 12, 26), Step.Day, 20, vienna))
  }
  @Test fun `Marken sind glatt und reichen über den höchsten Balken`() {
    assertEquals(listOf(0L, 1L), ticks(0)); assertEquals(listOf(0L, 1L, 2L), ticks(2)); assertEquals(listOf(0L, 50L, 100L), ticks(100)); assertEquals(listOf(0L, 20_000_000L, 40_000_000L, 60_000_000L), ticks(41_300_000))
  }
}
