package at.ittrail.werkbank.text

import android.content.res.Resources
import android.text.format.DateFormat
import androidx.compose.runtime.compositionLocalOf
import at.ittrail.werkbank.kern.AttentionReason
import at.ittrail.werkbank.kern.Project
import at.ittrail.werkbank.kern.Session
import at.ittrail.werkbank.kern.SessionState
import java.text.NumberFormat
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.time.temporal.ChronoUnit

/** Jetzt, im Takt einer halben Minute: Danach richten sich alle Zeitangaben zugleich */
val LocalNow = compositionLocalOf { System.currentTimeMillis() }

private fun at(ms: Long, zone: ZoneId): ZonedDateTime = Instant.ofEpochMilli(ms).atZone(zone)
internal fun Resources.format(skeleton: String) = DateTimeFormatter.ofPattern(DateFormat.getBestDateTimePattern(locale, skeleton), locale)

/** Kurze Zeitangabe für schmale Spalten: jetzt, 4 min, 3 h, gestern, Montag, 12. Dez. */
fun Resources.age(ms: Long, now: Long, zone: ZoneId = ZoneId.systemDefault()): String {
  if (ms == 0L) return ""
  val s = (now - ms) / 1000; if (s < 60) return t("time.now"); if (s < 3600) return t("time.minutes", "n" to s / 60)
  val d = at(ms, zone).toLocalDate(); val today = at(now, zone).toLocalDate()
  return when (val days = ChronoUnit.DAYS.between(d, today)) { 0L -> t("time.hours", "n" to s / 3600); 1L -> t("time.yesterday"); else -> if (days < 7) weekday(d.dayOfWeek) else d.format(format(if (d.year == today.year) "dMMM" else "dMMMy")) }
}
internal fun Resources.weekday(d: DayOfWeek) = d.getDisplayName(TextStyle.FULL_STANDALONE, locale)

/** Wie „vor 4 Minuten“ für den, der zuhört: Die Abkürzungen der schmalen Spalte lesen sich schlecht vor. */
fun Resources.spokenAge(ms: Long, now: Long): String = when {
  ms == 0L -> ""
  now - ms < 60_000 -> t("time.now")
  // Mitten im Satz: „vor 11 Minuten“, „gestern“. Ein Datum beginnt mit dem Tag oder dem Monat, das bleibt, wie es ist.
  else -> android.text.format.DateUtils.getRelativeTimeSpanString(ms, now, android.text.format.DateUtils.MINUTE_IN_MILLIS).toString().let { if (now - ms < android.text.format.DateUtils.WEEK_IN_MILLIS) it.replaceFirstChar { x -> x.lowercase(locale) } else it }
}
/** Wie lange etwas gedauert hat: 41 s, 5 min, 1 h 20 min */
fun Resources.span(ms: Long): String {
  val s = (ms + 500) / 1000; if (s < 60) return t("session.seconds", "n" to s)
  val m = s / 60; if (m < 60) return t("time.minutes", "n" to m)
  return listOf(t("time.hours", "n" to m / 60), if (m % 60 > 0) t("time.minutes", "n" to m % 60) else "").filter { it.isNotEmpty() }.joinToString(" ")
}
/** Seit wann etwas weg ist: heute die Uhrzeit, sonst mit Tag */
fun Resources.since(ms: Long, now: Long, zone: ZoneId = ZoneId.systemDefault()): String {
  val d = at(ms, zone); val days = ChronoUnit.DAYS.between(d.toLocalDate(), at(now, zone).toLocalDate()); val time = d.format(format("jmm"))
  return when { days == 0L -> time; days == 1L -> "${t("time.yesterday")}, $time"; days < 7 -> "${weekday(d.dayOfWeek)}, $time"; else -> dateTime(ms) }
}
/** Fehlt einer Zeile am PC die Uhrzeit, kommt 0. Dann steht hier nichts statt 1970. */
fun Resources.dateTime(ms: Long, zone: ZoneId = ZoneId.systemDefault()): String = if (ms == 0L) "" else at(ms, zone).format(format("EEEdMMMjmm"))
fun Resources.day(ms: Long, zone: ZoneId = ZoneId.systemDefault()): String = at(ms, zone).format(format("EEEEdMMMM"))

enum class DayGroup(val key: String) { Today("time.groupToday"), Yesterday("time.groupYesterday"), Week("time.groupWeek"), Month("time.groupMonth"), Older("time.groupOlder") }
fun dayGroup(ms: Long, now: Long, zone: ZoneId = ZoneId.systemDefault()): DayGroup {
  val today: LocalDate = at(now, zone).toLocalDate()
  return when (ChronoUnit.DAYS.between(at(ms, zone).toLocalDate(), today)) { in Long.MIN_VALUE..0 -> DayGroup.Today; 1L -> DayGroup.Yesterday; in 2..6 -> DayGroup.Week; in 7..30 -> DayGroup.Month; else -> DayGroup.Older }
}

fun Resources.bytes(n: Long): String {
  val f = NumberFormat.getInstance(locale)
  return when { n < 1024 -> "${f.format(n)} B"; n < 1_048_576 -> "${f.format((n + 512) / 1024)} KB"; n < 1_048_576_000 -> "${f.format((n + 524_288) / 1_048_576)} MB"; else -> { f.minimumFractionDigits = 1; f.maximumFractionDigits = 1; "${f.format(n / 1_073_741_824.0)} GB" } }
}
fun clock(seconds: Double): String { val n = maxOf(0, seconds.toInt()); return (if (n >= 3600) "${n / 3600}:" else "") + "%02d:%02d".format(java.util.Locale.ROOT, n % 3600 / 60, n % 60) }

/** Ein Satz, der sagt, was mit der Sitzung los ist. Ist der PC weg, weiß niemand, was sie dort tut. „Geparkt“ wäre geraten. */
fun Resources.state(s: Session, now: Long, p: Project? = null): String = if (p?.offline == true) t("app.offline") else when (s.state) {
  SessionState.DONE -> t("common.statusDone"); SessionState.WAITING_PERMISSION -> t("common.waitingPermission"); SessionState.WAITING_DIALOG -> t("common.waitingDialog"); SessionState.WAITING_ANSWER -> t("common.waitingAnswer")
  SessionState.STARTING -> t("common.statusStarting"); SessionState.BUSY -> t("common.statusBusy"); SessionState.SHELL -> t("common.statusShell"); SessionState.READY -> t("common.statusReady"); SessionState.READY_ELSEWHERE -> t("common.statusReadyElsewhere"); SessionState.PARKED -> t("common.statusParked")
  SessionState.AT_LIMIT -> t("common.statusLimit", "when" to near(s.limit?.resets ?: now, now)); SessionState.LIMIT_OVER -> t("common.statusLimitOver"); SessionState.GOES_ON -> t("common.statusGoesOn", "when" to near(s.limit?.again ?: now, now))
}
/** Am Limit stehen geblieben. Ob sie dabei offen ist, sagt `live`: Diese drei stehen auch anstelle von „geparkt“. */
val Session.halted get() = state == SessionState.AT_LIMIT || state == SessionState.LIMIT_OVER || state == SessionState.GOES_ON
/** Von einer geparkten, die nichts Besonderes hat, ist das Alter wichtiger als ihr Zustand */
val Session.tells get() = live != null || attention != null || halted
/** In „Braucht dich“ genügt „ist fertig“ */
fun Resources.need(s: Session, now: Long): String = if (s.attention?.reason == AttentionReason.DONE) t("sidebar.done") else state(s, now)
fun host(url: String): String = runCatching { java.net.URI(url).host?.removePrefix("www.") }.getOrNull() ?: url
fun leaf(path: String): String = path.trimEnd('\\', '/').let { it.substring(maxOf(it.lastIndexOf('\\'), it.lastIndexOf('/')) + 1) }.ifEmpty { path }
