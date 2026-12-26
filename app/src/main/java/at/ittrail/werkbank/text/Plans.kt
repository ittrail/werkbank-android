package at.ittrail.werkbank.text

import android.content.res.Resources
import android.icu.text.ListFormatter
import at.ittrail.werkbank.kern.Plan
import at.ittrail.werkbank.kern.PlanInput
import at.ittrail.werkbank.kern.PlanRun
import at.ittrail.werkbank.kern.Repeat
import at.ittrail.werkbank.kern.RunResult
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime

/* Zeitpläne in Worten. Wann einer wirklich läuft, rechnet nur der PC, dessen Uhr gilt: `Plan.next`. */

val REPEATS = listOf(Repeat.DAILY to "plan.daily", Repeat.WORKDAYS to "plan.workdays", Repeat.WEEKLY to "plan.weekly", Repeat.ONCE to "plan.once")

/** Vom PC kommen Uhrzeit und Tag als Text. Ist einer davon unlesbar, steht er da, wie er kam. */
fun timeOf(time: String): LocalTime? = runCatching { LocalTime.parse(time) }.getOrNull()
fun dateOf(date: String): LocalDate? = runCatching { LocalDate.parse(date) }.getOrNull()
fun Resources.clockOf(time: String): String = timeOf(time)?.format(format("jmm")) ?: time
/** 1 = Montag */
fun Resources.dayName(n: Int, short: Boolean = false): String = DayOfWeek.of(n).let { if (short) it.getDisplayName(java.time.format.TextStyle.SHORT_STANDALONE, locale) else weekday(it) }

/** „Montag bis Freitag um 06:30“ */
fun Resources.rhythm(p: Plan): String {
  val time = clockOf(p.time)
  return when (p.repeat) {
    Repeat.ONCE -> t("plan.onceAt", "day" to (dateOf(p.date)?.format(format("EEEdMMMM")) ?: p.date), "time" to time); Repeat.DAILY -> t("plan.dailyAt", "time" to time); Repeat.WORKDAYS -> t("plan.workdaysAt", "time" to time)
    Repeat.WEEKLY -> t("plan.weeklyAt", "days" to ListFormatter.getInstance(locale).format(p.days.sorted().map { dayName(it) }), "time" to time)
  }
}
/** Der nächste Lauf, oder dass keiner kommt. Bei „Einmal“ stünde er schon in der Zeile darüber. */
fun Resources.coming(p: Plan, now: Long): String? = if (!p.on) t("plan.off") else p.next?.takeIf { p.repeat != Repeat.ONCE }?.let { t("plan.next", "when" to near(it, now)) }
fun Resources.outcome(r: PlanRun): String = t(when (r.result) { RunResult.STARTED -> "plan.started"; RunResult.SKIPPED -> "plan.skipped"; RunResult.MISSED -> "plan.missed"; RunResult.FAILED -> "plan.notStarted" }, "when" to dateTime(r.at))

/** Womit ein neuer Zeitplan beginnt */
fun freshPlan(projectId: String, today: LocalDate): PlanInput = PlanInput(null, projectId, "", "", "07:00", Repeat.WORKDAYS, listOf(1), today.plusDays(1).toString(), true)
/** Was nur zu einer anderen Wiederholung gehört, geht nicht mit */
fun PlanInput.tidy(): PlanInput = copy(title = title.trim(), prompt = prompt.trim(), days = if (repeat == Repeat.WEEKLY) days else emptyList(), date = if (repeat == Repeat.ONCE) date else "")
