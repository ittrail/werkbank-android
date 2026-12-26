package at.ittrail.werkbank.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import at.ittrail.werkbank.kern.Counts
import at.ittrail.werkbank.kern.Part
import at.ittrail.werkbank.kern.Project
import at.ittrail.werkbank.kern.Session
import at.ittrail.werkbank.state.LocalNav
import at.ittrail.werkbank.state.LocalStore
import at.ittrail.werkbank.state.Place
import at.ittrail.werkbank.state.Section
import at.ittrail.werkbank.state.Sheet
import at.ittrail.werkbank.state.live
import at.ittrail.werkbank.state.rights
import at.ittrail.werkbank.text.LocalNow
import at.ittrail.werkbank.text.age
import at.ittrail.werkbank.text.spokenAge
import at.ittrail.werkbank.text.state
import at.ittrail.werkbank.text.t
import at.ittrail.werkbank.ui.Cargo
import at.ittrail.werkbank.ui.Entry
import at.ittrail.werkbank.ui.LocalColors
import at.ittrail.werkbank.ui.NeedHead
import at.ittrail.werkbank.ui.NeedRow
import at.ittrail.werkbank.ui.Type
import at.ittrail.werkbank.ui.parts.ClaudeMark
import at.ittrail.werkbank.ui.parts.Ellipsis
import at.ittrail.werkbank.ui.parts.Heading
import at.ittrail.werkbank.ui.parts.Icon
import at.ittrail.werkbank.ui.parts.IconButton
import at.ittrail.werkbank.ui.parts.OnLacquer
import at.ittrail.werkbank.ui.parts.Text
import at.ittrail.werkbank.ui.parts.TextButton
import at.ittrail.werkbank.ui.parts.Token
import at.ittrail.werkbank.ui.parts.bigText
import at.ittrail.werkbank.ui.parts.faded
import at.ittrail.werkbank.ui.parts.lacquer
import at.ittrail.werkbank.ui.parts.markOf
import at.ittrail.werkbank.ui.parts.raised
import at.ittrail.werkbank.ui.parts.sign
import at.ittrail.werkbank.ui.parts.sunk
import at.ittrail.werkbank.ui.parts.topList
import at.ittrail.werkbank.ui.parts.wraps
import at.ittrail.werkbank.ui.projectActs
import at.ittrail.werkbank.ui.sessionActs

/** Wie viel in einem Bereich liegt */
fun Counts.of(s: Section): Int = when (s) { Section.Agents -> sessions; Section.Assets -> assets; Section.Apps -> apps; Section.Sites -> sites; Section.Links -> links; Section.Contacts -> contacts; Section.Meetings -> meetings; Section.Plans -> plans }.toInt()

/** Die Leiste aus Lack, wie am Desktop: Springen, Braucht dich, Projektbaum. */
@Composable
fun Sidebar(modifier: Modifier = Modifier) = OnLacquer {
  val store = LocalStore.current; val nav = LocalNav.current; val c = LocalColors.current; var openIds by rememberSaveable { mutableStateOf(emptyList<String>()) }; var oldOpen by rememberSaveable { mutableStateOf(false) }
  val projects = live(Part.SESSIONS) { projects() }; val byId = remember(projects) { projects.associateBy { it.id } }; val needs = live(Part.SESSIONS) { needsYou() }
  val s = remember(projects, store.tallies, store.prefs.onlyRunning) { shelf(projects, store.tallies, store.prefs.onlyRunning) }; val create = canCreateOn(live(Part.PEERS) { peers() }).isNotEmpty()
  Column(modifier.padding(horizontal = 10.dp)) {
    Row(Modifier.heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically) {
      Heading("Werkbank", Modifier.weight(1f).padding(start = 8.dp), Type.title); IconButton("board", t("common.board"), { nav.open(Place.Board) }); LinkButton()
    }
    Row(Modifier.fillMaxWidth().sunk(c.lacquerLow, 8.dp).clip(RoundedCornerShape(8.dp)).clickable(role = Role.Button) { nav.palette = true }.heightIn(min = 48.dp).padding(horizontal = 13.dp), Arrangement.spacedBy(11.dp), Alignment.CenterVertically) { Icon("search", size = 18.dp, tint = c.onLacquer2); Text(t("sidebar.jumpTo"), color = c.onLacquer2) }
    LazyColumn(Modifier.weight(1f), topList(needs, s), contentPadding = PaddingValues(top = 12.dp, bottom = 12.dp + WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom).asPaddingValues().calculateBottomPadding())) {
      if (needs.isNotEmpty()) item("needs") {
        Column(Modifier.padding(bottom = 12.dp).sign().padding(start = 3.dp, end = 3.dp, top = 3.dp, bottom = 6.dp)) {
          NeedHead(needs.size, Type.sub); for (x in needs.take(6)) androidx.compose.runtime.key(x.id) { NeedRow(x, byId[x.projectId], tight = true) }
          if (needs.size > 6) TextButton(t("sidebar.moreOnBoard", "n" to needs.size - 6), { nav.open(Place.Board) }, Modifier.padding(start = 38.dp), c.onSign)
        }
      }
      item("head") {
        val big = bigText
        Row(Modifier.padding(start = 8.dp), verticalAlignment = Alignment.CenterVertically) { Heading(t("common.projects"), Modifier.weight(1f), Type.sub.copy(fontSize = Type.body.fontSize)); if (!big && projects.isNotEmpty()) OnlyRunning(); if (create) IconButton("plus", t("sidebar.newProject"), { nav.sheet = Sheet.NewProject }) }
        if (big && projects.isNotEmpty()) OnlyRunning(Modifier.padding(start = 4.dp))
      }
      tree(s.fresh, openIds) { id -> openIds = if (id in openIds) openIds - id else openIds + id }
      if (s.old.isNotEmpty()) { item("old") { Fold(t("sidebar.olderProjects", "n" to s.old.size), oldOpen) { oldOpen = !oldOpen } }; if (oldOpen) tree(s.old, openIds) { id -> openIds = if (id in openIds) openIds - id else openIds + id } }
      if (s.fresh.isEmpty() && s.old.isEmpty()) item("none") { Text(t(if (store.prefs.onlyRunning) "sidebar.noneRunning" else "android.projectsEmptyText"), Modifier.padding(8.dp), c.onLacquer2, style = Type.second) }
    }
  }
}

private fun LazyListScope.tree(list: List<Project>, open: List<String>, toggle: (String) -> Unit) {
  for (p in list) { item(p.id, "project") { Branch(p, p.id in open) { toggle(p.id) } }; if (p.id in open) item("in-${p.id}", "inside") { Inside(p) } }
}

@Composable
private fun Branch(p: Project, open: Boolean, toggle: () -> Unit) {
  val store = LocalStore.current; val nav = LocalNav.current; val res = LocalResources.current; val now = LocalNow.current; val c = LocalColors.current; val r = rights(p.id); val n = store.tallies[p.id]; val chosen = nav.top.let { it is Place.OfProject && it.id == p.id }
  val big = bigText; val age = if (n == null || n.live == 0) res.age(p.lastActivity, now) else null
  val acts = remember(p, r, res) { projectActs(store, nav, res, p, r, true) }; val fold = t(if (open) "sidebar.collapse" else "sidebar.expand", "name" to p.name)
  Row(Modifier.fillMaxWidth().then(if (chosen) Modifier.raised(c.lacquerHigh, c.dark) else Modifier), verticalAlignment = Alignment.CenterVertically) {
    Entry(spoken(p, n, "", now), { nav.open(Place.OfProject(p.id)) }, Modifier.weight(1f).clip(RoundedCornerShape(7.dp)), acts, chosen, Cargo(p.name, Place.OfProject(p.id))) {
      Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(start = 7.dp, top = if (wraps) 5.dp else 0.dp, bottom = if (wraps) 5.dp else 0.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
        // Bei großer Schrift steht die Zeit darunter, sonst bliebe dem Namen nur Platz für Silben
        Token(p, 28.dp, Modifier.faded(p.offline)); Column(Modifier.weight(1f)) { Ellipsis(p.name, Modifier, Type.sub.copy(fontSize = Type.body.fontSize), if (p.offline) c.onLacquer2 else c.onLacquer); if (big && age != null) Text(age, color = c.onLacquer2, style = Type.small) }; Badges(n, true)
        if (!big && age != null) Text(age, color = c.onLacquer2, style = Type.small)
      }
    }
    Box(Modifier.size(40.dp, 48.dp).clip(RoundedCornerShape(7.dp)).clickable(role = Role.Button, onClick = toggle).semantics { contentDescription = fold }, Alignment.Center) { Icon(if (open) "down" else "chevron", size = 14.dp, tint = c.onLacquer2) }
  }
}

/** Aufgeklappt: die jüngsten Agents und die übrigen Bereiche, soweit etwas darin liegt */
@Composable
private fun Inside(p: Project) {
  val nav = LocalNav.current; val c = LocalColors.current; val counts = live(Part.SESSIONS, LocalStore.current.tick(Part.FINDS), LocalStore.current.tick(Part.APPS), LocalStore.current.tick(Part.PLANS), p.id) { counts(p.id) }; val list = live(Part.SESSIONS, p.id) { board(p.id, 6u) }; val shells = shells(p.id)
  Column(Modifier.padding(start = 26.dp, bottom = 8.dp)) {
    val top = (list.needs + list.working + list.rest).sortedByDescending { it.lastActivity }.take(6)
    for (x in shells) androidx.compose.runtime.key(x.id) { Side("terminal", x.name, "") { nav.open(Place.Shell(p.id, x.id, x.name)) } }
    for (s in top) androidx.compose.runtime.key(s.id) { Twig(s, p) }
    if (counts.sessions.toInt() > top.size) Side(null, t("sidebar.showAll", "n" to counts.sessions.toInt()), "") { nav.open(Place.OfProject(p.id, Section.Agents)) }
    for (x in Section.entries.drop(1)) { val n = counts.of(x); if (n > 0) Side(x.icon, t(x.key), "$n") { nav.open(Place.OfProject(p.id, x)) } }
    if (top.isEmpty() && shells.isEmpty() && Section.entries.drop(1).all { counts.of(it) == 0 }) Text(t("project.agentsEmpty"), Modifier.padding(horizontal = 10.dp, vertical = 8.dp), c.onLacquer2, style = Type.second)
  }
}
@Composable
private fun Side(icon: String?, text: String, count: String, go: () -> Unit) {
  val c = LocalColors.current
  Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(6.dp)).clickable(role = Role.Button, onClick = go).heightIn(min = 48.dp).padding(horizontal = 9.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) { if (icon != null) Icon(icon, size = 16.dp, tint = c.onLacquer2); Text(text, Modifier.weight(1f), c.onLacquer2, style = Type.second); Text(count, color = c.onLacquer2, style = Type.num) }
}
@Composable
private fun Twig(s: Session, p: Project) {
  val store = LocalStore.current; val nav = LocalNav.current; val res = LocalResources.current; val now = LocalNow.current; val c = LocalColors.current; val r = rights(s.id); val on = nav.top == Place.OfSession(s.id)
  val big = bigText; val acts = remember(s, r, res) { sessionActs(store, nav, res, s, r, true) }; val ink = if (on) c.ink else c.onLacquer
  Entry(listOf(s.title, res.state(s, now, p), res.spokenAge(s.lastActivity, now)).filter { it.isNotEmpty() }.joinToString(), { nav.open(Place.OfSession(s.id)) }, Modifier.clip(RoundedCornerShape(6.dp)).then(if (on) Modifier.background(c.table) else Modifier), acts, on, cargo = Cargo(s.title, Place.OfSession(s.id))) {
    val age: @Composable () -> Unit = { Text(res.age(s.lastActivity, now), color = if (on) c.ink2 else c.onLacquer2, style = Type.small) }
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(horizontal = 9.dp, vertical = if (wraps) 5.dp else 0.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
      ClaudeMark(markOf(s), size = 17.dp, onLacquer = !on); Column(Modifier.weight(1f)) { Ellipsis(s.title, Modifier, Type.second, ink); if (big) age() }; if (!big) age()
    }
  }
}

/** Springen: liegt über der Arbeitsfläche, wie am Desktop mit Strg und Leertaste */
@Composable
fun Palette() {
  val nav = LocalNav.current; val c = LocalColors.current; var q by rememberSaveable { mutableStateOf("") }
  Dialog({ nav.palette = false }, DialogProperties(usePlatformDefaultWidth = false)) {
    Column(Modifier.padding(24.dp).size(640.dp, 560.dp).clip(RoundedCornerShape(10.dp)).background(c.table)) {
      OnLacquer { Row(Modifier.lacquer().padding(12.dp)) { SearchField(q, { q = it }, Modifier.weight(1f)) } }
      Results(q, Modifier.weight(1f))
    }
  }
}
