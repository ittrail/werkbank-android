package at.ittrail.werkbank.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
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
import androidx.compose.ui.unit.dp
import at.ittrail.werkbank.kern.Level
import at.ittrail.werkbank.kern.Part
import at.ittrail.werkbank.kern.Peer
import at.ittrail.werkbank.kern.PeerStatus
import at.ittrail.werkbank.kern.Project
import at.ittrail.werkbank.kern.Shared
import at.ittrail.werkbank.state.LocalNav
import at.ittrail.werkbank.state.LocalStore
import at.ittrail.werkbank.state.Place
import at.ittrail.werkbank.state.Sheet
import at.ittrail.werkbank.state.Tally
import at.ittrail.werkbank.state.live
import at.ittrail.werkbank.state.pcName
import at.ittrail.werkbank.state.rights
import at.ittrail.werkbank.text.LocalNow
import at.ittrail.werkbank.text.age
import at.ittrail.werkbank.text.spokenAge
import at.ittrail.werkbank.text.t
import at.ittrail.werkbank.ui.Cargo
import at.ittrail.werkbank.ui.Entry
import at.ittrail.werkbank.ui.LocalColors
import at.ittrail.werkbank.ui.Type
import at.ittrail.werkbank.ui.parts.Ellipsis
import at.ittrail.werkbank.ui.parts.Empty
import at.ittrail.werkbank.ui.parts.Icon
import at.ittrail.werkbank.ui.parts.IconButton
import at.ittrail.werkbank.ui.parts.LocalWide
import at.ittrail.werkbank.ui.parts.OnLacquer
import at.ittrail.werkbank.ui.parts.Page
import at.ittrail.werkbank.ui.parts.Text
import at.ittrail.werkbank.ui.parts.Token
import at.ittrail.werkbank.ui.parts.bigText
import at.ittrail.werkbank.ui.parts.faded
import at.ittrail.werkbank.ui.parts.lacquer
import at.ittrail.werkbank.ui.parts.topList
import at.ittrail.werkbank.ui.projectActs

private const val DAY = 86_400_000L
/** Teilt in Neues und Altes. Ein PC, auf dem lange nichts lief, zählt mit allem zum Neuen: Sonst wäre von ihm nichts zu sehen, und wer ihn eben verbunden hat, glaubte, es habe nicht geklappt. */
fun <T> List<T>.recent(peer: (T) -> String, fresh: (T) -> Boolean): Pair<List<T>, List<T>> { val seen = filter(fresh).mapTo(HashSet(), peer); return partition { fresh(it) || peer(it) !in seen } }
class Shelf(val fresh: List<Project>, val old: List<Project>)
/** Angeheftetes zuerst, dann nach letzter Arbeit; was einen Monat ruht, steht zusammengeklappt am Ende. */
fun shelf(all: List<Project>, tallies: Map<String, Tally>, running: Boolean): Shelf {
  val list = all.filter { !it.hidden && (!running || (tallies[it.id]?.live ?: 0) > 0) }.sortedWith(compareByDescending<Project> { it.pinned }.thenByDescending { it.lastActivity })
  val (fresh, old) = list.recent({ it.peer }) { it.pinned || System.currentTimeMillis() - it.lastActivity < 30 * DAY || (tallies[it.id]?.live ?: 0) > 0 }
  return Shelf(fresh, old)
}
/** PCs, auf denen ich ein Projekt anlegen darf: Nur wer alle Projekte zeigt, zeigt auch ein neues */
fun canCreateOn(peers: List<Peer>): List<Peer> = peers.filter { it.status == PeerStatus.CONNECTED && it.granted?.level == Level.WORK && it.granted?.projects == Shared.ALL }

@Composable
fun ProjectsScreen() {
  val store = LocalStore.current; val nav = LocalNav.current; var oldOpen by rememberSaveable { mutableStateOf(false) }
  val projects = live(Part.SESSIONS) { projects() }; val s = remember(projects, store.tallies, store.prefs.onlyRunning) { shelf(projects, store.tallies, store.prefs.onlyRunning) }
  val create = canCreateOn(live(Part.PEERS) { peers() }).isNotEmpty()
  val big = bigText
  Page(t("common.projects"), actions = {
    if (!big && projects.isNotEmpty()) OnlyRunning()
    if (create) IconButton("plus", t("sidebar.newProject"), { nav.sheet = Sheet.NewProject })
    HeadLink()
  }) {
    LazyColumn(Modifier.fillMaxSize(), topList(s), contentPadding = PaddingValues(top = if (big) 0.dp else 8.dp, bottom = 20.dp)) {
      if (big && projects.isNotEmpty()) item("running") { OnLacquer { Box(Modifier.fillMaxWidth().lacquer().padding(horizontal = 12.dp)) { OnlyRunning() } } }
      items(s.fresh, { it.id }) { ProjectRow(it, store.tallies[it.id], Modifier.animateItem()) }
      if (s.old.isNotEmpty()) {
        item("old") { Fold(t("sidebar.olderProjects", "n" to s.old.size), oldOpen) { oldOpen = !oldOpen } }
        if (oldOpen) items(s.old, { it.id }) { ProjectRow(it, store.tallies[it.id], Modifier.animateItem()) }
      }
      if (s.fresh.isEmpty() && s.old.isEmpty()) item("none") { if (store.prefs.onlyRunning) Empty(t("sidebar.noneRunning"), null) else Empty(t("app.noProjects"), t("android.projectsEmptyText")) }
      if (projects.any { it.hidden }) item("hidden") { Fold(t("dialogs.hiddenProjects"), false) { nav.sheet = Sheet.Hidden } }
    }
  }
}

/** Schalter „Nur laufende“ auf Lack, wie über dem Projektbaum am Desktop */
@Composable
fun OnlyRunning(modifier: Modifier = Modifier) {
  val store = LocalStore.current; val c = LocalColors.current; val on = store.prefs.onlyRunning
  Box(modifier.defaultMinSize(minHeight = 48.dp).clip(RoundedCornerShape(6.dp)).toggleable(on, role = Role.Switch) { store.prefs.onlyRunning = it }.padding(horizontal = 4.dp), Alignment.Center) {
    Text(t("sidebar.onlyRunning"), Modifier.then(if (on) Modifier.background(c.onLacquer, RoundedCornerShape(5.dp)) else Modifier.border(1.dp, c.lacquerLine, RoundedCornerShape(5.dp))).padding(horizontal = 9.dp, vertical = 5.dp), if (on) c.lacquerLow else c.onLacquer, style = Type.second)
  }
}

@Composable
fun Fold(text: String, open: Boolean, modifier: Modifier = Modifier, toggle: () -> Unit) = Row(
  modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(role = Role.Button, onClick = toggle).padding(horizontal = 18.dp, vertical = 8.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
) { Icon(if (open) "down" else "chevron", size = 14.dp); Text(text, style = Type.second) }

@Composable
private fun ProjectRow(p: Project, n: Tally?, modifier: Modifier) {
  val store = LocalStore.current; val nav = LocalNav.current; val res = LocalResources.current; val now = LocalNow.current; val r = rights(p.id); val c = LocalColors.current; val wide = LocalWide.current
  val acts = remember(p, r, res, wide) { projectActs(store, nav, res, p, r, wide) }; val pc = pcName(p.id).orEmpty(); val quiet = n == null || n.live == 0; val big = bigText
  Entry(spoken(p, n, pc, now), { nav.open(Place.OfProject(p.id)) }, modifier, acts, cargo = Cargo(p.name, Place.OfProject(p.id))) {
    Row(Modifier.fillMaxWidth().heightIn(min = 60.dp).padding(horizontal = 16.dp, vertical = 8.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
      Token(p, 40.dp, Modifier.faded(p.offline))
      Column(Modifier.weight(1f)) { Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) { Ellipsis(p.name, Modifier.weight(1f, false), Type.head.copy(fontSize = Type.body.fontSize * 1.06f), if (p.offline) c.ink2 else c.ink); if (p.pinned) Icon("star", size = 13.dp, tint = c.ink2) }; if (pc.isNotEmpty()) Text(pc, color = c.ink2, style = Type.small); if (big && quiet) Text(res.age(p.lastActivity, now), color = c.ink2, style = Type.small) }
      Badges(n, false); if (quiet && !big) Text(res.age(p.lastActivity, now), color = c.ink2, style = Type.small)
    }
  }
}
@Composable
fun spoken(p: Project, n: Tally?, pc: String, now: Long): String {
  val res = LocalResources.current
  return listOf(p.name, pc, if ((n?.needs ?: 0) > 0) t("sidebar.needsTip", "n" to n!!.needs) else "", if ((n?.live ?: 0) > 0) t("sidebar.runningTip", "n" to n!!.live, "working" to n.busy) else res.spokenAge(p.lastActivity, now), if (p.offline) t("app.offline") else "").filter { it.isNotEmpty() }.joinToString()
}

/** Gelb: so viele warten. Daneben: so viele laufen. */
@Composable
fun Badges(n: Tally?, onLacquer: Boolean) {
  val c = LocalColors.current
  if (n != null && n.needs > 0) Badge("${n.needs}", c.sign, c.onSign)
  if (n != null && n.live > 0) Badge("${n.live}", if (onLacquer) c.lacquerLow else c.table3, if (n.busy > 0) (if (onLacquer) c.busyOnLacquer else c.green) else if (onLacquer) c.onLacquer else c.ink)
}
@Composable fun Badge(text: String, fill: androidx.compose.ui.graphics.Color, ink: androidx.compose.ui.graphics.Color) = Box(Modifier.defaultMinSize(22.dp, 22.dp).background(fill, RoundedCornerShape(5.dp)).padding(horizontal = 5.dp), Alignment.Center) { Text(text, color = ink, style = Type.num) }
