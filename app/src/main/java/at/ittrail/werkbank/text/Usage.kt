package at.ittrail.werkbank.text

import android.content.res.Resources
import android.icu.text.CompactDecimalFormat
import java.text.NumberFormat
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.temporal.ChronoUnit
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.pow

/* Zeiträume des Verbrauchs, wie werkbank/src/shared/verbrauch.ts, in der Zeitzone dessen, der hinsieht. */

const val HOUR = 3_600_000L
/** Mehr Grenzen beantwortet kein PC */
private const val MAX_EDGES = 400

enum class Period(val key: String) {
  Hour("usage.stunde"), Today("usage.heute"), Yesterday("usage.gestern"), Week("usage.woche"), Days7("usage.tage7"), Month("usage.monat"), Days30("usage.tage30"), All("usage.gesamt"), Free("usage.frei")
}
enum class Step(val key: String) { Hour("usage.stepStunde"), Day("usage.stepTag"), Week("usage.stepWoche"), Month("usage.stepMonat") }

private fun at(ms: Long, zone: ZoneId): ZonedDateTime = Instant.ofEpochMilli(ms).atZone(zone)
private fun LocalDate.ms(zone: ZoneId) = atStartOfDay(zone).toInstant().toEpochMilli()
private fun date(ms: Long, zone: ZoneId) = at(ms, zone).toLocalDate()
private fun hour(ms: Long, zone: ZoneId) = at(ms, zone).truncatedTo(ChronoUnit.HOURS).toInstant().toEpochMilli()
/** Montag = 0 */
private val LocalDate.weekday get() = dayOfWeek.value - 1

/** Anfang und Ende. since = älteste gezählte Antwort; free = zwei Tage, beide zählen ganz */
fun Period.range(now: Long, since: Long, free: Pair<Long, Long>?, zone: ZoneId = ZoneId.systemDefault()): Pair<Long, Long> {
  val d = date(now, zone); fun span(a: LocalDate, b: LocalDate) = a.ms(zone) to b.ms(zone)
  return when (this) {
    Period.Hour -> hour(now, zone).let { it to it + HOUR }
    Period.Today -> span(d, d.plusDays(1)); Period.Yesterday -> span(d.minusDays(1), d)
    Period.Week -> d.minusDays(d.weekday.toLong()).let { span(it, it.plusDays(7)) }
    Period.Days7 -> span(d.minusDays(6), d.plusDays(1)); Period.Days30 -> span(d.minusDays(29), d.plusDays(1))
    Period.Month -> d.withDayOfMonth(1).let { span(it, it.plusMonths(1)) }
    Period.All -> span(date(if (since > 0) since else now, zone), d.plusDays(1))
    Period.Free -> { val (a, b) = free ?: (now to now); span(date(minOf(a, b), zone), date(maxOf(a, b), zone).plusDays(1)) }
  }
}
private fun next(ms: Long, s: Step, zone: ZoneId): Long = date(ms, zone).let { d ->
  when (s) { Step.Hour -> hour(ms, zone) + HOUR; Step.Day -> d.plusDays(1).ms(zone); Step.Week -> d.plusDays(7L - d.weekday).ms(zone); Step.Month -> d.withDayOfMonth(1).plusMonths(1).ms(zone) }
}
/** Grenzen der Abschnitte. Der erste und der letzte können kürzer sein. null = zu viele */
fun edges(from: Long, to: Long, s: Step, most: Int = MAX_EDGES, zone: ZoneId = ZoneId.systemDefault()): List<Long>? {
  val out = mutableListOf(from); var t = next(from, s, zone)
  while (t < to) { out += t; if (out.size >= most) return null; t = next(t, s, zone) }
  return out + to
}
/** Glatte Marken: 1, 2 oder 5 mal eine Zehnerpotenz, zwei bis vier Stück über der Null */
fun ticks(max: Long): List<Long> {
  if (max <= 0) return listOf(0, 1)
  val raw = max / 3.0; val p = 10.0.pow(floor(log10(raw))); val s = maxOf(1.0, listOf(1, 2, 5, 10).map { it * p }.first { it >= raw })
  return (0..ceil(max / s - 1e-9).toInt()).map { (it * s).toLong() }
}

/** 157.667, 1,28 Mrd.: bis zu einer Million ganz, darüber drei Stellen */
fun Resources.count(n: Long): String = if (abs(n) < 1_000_000) NumberFormat.getIntegerInstance(locale).format(n)
  else CompactDecimalFormat.getInstance(locale, CompactDecimalFormat.CompactStyle.SHORT).apply { setSignificantDigitsUsed(true); maximumSignificantDigits = 3; minimumSignificantDigits = 1 }.format(n)

/** Zeitpunkt in der Nähe: heute und bis morgen früh die Uhrzeit, sonst mit Wochentag */
fun Resources.near(ms: Long, now: Long, zone: ZoneId = ZoneId.systemDefault()): String = at(ms, zone).format(format(if (abs(ms - now) < 18 * HOUR) "jmm" else "EEEjmm"))
fun Resources.shortDay(ms: Long, year: Boolean = false, zone: ZoneId = ZoneId.systemDefault()): String = at(ms, zone).format(format(if (year) "dMMMy" else "dMMM"))
/** Ein ganzer Abschnitt in Worten */
fun Resources.section(from: Long, to: Long, step: Step, zone: ZoneId = ZoneId.systemDefault()): String = when {
  step == Step.Hour -> "${at(from, zone).format(format("EEEdMMMjmm"))}–${at(to, zone).format(format("jmm"))}"
  step == Step.Day -> at(from, zone).format(format("EEEdMMM"))
  step == Step.Month && at(from, zone).dayOfMonth == 1 -> at(from, zone).format(format("LLLLy"))
  else -> "${shortDay(from, zone = zone)} – ${shortDay(to - 1, zone = zone)}"
}
/** Marke unter einem Balken */
fun Resources.mark(ms: Long, step: Step, bars: Int, zone: ZoneId = ZoneId.systemDefault()): String = at(ms, zone).format(format(when { step == Step.Hour -> "j"; step == Step.Month -> "LLL"; step == Step.Day && bars <= 7 -> "EEE"; else -> "dMMM" }))
