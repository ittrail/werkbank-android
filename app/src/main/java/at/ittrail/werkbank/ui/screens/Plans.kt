package at.ittrail.werkbank.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.semantics.collapse
import androidx.compose.ui.semantics.expand
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import at.ittrail.werkbank.kern.Part
import at.ittrail.werkbank.kern.Plan
import at.ittrail.werkbank.kern.PlanRun
import at.ittrail.werkbank.kern.Rights
import at.ittrail.werkbank.state.LocalNav
import at.ittrail.werkbank.state.LocalStore
import at.ittrail.werkbank.state.Place
import at.ittrail.werkbank.state.Sheet
import at.ittrail.werkbank.state.live
import at.ittrail.werkbank.state.phrase
import at.ittrail.werkbank.state.removed
import at.ittrail.werkbank.text.LocalNow
import at.ittrail.werkbank.text.coming
import at.ittrail.werkbank.text.outcome
import at.ittrail.werkbank.text.rhythm
import at.ittrail.werkbank.text.t
import at.ittrail.werkbank.ui.Entry
import at.ittrail.werkbank.ui.LocalColors
import at.ittrail.werkbank.ui.Type
import at.ittrail.werkbank.ui.parts.Act
import at.ittrail.werkbank.ui.parts.Beside
import at.ittrail.werkbank.ui.parts.Button
import at.ittrail.werkbank.ui.parts.Ellipsis
import at.ittrail.werkbank.ui.parts.Heading
import at.ittrail.werkbank.ui.parts.Icon
import at.ittrail.werkbank.ui.parts.Kind
import at.ittrail.werkbank.ui.parts.Text
import at.ittrail.werkbank.ui.parts.Toggle
import at.ittrail.werkbank.ui.parts.clean
import at.ittrail.werkbank.ui.parts.titleLines

/** Arbeiten dürfte man dort, nur kennt die Werkbank am PC noch keine Zeitpläne. Dann hilft auch kein Knopf. */
val Rights.tooOldForPlans get() = online && work && !plan

/** Ein Zeitplan mit seinem Schalter. Antippen klappt auf, was geschehen ist und was man tun kann. */
@Composable
fun PlanRow(p: Plan, r: Rights) {
  val store = LocalStore.current; val nav = LocalNav.current; val res = LocalResources.current; val now = LocalNow.current; val c = LocalColors.current; var open by rememberSaveable(p.id) { mutableStateOf(false) }
  val last = p.runs.firstOrNull(); val told = listOfNotNull(res.rhythm(p), res.coming(p, now)); val ran = last?.let { res.outcome(it) }
  val edit = { nav.sheet = Sheet.EditPlan(p.projectId, p.id) }; val drop = { store.removed(p.id, phrase("plan.removed", "title" to p.title)) { removePlan(p.id) }; Unit }; val turn = { on: Boolean -> store.act { setPlan(p.id, on) }; Unit }
  Column(if (open) Modifier.background(c.table2) else Modifier) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
      Entry((listOf(p.title) + told + listOfNotNull(ran)).joinToString(), { open = !open }, Modifier.weight(1f).semantics { if (open) collapse { open = false; true } else expand { open = true; true } }, if (!r.plan) emptyList() else clean(Act(res.t("plan.edit"), "pen") { edit() }, Act(res.t(if (p.on) "plan.turnOff" else "plan.turnOn"), "plans") { turn(!p.on) }, Unit, Act(res.t("plan.remove"), "trash") { drop() })) {
        Row(Modifier.fillMaxWidth().heightIn(min = 58.dp).padding(start = 16.dp, end = if (r.plan) 4.dp else 16.dp, top = 9.dp, bottom = 9.dp), Arrangement.spacedBy(14.dp)) {
          Icon("plans", Modifier.padding(top = 2.dp), size = 20.dp, tint = c.ink2)
          Column(Modifier.weight(1f)) {
            Ellipsis(p.title, style = Type.strong, color = if (p.on) c.ink else c.ink2, lines = titleLines); for (x in told) Text(x, color = c.ink2, style = Type.second)
            if (ran != null && !open) Text(ran, Modifier.padding(top = 2.dp), c.ink2, style = Type.small)
          }
        }
      }
      if (r.plan) Toggle(t("plan.active", "title" to p.title), p.on, turn)
    }
    if (open) Column(Modifier.padding(start = 50.dp, end = 16.dp, bottom = 14.dp), Arrangement.spacedBy(6.dp)) {
      Text(p.prompt)
      last?.let { Run(it) }
      if (p.runs.size > 1) { Heading(t("plan.before"), Modifier.padding(top = 6.dp), Type.sub, c.ink2); for (x in p.runs.drop(1)) Run(x) }
      if (r.plan) FlowRow(Modifier.padding(top = 6.dp), Arrangement.spacedBy(8.dp)) { Button(t("plan.edit"), edit, icon = "pen"); Button(t("plan.remove"), drop, kind = Kind.Quiet) }
    }
  }
}
/** Ein Lauf. Zur Sitzung führt er nur, solange es sie gibt. */
@Composable
private fun Run(x: PlanRun) {
  val nav = LocalNav.current; val c = LocalColors.current; val s = x.sessionId?.let { id -> live(Part.SESSIONS, id) { session(id) } }; val told = LocalResources.current.outcome(x); val why = x.why?.let { t(it) }
  val words = @Composable { m: Modifier -> Column(m) { Text(told, style = Type.second); if (why != null) Text(why, color = c.ink2, style = Type.second) } }
  if (s == null) words(Modifier.fillMaxWidth().padding(vertical = 4.dp)) else Entry(listOfNotNull(told, why, t("plan.openSession")).joinToString(), { nav.open(Place.OfSession(s.id)) }) {
    Beside(Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(vertical = 4.dp), act = { Text(t("plan.openSession"), color = c.green, style = Type.button) }) { words(it) }
  }
}
