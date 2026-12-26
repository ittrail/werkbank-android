package at.ittrail.werkbank.ui.sheets

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import at.ittrail.werkbank.kern.Fail
import at.ittrail.werkbank.kern.Part
import at.ittrail.werkbank.kern.Phrase
import at.ittrail.werkbank.kern.PlanInput
import at.ittrail.werkbank.kern.Repeat
import at.ittrail.werkbank.state.LocalStore
import at.ittrail.werkbank.state.Sheet
import at.ittrail.werkbank.state.live
import at.ittrail.werkbank.state.rights
import at.ittrail.werkbank.state.tried
import at.ittrail.werkbank.text.REPEATS
import at.ittrail.werkbank.text.dateOf
import at.ittrail.werkbank.text.dayName
import at.ittrail.werkbank.text.freshPlan
import at.ittrail.werkbank.text.t
import at.ittrail.werkbank.text.tidy
import at.ittrail.werkbank.ui.LocalColors
import at.ittrail.werkbank.ui.Type
import at.ittrail.werkbank.ui.parts.DayButton
import at.ittrail.werkbank.ui.parts.Field
import at.ittrail.werkbank.ui.parts.Note
import at.ittrail.werkbank.ui.parts.RadioRow
import at.ittrail.werkbank.ui.parts.SheetFrame
import at.ittrail.werkbank.ui.parts.Text
import at.ittrail.werkbank.ui.parts.TimeButton
import at.ittrail.werkbank.ui.parts.bigText
import at.ittrail.werkbank.ui.parts.short
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.launch

private val TEXT = KeyboardOptions(KeyboardCapitalization.Sentences)

/** Wann Claude von selbst womit beginnt. Was daran nicht geht, steht im Blatt und nicht darunter: Dort läge es über den Knöpfen. */
@Composable
fun EditPlan(x: Sheet.EditPlan, close: () -> Unit) {
  val store = LocalStore.current; val client = store.client ?: return; val c = LocalColors.current; val r = rights(x.projectId); val name = live(Part.SESSIONS, x.projectId) { project(x.projectId)?.name.orEmpty() }
  val start = remember { x.id?.let { client.plan(it) }?.let { PlanInput(it.id, it.projectId, it.title, it.prompt, it.time, it.repeat, it.days.ifEmpty { listOf(1) }, it.date.ifEmpty { freshPlan(x.projectId, LocalDate.now()).date }, it.on) } ?: freshPlan(x.projectId, LocalDate.now()).copy(id = x.id) }
  var prompt by rememberSaveable { mutableStateOf(start.prompt) }; var title by rememberSaveable { mutableStateOf(start.title) }; var repeat by rememberSaveable { mutableStateOf(start.repeat) }; var time by rememberSaveable { mutableStateOf(start.time) }; var date by rememberSaveable { mutableStateOf(start.date) }
  var days by rememberSaveable { mutableStateOf(ArrayList(start.days)) }; var wrong by remember { mutableStateOf<Phrase?>(null) }; var busy by remember { mutableStateOf(false) }
  val go = {
    val input = start.copy(title = title, prompt = prompt, time = time, repeat = repeat, days = days, date = date).tidy(); wrong = client.planProblem(input)
    if (wrong == null && !busy) { busy = true; store.scope.launch { tried { client.savePlan(input) }.onSuccess { close() }.onFailure { wrong = (it as Fail.Failed).phrase }; busy = false } }
  }
  SheetFrame(if (x.id == null) t("plan.newTitle", "project" to name) else t("plan.editTitle"), close, { Foot(close, t("common.save"), r.plan && !busy, run = go) }) {
    if (r.online && r.work && !r.plan) Note(t("plan.needsUpdate", "name" to r.pc))
    Field(prompt, { prompt = it; wrong = null }, t("plan.prompt"), hint = t("plan.promptHint"), lines = 4, keys = TEXT)
    Field(title, { title = it.take(100); wrong = null }, t("plan.title"), placeholder = t("plan.titleHint"), keys = TEXT)
    Column(Modifier.selectableGroup()) { Text(t("plan.repeat"), Modifier.padding(bottom = 4.dp), style = Type.button); for ((k, l) in REPEATS) RadioRow(t(l), repeat == k, { repeat = k; wrong = null }) }
    if (repeat == Repeat.WEEKLY) Days(days) { days = it; wrong = null }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
      FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        // Am PC kann noch gestern sein. Ob der Zeitpunkt vorbei ist, sagt er selbst.
        if (repeat == Repeat.ONCE) { val zone = ZoneId.systemDefault(); val today = LocalDate.now(); val at = (dateOf(date) ?: today.plusDays(1)).atTime(12, 0).atZone(zone).toInstant().toEpochMilli()
          DayButton(t("plan.date"), at, { !it.isBefore(today.minusDays(1)) }) { date = Instant.ofEpochMilli(it).atZone(zone).toLocalDate().toString(); wrong = null }
        }
        TimeButton(t("plan.time"), time) { time = it; wrong = null }
      }
      Text(t("plan.timeThere", "name" to r.pc), color = c.ink2, style = Type.small)
    }
    wrong?.let { Text(t(it), Modifier.semantics { liveRegion = LiveRegionMode.Assertive }, c.red) }
    Text(t("plan.how"), color = c.ink2, style = Type.second)
  }
}

/** Die ganze Woche in einer Zeile, wo der Platz für den Finger reicht, sonst in zwei gleichmäßigen */
@Composable
private fun Days(on: List<Int>, set: (ArrayList<Int>) -> Unit) = Column {
  val c = LocalColors.current; val res = LocalResources.current; val big = bigText
  Text(t("plan.days"), Modifier.padding(bottom = 6.dp), style = Type.button)
  BoxWithConstraints {
    val gap = 4.dp; val columns = if (!big && maxWidth >= 48.dp * 7 + gap * 6) 7 else 4
    Column(Modifier.widthIn(max = 72.dp * columns), Arrangement.spacedBy(gap)) {
      for (line in (1..7).chunked(columns)) Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
        for (d in line) { val yes = d in on; val name = res.dayName(d)
          Box(Modifier.weight(1f).heightIn(min = 48.dp).clip(RoundedCornerShape(7.dp)).background(if (yes) c.green else c.table3).toggleable(yes, role = Role.Checkbox) { set(ArrayList(if (yes) on - d else (on + d).sorted())) }.semantics { contentDescription = name }, Alignment.Center) { Text(res.dayName(d, short = true), color = if (yes) c.onGreen else c.ink, style = Type.button, softWrap = false) }
        }
        repeat(columns - line.size) { Spacer(Modifier.weight(1f)) }
      }
    }
  }
}
