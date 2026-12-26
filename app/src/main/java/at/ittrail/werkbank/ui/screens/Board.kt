package at.ittrail.werkbank.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import at.ittrail.werkbank.kern.Part
import at.ittrail.werkbank.kern.PeerStatus
import at.ittrail.werkbank.kern.Project
import at.ittrail.werkbank.kern.Session
import at.ittrail.werkbank.state.LocalNav
import at.ittrail.werkbank.state.LocalStore
import at.ittrail.werkbank.state.Place
import at.ittrail.werkbank.state.Tally
import at.ittrail.werkbank.state.live
import at.ittrail.werkbank.state.rights
import at.ittrail.werkbank.text.DayGroup
import at.ittrail.werkbank.text.LocalNow
import at.ittrail.werkbank.text.dayGroup
import at.ittrail.werkbank.text.since
import at.ittrail.werkbank.text.t
import at.ittrail.werkbank.ui.Entry
import at.ittrail.werkbank.ui.LocalColors
import at.ittrail.werkbank.ui.NeedHead
import at.ittrail.werkbank.ui.NeedRow
import at.ittrail.werkbank.ui.SessionRow
import at.ittrail.werkbank.ui.Type
import at.ittrail.werkbank.ui.parts.Button
import at.ittrail.werkbank.ui.parts.Ellipsis
import at.ittrail.werkbank.ui.parts.Empty
import at.ittrail.werkbank.ui.parts.Heading
import at.ittrail.werkbank.ui.parts.Icon
import at.ittrail.werkbank.ui.parts.Kind
import at.ittrail.werkbank.ui.parts.LinkMark
import at.ittrail.werkbank.ui.parts.LocalWide
import at.ittrail.werkbank.ui.parts.Note
import at.ittrail.werkbank.ui.parts.OnLacquer
import at.ittrail.werkbank.ui.parts.Page
import at.ittrail.werkbank.ui.parts.Text
import at.ittrail.werkbank.ui.parts.TextButton
import at.ittrail.werkbank.ui.parts.Token
import at.ittrail.werkbank.ui.parts.Wire
import at.ittrail.werkbank.ui.parts.bigText
import at.ittrail.werkbank.ui.parts.faded
import at.ittrail.werkbank.ui.parts.lacquer
import at.ittrail.werkbank.ui.parts.pegboard
import at.ittrail.werkbank.ui.parts.roomHigh
import at.ittrail.werkbank.ui.parts.short
import at.ittrail.werkbank.ui.parts.sign
import at.ittrail.werkbank.ui.parts.topList
import at.ittrail.werkbank.ui.parts.wraps
import at.ittrail.werkbank.ui.projectActs
import kotlinx.coroutines.delay

private const val STEP = 60

/** Die Tafel: oben hängen die Projektmarken wie am Werkzeugbrett, darunter alle Sitzungen nach Dringlichkeit. */
@Composable
fun BoardScreen() {
  val store = LocalStore.current; val nav = LocalNav.current; val wide = LocalWide.current
  val big = bigText
  var pick by rememberSaveable { mutableStateOf<String?>(null) }; var limit by rememberSaveable { mutableIntStateOf(STEP) }
  val projects = live(Part.SESSIONS) { projects() }; val byId = remember(projects) { projects.associateBy { it.id } }
  // Ein Projekt, das inzwischen fort ist, filtert nichts mehr
  val only = pick?.takeIf { it in byId }
  val b = live(Part.SESSIONS, only, limit) { board(only, limit.toUInt()) }
  val pegs = remember(projects, store.tallies) { pegs(projects, store.tallies) }
  // Mit großer Schrift am quer gehaltenen Handy füllte das Brett den ganzen Schirm. Dann steht zuerst da, wer wartet.
  val first = short && big && only == null
  val list = topList(b, pegs, first)
  val end by remember { derivedStateOf { list.layoutInfo.run { (visibleItemsInfo.lastOrNull()?.index ?: 0) >= totalItemsCount - 12 } } }
  LaunchedEffect(end, b.more) { if (end && b.more > 0u) limit += STEP * 2 }
  Page(t("common.board"), actions = { if (!big) Connect(); HeadLink() }) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
      val flat = roomHigh < 440.dp; val now = LocalNow.current
      Column(Modifier.fillMaxSize()) {
        val strip = @Composable { PegStrip(pegs, only) { pick = if (only == it) null else it; limit = STEP } }
        if (!flat && pegs.isNotEmpty()) strip()
        val needs: LazyListScope.() -> Unit = { if (b.needs.isNotEmpty() && !wide) item("needs", "needs") { Needs(b.needs, byId) } }
        LazyColumn(Modifier.fillMaxSize(), list, PaddingValues(bottom = 20.dp)) {
          if (first) needs()
          item("top") { Column { if (flat && pegs.isNotEmpty()) strip(); if (big) OnLacquer { Box(Modifier.fillMaxWidth().lacquer().padding(horizontal = 6.dp)) { Connect() } }; Away(); if (only == null) LimitLine() } }
          if (only != null) item("filter") { Filter(byId.getValue(only)) { pick = null } }
          if (!first) needs()
          if (b.working.isNotEmpty()) { item("working", "head") { SectionHead(t("home.working")) }; items(b.working, { it.id }, { "row" }) { SessionRow(it, byId[it.projectId], Modifier.animateItem()) } }
          if (b.rest.isNotEmpty()) { if (b.needs.isNotEmpty() || b.working.isNotEmpty()) item("rest", "head") { SectionHead(t("home.rest")) }; byDay(b.rest, now, byId) }
          if (b.needs.isEmpty() && b.working.isEmpty() && b.rest.isEmpty()) item("none") { Nothing(only) }
        }
      }
    }
  }
}

fun LazyListScope.byDay(list: List<Session>, now: Long, projects: Map<String, Project>, token: Boolean = true) {
  var last: DayGroup? = null
  for (s in list) {
    val g = dayGroup(s.lastActivity, now)
    if (g != last) { last = g; item("day-$g", "day") { Heading(t(g.key), Modifier.padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 4.dp), Type.sub, LocalColors.current.ink2) } }
    item(s.id, "row") { SessionRow(s, projects[s.projectId], Modifier.animateItem(), token) }
  }
}
@Composable fun SectionHead(text: String, modifier: Modifier = Modifier) = Heading(text, modifier.padding(start = 16.dp, end = 16.dp, top = 22.dp, bottom = 6.dp), Type.head)

private const val DAY = 86_400_000L
/** Was auf der Wand hängt: Angeheftetes, Laufendes und die letzten zwei Wochen; Wartendes ganz vorn */
fun pegs(all: List<Project>, tallies: Map<String, Tally>): List<Pair<Project, Tally>> = all.filter { !it.hidden }.map { it to (tallies[it.id] ?: Tally(0, 0, 0)) }
  .recent({ it.first.peer }) { (p, n) -> p.pinned || n.live > 0 || n.needs > 0 || System.currentTimeMillis() - p.lastActivity < 14 * DAY }.first
  .sortedWith(compareByDescending<Pair<Project, Tally>> { it.second.needs > 0 }.thenByDescending { it.first.pinned }.thenByDescending { it.first.lastActivity }).take(40)

@Composable
private fun PegStrip(pegs: List<Pair<Project, Tally>>, only: String?, pick: (String) -> Unit) {
  val store = LocalStore.current; val nav = LocalNav.current; val res = LocalResources.current; val c = LocalColors.current; val wide = LocalWide.current; val lines = if (wraps) 2 else 1
  // So breit wie der Name, damit man ihn ganz liest; erst ein sehr langer endet
  val most = 160.dp * LocalDensity.current.fontScale.coerceIn(1f, 1.25f)
  LazyRow(Modifier.fillMaxWidth().pegboard(), contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
    items(pegs, { it.first.id }) { (p, n) ->
      val on = only == p.id; val r = rights(p.id); val acts = remember(p, r, res, wide) { projectActs(store, nav, res, p, r, wide) }
      Entry(listOf(if (p.offline) "${p.name}, ${t("app.offline")}" else t(if (n.live > 0) "home.pegRunning" else "home.pegIdle", "project" to p.name, "n" to n.live), if (n.needs > 0) t("sidebar.needsTip", "n" to n.needs) else "").filter { it.isNotEmpty() }.joinToString(), { pick(p.id) }, Modifier.animateItem().clip(RoundedCornerShape(8.dp)), acts, on) {
        Column(Modifier.widthIn(76.dp, most).then(if (on) Modifier.background(c.onLacquer) else Modifier).padding(horizontal = 3.dp, vertical = 7.dp), Arrangement.spacedBy(6.dp), Alignment.CenterHorizontally) {
          Token(p, 48.dp, Modifier.faded(n.live == 0 && n.needs == 0 && !on, .72f), hung = true)
          val plate = if (n.needs > 0) c.sign else if (on) c.onLacquer else c.lacquerLow
          Text(p.name, Modifier.background(plate, RoundedCornerShape(4.dp)).padding(horizontal = 6.dp, vertical = 2.dp), if (n.needs > 0) c.onSign else if (on) c.lacquerLow else c.onLacquer, style = Type.peg, maxLines = lines, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
        }
      }
    }
  }
}

/** Das gelbe Schild: alles, was auf den Menschen wartet */
@Composable
private fun Needs(list: List<Session>, projects: Map<String, Project>) = Column(Modifier.padding(start = 12.dp, end = 12.dp, top = 14.dp).sign().padding(start = 4.dp, end = 4.dp, top = 4.dp, bottom = 7.dp)) {
  NeedHead(list.size)
  for (s in list) androidx.compose.runtime.key(s.id) { NeedRow(s, projects[s.projectId]) }
}

/** Der Stand ist immer der jetzige. Ist er es nicht, steht hier, seit wann. */
@Composable
private fun Away() {
  val nav = LocalNav.current; val peers = live(Part.PEERS) { peers() }; val now = LocalNow.current; val res = LocalResources.current
  // Kurze Abrisse heilen von selbst, davon muss niemand lesen
  val gone = remember(peers) { peers.filter { it.status == PeerStatus.OFFLINE || it.status == PeerStatus.CONNECTING }.map { it.id }.toSet() }; var late by remember { mutableStateOf(emptySet<String>()) }
  LaunchedEffect(gone) { late = late intersect gone; delay(8_000); late = gone }
  Column(Modifier.padding(horizontal = 12.dp)) {
    val all = peers.mapNotNull { p ->
      when { p.status == PeerStatus.REMOVED -> t("remote.statusRemoved", "name" to p.name); p.status == PeerStatus.VERSIONS -> t("app.awayVersions", "name" to p.name)
        // Läuft der mitgelieferte Zugangscode ab, hilft auch eine neue Fassung der App. Das sagt nur der Satz des Kerns.
        p.proxyLocked -> p.proxyError?.takeIf { it.key == "remote.relayCodeExpired" }?.let { t(it) } ?: t("app.awayCode", "name" to p.name)
        // Was sich nicht von selbst gibt, sagt der Satz des Kerns, etwa ein abgelaufenes Zertifikat. „Nicht erreichbar“ schickte den Menschen zum falschen Fehler
        p.status == PeerStatus.OFFLINE && p.proxyError?.key?.let { it != "remote.relayUnreachable" && it != "remote.relayBusy" } == true -> t(p.proxyError!!)
        p.lastSeen > 0 && p.id in gone && (p.id in late || p.status == PeerStatus.OFFLINE && now - p.lastSeen > 20_000) -> t("app.awaySince", "name" to p.name, "when" to res.since(p.lastSeen, now)); else -> null }
    }.distinct()
    // Ab dreien verdrängte die Liste, worum es auf der Tafel geht
    for (said in if (all.size > 2) listOf(t("app.awayMany", "n" to all.size)) else all) Note(said, Modifier.padding(top = 10.dp), { LinkMark(Wire.Off) }, { TextButton(t("android.look"), { nav.open(Place.Connections) }) })
  }
}

@Composable
private fun Filter(p: Project, clear: () -> Unit) {
  val nav = LocalNav.current
  Column(Modifier.padding(start = 16.dp, end = 10.dp, top = 12.dp)) {
    Text(t("home.only", "project" to p.name), style = Type.strong)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) { TextButton(t("menus.openProject"), { nav.open(Place.OfProject(p.id)) }); TextButton(t("home.showAll"), clear) }
  }
}

@Composable
private fun Nothing(only: String?) {
  val nav = LocalNav.current; val away = live(Part.PEERS) { peers() }.none { it.status == PeerStatus.CONNECTED }; val may = only != null && rights(only).work
  Empty(t("app.nothingHere"), t(if (away) "android.boardEmptyAway" else "app.nothingHereText"), Modifier.padding(top = 12.dp)) { if (may) Button(t("project.newAgent"), { nav.sheet = at.ittrail.werkbank.state.Sheet.NewAgent(only) }, kind = Kind.Main, icon = "plus") }
}

/** Der Desktop nennt diesen Knopf beim Namen, wenn er seinen QR-Code zeigt. Darum steht er hier mit Schrift und nicht erst unter Verbindungen. */
@Composable
fun Connect() {
  val store = LocalStore.current; val nav = LocalNav.current
  Row(Modifier.clip(RoundedCornerShape(7.dp)).clickable(role = Role.Button) { connect(store, nav) }.heightIn(min = 48.dp).padding(horizontal = 10.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) { Icon("scan", size = 19.dp); Text(t("app.connect"), style = Type.button) }
}

/** Am Tablet steht das Zeichen schon in der Leiste, solange sie offen ist */
@Composable fun HeadLink() { if (!LocalWide.current || !LocalNav.current.bar) LinkButton() }

/** Zeichen für die Verbindungen: zwei Schilder, dazwischen die Leitung. Wie am Desktop ist sie ganz, sobald ein PC verbunden ist; welcher fehlt, sagt die Tafel. */
@Composable
fun LinkButton() {
  val nav = LocalNav.current; val peers = live(Part.PEERS) { peers() }; val on = peers.count { it.status == PeerStatus.CONNECTED }
  val wire = if (on > 0) Wire.On else if (peers.any { it.status == PeerStatus.CONNECTING }) Wire.Dial else Wire.Off
  val label = "${t("remote.title")}, ${t("remote.headCount", "n" to peers.size, "on" to on)}"
  Box(Modifier.size(48.dp).clip(RoundedCornerShape(8.dp)).clickable(role = Role.Button) { nav.open(Place.Connections) }.semantics { contentDescription = label }, Alignment.Center) { LinkMark(wire, size = 24.dp) }
}
