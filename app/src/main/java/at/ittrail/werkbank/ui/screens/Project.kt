package at.ittrail.werkbank.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.unit.dp
import at.ittrail.werkbank.kern.Author
import at.ittrail.werkbank.kern.Contact
import at.ittrail.werkbank.kern.Meeting
import at.ittrail.werkbank.kern.Part
import at.ittrail.werkbank.kern.Project
import at.ittrail.werkbank.kern.Rights
import at.ittrail.werkbank.kern.RunningApp
import at.ittrail.werkbank.kern.Script
import at.ittrail.werkbank.kern.Site
import at.ittrail.werkbank.kern.TermInfo
import at.ittrail.werkbank.kern.TermKind
import at.ittrail.werkbank.kern.WebLink
import at.ittrail.werkbank.state.LocalNav
import at.ittrail.werkbank.state.LocalStore
import at.ittrail.werkbank.state.Place
import at.ittrail.werkbank.state.Section
import at.ittrail.werkbank.state.Sheet
import at.ittrail.werkbank.state.bare
import at.ittrail.werkbank.state.contactText
import at.ittrail.werkbank.state.give
import at.ittrail.werkbank.state.live
import at.ittrail.werkbank.state.phrase
import at.ittrail.werkbank.state.removed
import at.ittrail.werkbank.state.rights
import at.ittrail.werkbank.state.shell
import at.ittrail.werkbank.text.LocalNow
import at.ittrail.werkbank.text.age
import at.ittrail.werkbank.text.clock
import at.ittrail.werkbank.text.dateTime
import at.ittrail.werkbank.text.host
import at.ittrail.werkbank.text.t
import at.ittrail.werkbank.ui.Entry
import at.ittrail.werkbank.ui.LocalColors
import at.ittrail.werkbank.ui.SessionRow
import at.ittrail.werkbank.ui.Type
import at.ittrail.werkbank.ui.openLink
import at.ittrail.werkbank.ui.openOutside
import at.ittrail.werkbank.ui.parts.Act
import at.ittrail.werkbank.ui.parts.Button
import at.ittrail.werkbank.ui.parts.Divider
import at.ittrail.werkbank.ui.parts.Ellipsis
import at.ittrail.werkbank.ui.parts.Empty
import at.ittrail.werkbank.ui.parts.Field
import at.ittrail.werkbank.ui.parts.HeadText
import at.ittrail.werkbank.ui.parts.Heading
import at.ittrail.werkbank.ui.parts.Icon
import at.ittrail.werkbank.ui.parts.IconButton
import at.ittrail.werkbank.ui.parts.Kind
import at.ittrail.werkbank.ui.parts.LocalWide
import at.ittrail.werkbank.ui.parts.Menu
import at.ittrail.werkbank.ui.parts.Page
import at.ittrail.werkbank.ui.parts.Text
import at.ittrail.werkbank.ui.parts.TextButton
import at.ittrail.werkbank.ui.parts.Token
import at.ittrail.werkbank.ui.parts.bigText
import at.ittrail.werkbank.ui.parts.clean
import at.ittrail.werkbank.ui.parts.folds
import at.ittrail.werkbank.ui.parts.pageInsets
import at.ittrail.werkbank.ui.parts.roomWide
import at.ittrail.werkbank.ui.parts.short
import at.ittrail.werkbank.ui.parts.titleLines
import at.ittrail.werkbank.ui.parts.topList
import at.ittrail.werkbank.ui.parts.wraps
import at.ittrail.werkbank.ui.projectActs

/** Ein Projekt: alle Bereiche untereinander, leere am Ende und leiser. Ein Bereich lässt sich für sich öffnen, dann steht alles darin. */
@Composable
fun ProjectScreen(place: Place.OfProject) {
  val store = LocalStore.current; val nav = LocalNav.current; val res = LocalResources.current; val c = LocalColors.current; val wide = LocalWide.current
  val p = live(Part.SESSIONS, place.id) { project(place.id) }; val r = rights(place.id); val peers = live(Part.PEERS) { peers() }
  if (p == null) { Page(t("common.project")) { if (r.pc.isEmpty()) Empty(t("project.gone"), t("project.goneText")) else if (r.online) Empty(t("android.projectAway", "name" to r.pc), t("remote.errRefused")) else Missing(r, t("project.farAway"), t("project.farAwayText", "name" to r.pc)) }; return }
  var menu by remember { mutableStateOf(false) }; val pc = peers.find { it.id == p.peer }?.name.orEmpty(); val one = place.section
  // Quer am Handy steht der Knopf im Kopf, unten nähme er der Liste den Platz
  val hire = r.work && (one == null || one == Section.Agents)
  Page(null, lead = { Token(p, if (one == null) 44.dp else 34.dp) }, head = {
    HeadText(p.name, if (one != null) t(one.key) else listOf(pc, folds(bare(p.root))).filter { it.isNotEmpty() }.joinToString(), style = Type.title)
  }, actions = { if (hire && short) IconButton("plus", t("project.newAgent"), { nav.sheet = Sheet.NewAgent(p.id) }); Box { IconButton("dots", t("common.moreAbout", "name" to p.name), { menu = true }); Menu(menu, { menu = false }, remember(p, r, res, wide) { projectActs(store, nav, res, p, r, wide).filter { it == null || it.label != res.t("menus.openProject") } }) } }) {
    BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
      val columns = if (bigText) ((roomWide - 32.dp) / 260.dp).toInt().coerceIn(1, 4) else ((roomWide - 32.dp) / 168.dp).toInt().coerceIn(2, 8)
      if (one != null) Whole(p, r, one, columns) else Overview(p, r, columns)
    }
    if (hire && !short) Box(Modifier.fillMaxWidth().background(c.table2)) { Divider(); Box(Modifier.windowInsetsPadding(pageInsets).padding(horizontal = 14.dp, vertical = 9.dp)) { Button(t("project.newAgent"), { nav.sheet = Sheet.NewAgent(p.id) }, Modifier.then(if (wide) Modifier else Modifier.fillMaxWidth()), Kind.Main, "plus") } }
    else if (!r.work) Closed(r)
  }
}

@Composable
private fun Overview(p: Project, r: Rights, columns: Int) {
  val store = LocalStore.current; val finds = store.tick(Part.FINDS); val apps = store.tick(Part.APPS); val timed = store.tick(Part.PLANS)
  val counts = live(Part.SESSIONS, finds, apps, timed, p.id) { counts(p.id) }; val board = live(Part.SESSIONS, p.id) { board(p.id, 6u) }; val assets = live(Part.FINDS, p.id) { assets(p.id).sortedByDescending { it.at } }; val running = live(Part.APPS, p.id) { apps(p.id) }; val scripts = live(Part.APPS, p.id) { scripts(p.id) }
  val sites = live(Part.FINDS, p.id) { sites(p.id) }; val links = live(Part.FINDS, p.id) { links(p.id).sortedWith(compareByDescending<WebLink> { it.pinned }.thenByDescending { it.at }) }; val contacts = live(Part.FINDS, p.id) { contacts(p.id) }; val meetings = live(Part.FINDS, p.id) { meetings(p.id).sortedByDescending { it.at } }
  val plans = live(Part.PLANS, p.id) { plans(p.id) }; val shells = shells(p.id)
  val filled = Section.entries.filter { counts.of(it) > 0 || (it == Section.Apps && scripts.isNotEmpty()) || it == Section.Agents }; val bare = Section.entries - filled.toSet()
  LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
    for (s in filled) {
      val all = counts.of(s)
      fun head(shown: Int) = item("h-$s", "head") { AreaHead(s, p, r, all, shown) }
      when (s) {
        Section.Agents -> { val top = (board.needs + board.working + board.rest).take(6); head(top.size); items(shells, { "t-${it.id}" }) { ShellRow(it, r) }; if (top.isEmpty()) item("noagent") { Text(t("project.agentsEmptyText"), Modifier.padding(horizontal = 16.dp, vertical = 6.dp), LocalColors.current.ink2) }; items(top, { it.id }, { "row" }) { SessionRow(it, p, Modifier.animateItem(), token = false) } }
        Section.Assets -> { val pictures = assets.filter { it.visual }.take(maxOf(2, columns)); val rest = assets.filter { !it.visual }.take(if (pictures.isEmpty()) 5 else 3); head(pictures.size + rest.size); assetGrid(pictures, columns, r, "o"); items(rest, { it.id }, { "file" }) { FileRow(it, r) } }
        Section.Apps -> { head(running.size); items(running, { it.id }) { AppRow(it, r) }; scripts(scripts, r, 3) }
        Section.Sites -> { head(minOf(4, sites.size)); items(sites.take(4), { it.id }) { SiteRow(it, r) } }
        Section.Links -> { head(minOf(4, links.size)); items(links.take(4), { it.id }) { LinkRow(it, r) } }
        Section.Contacts -> { head(contacts.size); items(contacts, { it.id }) { ContactRow(it, r) } }
        Section.Meetings -> { head(minOf(4, meetings.size)); items(meetings.take(4), { it.id }) { MeetingRow(it, r) } }
        Section.Plans -> { head(minOf(4, plans.size)); items(plans.take(4), { it.id }) { PlanRow(it, r) } }
      }
    }
    if (bare.isNotEmpty()) item("bare") { Column(Modifier.padding(top = 26.dp)) { Divider(Modifier.padding(horizontal = 16.dp)); for (s in bare) Bare(s, p, r) } }
  }
}

private val EMPTY = mapOf(Section.Agents to "agents", Section.Assets to "assets", Section.Apps to "apps", Section.Sites to "sites", Section.Links to "links", Section.Contacts to "contacts", Section.Meetings to "meetings")
@Composable
private fun emptyWords(s: Section, r: Rights): String = if (s != Section.Plans) t("project.${EMPTY[s]}Empty") else if (r.tooOldForPlans) t("plan.needsUpdate", "name" to r.pc) else t("plan.empty")
/** Leerer Bereich: eine leise Zeile, die beim Antippen sagt, wie etwas hineinkommt */
@Composable
private fun Bare(s: Section, p: Project, r: Rights) {
  val nav = LocalNav.current; val c = LocalColors.current; val words = emptyWords(s, r)
  Entry(words, { nav.open(Place.OfProject(p.id, s)) }) { Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(horizontal = 16.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) { Icon(s.icon, size = 17.dp, tint = c.ink2); Text(words, Modifier.weight(1f), c.ink2, style = Type.second); if (if (s == Section.Plans) r.plan else r.work && adds(s)) Icon("plus", size = 15.dp, tint = c.ink2) } }
}
private fun adds(s: Section) = s == Section.Links || s == Section.Contacts || s == Section.Sites || s == Section.Assets

@Composable
private fun AreaHead(s: Section, p: Project, r: Rights, all: Int, shown: Int) {
  val nav = LocalNav.current; val big = bigText; val more = @Composable { if (all > shown) TextButton(t("sidebar.showAll", "n" to all), { nav.open(Place.OfProject(p.id, s)) }, flush = big) }
  Column(Modifier.fillMaxWidth().padding(start = 16.dp, end = 6.dp, top = 14.dp)) {
    Row(Modifier.fillMaxWidth().heightIn(min = 38.dp), Arrangement.spacedBy(9.dp), Alignment.CenterVertically) { Heading(t(s.key), Modifier.weight(1f)); if (!big) more(); if (if (s == Section.Plans) r.plan else r.work) AddButton(s, p) }
    if (big) more()
  }
}
@Composable
private fun AddButton(s: Section, p: Project) {
  val nav = LocalNav.current; val add = pickFiles(p.id)
  when (s) {
    Section.Assets -> IconButton("plus", t("project.assetsAdd"), add)
    Section.Sites -> IconButton("plus", t("project.siteAdd"), { nav.sheet = Sheet.EditSite(p.id) })
    Section.Links -> IconButton("plus", t("project.linkAdd"), { nav.sheet = Sheet.EditLink(p.id) })
    Section.Contacts -> IconButton("plus", t("dialogs.contactNew"), { nav.sheet = Sheet.EditContact(p.id) })
    Section.Plans -> IconButton("plus", t("plan.add"), { nav.sheet = Sheet.EditPlan(p.id) })
    else -> {}
  }
}

/** Ein Bereich für sich, mit allem, was darin liegt */
@Composable
private fun Whole(p: Project, r: Rights, s: Section, columns: Int) {
  val nav = LocalNav.current; val now = LocalNow.current; var q by rememberSaveable(s) { mutableStateOf("") }; var by by rememberSaveable(s) { mutableStateOf(0) }; val add = pickFiles(p.id)
  val board = if (s == Section.Agents) live(Part.SESSIONS, p.id) { board(p.id, 5000u) } else null
  val assets = if (s == Section.Assets) live(Part.FINDS, p.id) { assets(p.id).sortedByDescending { it.at } } else emptyList(); val links = if (s == Section.Links) live(Part.FINDS, p.id) { links(p.id).sortedByDescending { it.at } } else emptyList()
  val picked = remember(assets, q, by) { assets.filter { a -> (by == 0 || a.by == if (by == 1) Author.YOU else Author.CLAUDE) && a.name.contains(q.trim(), true) } }; val hits = remember(links, q) { links.filter { "${it.title} ${it.url}".contains(q.trim(), true) } }
  val shells = if (s == Section.Agents) shells(p.id) else emptyList()
  val apps = live(Part.APPS, p.id) { apps(p.id) }; val scripts = live(Part.APPS, p.id) { scripts(p.id) }; val sites = live(Part.FINDS, p.id) { sites(p.id) }; val contacts = live(Part.FINDS, p.id) { contacts(p.id) }; val meetings = live(Part.FINDS, p.id) { meetings(p.id).sortedByDescending { it.at } }; val plans = live(Part.PLANS, p.id) { plans(p.id) }
  LazyColumn(Modifier.fillMaxSize(), topList(board, shells, apps, sites, contacts, meetings, plans), contentPadding = PaddingValues(top = 6.dp, bottom = 24.dp)) {
    when (s) {
      Section.Agents -> {
        val b = board ?: return@LazyColumn
        items(shells, { "t-${it.id}" }) { ShellRow(it, r) }
        if (b.needs.isEmpty() && b.working.isEmpty() && b.rest.isEmpty() && shells.isEmpty()) none(s) { }
        if (b.needs.isNotEmpty()) { item("n") { SectionHead(t("common.needsYou")) }; items(b.needs, { it.id }) { SessionRow(it, p, token = false) } }
        if (b.working.isNotEmpty()) { item("w") { SectionHead(t("home.working")) }; items(b.working, { it.id }) { SessionRow(it, p, token = false) } }
        byDay(b.rest, now, mapOf(p.id to p), token = false)
      }
      Section.Assets -> if (assets.isEmpty()) none(s) { if (r.work) Button(t("project.assetsAdd"), add, icon = "plus") } else {
        item("filter") { AssetFilter(q, { q = it }, by, { by = it }, if (r.work) add else null) }
        val pictures = picked.filter { it.visual }; val files = picked.filter { !it.visual }
        if (pictures.isNotEmpty()) { item("ph") { SectionHead(t("project.images")) }; assetGrid(pictures, columns, r, "w") }
        if (files.isNotEmpty()) { item("fh") { SectionHead(t("project.documents")) }; items(files, { it.id }, { "file" }) { FileRow(it, r) } }
        if (picked.isEmpty()) item("no") { Text(t("project.assetsNoMatch"), Modifier.padding(16.dp), LocalColors.current.ink2) }
      }
      Section.Apps -> { if (apps.isEmpty()) none(s) { }; items(apps, { it.id }) { AppRow(it, r) }; scripts(scripts, r, 200) }
      Section.Sites -> { if (sites.isEmpty()) none(s) { if (r.work) Button(t("project.siteAdd"), { nav.sheet = Sheet.EditSite(p.id) }, icon = "plus") }; items(sites, { it.id }) { SiteRow(it, r) } }
      Section.Links -> if (links.isEmpty()) none(s) { if (r.work) Button(t("project.linkAdd"), { nav.sheet = Sheet.EditLink(p.id) }, icon = "plus") } else {
        item("q") { Row(Modifier.padding(start = 16.dp, end = 8.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) { Field(q, { q = it }, t("project.linksSearch"), Modifier.weight(1f), placeholder = t("project.linksSearch"), showLabel = false); if (r.work) IconButton("plus", t("project.linkAdd"), { nav.sheet = Sheet.EditLink(p.id) }) } }
        val (pin, rest) = hits.partition { it.pinned }
        if (pin.isNotEmpty()) { item("pin") { SectionHead(t("project.linksPinned")) }; items(pin, { it.id }) { LinkRow(it, r) } }
        if (rest.isNotEmpty()) { item("rest") { SectionHead(t("project.linksFound")) }; items(rest, { it.id }) { LinkRow(it, r) } }
        if (hits.isEmpty()) item("no") { Text(t("project.linksNoMatch"), Modifier.padding(16.dp), LocalColors.current.ink2) }
      }
      Section.Contacts -> { if (contacts.isEmpty()) none(s) { if (r.work) Button(t("dialogs.contactNew"), { nav.sheet = Sheet.EditContact(p.id) }, icon = "plus") }; items(contacts, { it.id }) { ContactRow(it, r) } }
      Section.Meetings -> { if (meetings.isEmpty()) none(s) { }; items(meetings, { it.id }) { MeetingRow(it, r) } }
      Section.Plans -> if (plans.isEmpty()) item("none") { if (r.tooOldForPlans) Empty(t("plan.needsUpdate", "name" to r.pc), t("plan.needsUpdateText")) else Empty(t("plan.empty"), t("plan.emptyText")) { if (r.plan) Button(t("plan.add"), { nav.sheet = Sheet.EditPlan(p.id) }, icon = "plus") } } else {
        items(plans, { it.id }) { PlanRow(it, r) }; if (r.plan) item("add") { Button(t("plan.add"), { nav.sheet = Sheet.EditPlan(p.id) }, Modifier.padding(16.dp), icon = "plus") }
      }
    }
  }
}
private fun LazyListScope.none(s: Section, action: @Composable () -> Unit) = item("none") {
  val key = EMPTY.getValue(s); Empty(t("project.${key}Empty"), t(when (s) { Section.Assets -> "app.assetsEmptyText"; Section.Meetings -> "app.meetingsEmptyText"; else -> "project.${key}EmptyText" }), action = action)
}

/* ---------------------------------------------------------------- Zeilen */

@Composable
private fun Line(icon: String, title: String, sub: String, open: () -> Unit, acts: List<Act?>, spoken: String = "$title, $sub", lines: Int = if (wraps) 8 else 1, trail: (@Composable () -> Unit)? = null) {
  val c = LocalColors.current
  Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
    Entry(spoken, open, Modifier.weight(1f), acts) {
      Row(Modifier.fillMaxWidth().heightIn(min = 58.dp).padding(start = 16.dp, end = if (trail == null) 16.dp else 4.dp, top = 8.dp, bottom = 8.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) { Icon(icon, size = 20.dp, tint = c.ink2); Column(Modifier.weight(1f)) { Ellipsis(title, style = Type.strong, lines = titleLines); if (sub.isNotEmpty()) Ellipsis(sub, style = Type.second, color = c.ink2, lines = lines) } }
    }
    trail?.invoke()
  }
}

/** Offene Eingabezeilen auf diesem PC. Sie laufen weiter, wenn man sie verlässt; hier findet man zurück und beendet sie. */
@Composable
fun shells(projectId: String): List<TermInfo> = live(Part.TERMS, LocalStore.current.tick(Part.PEERS), projectId) { terms(projectId).filter { it.kind == TermKind.SHELL } }
@Composable
private fun ShellRow(x: TermInfo, r: Rights) {
  val store = LocalStore.current; val nav = LocalNav.current; val res = LocalResources.current; val wide = LocalWide.current; val go = { side: Boolean -> nav.open(Place.Shell(x.projectId, x.id, x.name), side) }
  Line("terminal", x.name, t("app.shell"), { go(false) }, listOfNotNull(if (wide) Act(res.t("menus.openBeside"), "split") { go(true) } else null, if (r.work) Act(res.t("app.shellClose"), "stop") { store.act { closeTerm(x.id) } } else null))
}
@Composable
private fun AppRow(a: RunningApp, r: Rights) {
  val store = LocalStore.current; val nav = LocalNav.current; val res = LocalResources.current; val wide = LocalWide.current; val s = a.sessionId?.let { id -> live(Part.SESSIONS, id) { session(id) } }
  val go = { side: Boolean -> if (r.work) nav.open(Place.Web(a.projectId, a.url, a.title.ifEmpty { a.process }), side) else store.say(phrase("project.farApps")) }
  val by = if (a.sessionId == null) a.process else if (s != null) t("project.appBySession", "process" to a.process, "title" to s.title) else t("project.appBySomeSession", "process" to a.process)
  Line("apps", a.title.ifEmpty { a.process }, "${a.port}, $by", { go(false) }, clean(if (wide && r.work) Act(res.t("project.openBeside"), "split") { go(true) } else null, s?.let { Act(res.t("app.toSession"), "agents") { nav.open(Place.OfSession(it.id)) } }, Act(res.t("project.giveAgentMenu"), "give") { nav.sheet = Sheet.Give(a.projectId, a.title.ifEmpty { a.url }, a.url, samePc = true) }, Act(res.t("project.copyAddress"), "copy") { store.copy(a.url) }))
}
private fun LazyListScope.scripts(list: List<Script>, r: Rights, most: Int) {
  if (list.isEmpty() || !r.work) return
  item("scripts") { Heading(t("project.scripts"), Modifier.padding(start = 16.dp, top = 14.dp, bottom = 2.dp), Type.sub, LocalColors.current.ink2) }
  items(list.take(most), { "s-${it.dir}-${it.name}" }) { x -> val store = LocalStore.current; val nav = LocalNav.current; Line("play", x.command, folds(x.dir), { store.shell(nav, x.projectId, x.dir, x.command) }, emptyList(), t("sidebar.run", "command" to x.command)) }
}
@Composable
private fun SiteRow(s: Site, r: Rights) {
  val store = LocalStore.current; val nav = LocalNav.current; val res = LocalResources.current; val ctx = LocalContext.current; val password = { store.act { store.copy(sitePassword(s.id), secret = true) }; Unit }
  val more = s.domains.size - 1
  val sub = listOfNotNull(host(s.url), if (more > 0) t("project.siteMoreDomains", "n" to more) else null, if (s.isProtected) t("project.passwordProtected") else null).joinToString()
  Line("sitebin", s.name, sub, { openOutside(store, ctx, s.url) }, clean(
    if (s.hasPassword && r.online) Act(res.t("project.passwordCopy"), "lock") { password() } else null, Act(res.t("project.copyAddress"), "copy") { store.copy(s.url) }, Act(res.t("project.giveAgentMenu"), "give") { nav.sheet = Sheet.Give(s.projectId, s.name, res.t("project.siteGive", "name" to s.name, "url" to s.url)) },
    if (s.editUrl.isNotEmpty()) Act(res.t("project.siteEdit"), "external") { openOutside(store, ctx, s.editUrl) } else null, Unit,
    if (r.work) Act(res.t("project.siteChange"), "pen") { nav.sheet = Sheet.EditSite(s.projectId, s.id) } else null, if (r.work) Act(res.t("project.siteRemove"), "trash") { store.removed(s.id, phrase("project.siteRemoved", "name" to s.name)) { removeSite(s.id) } } else null,
  ), trail = if (s.hasPassword && r.online) ({ IconButton("lock", t("sidebar.copyPassword", "name" to s.name), { password() }) }) else null)
}
@Composable
private fun LinkRow(l: WebLink, r: Rights) {
  val store = LocalStore.current; val nav = LocalNav.current; val res = LocalResources.current; val ctx = LocalContext.current; val now = LocalNow.current; val pin = { store.act { pinLink(l.id, !l.pinned) }; Unit }
  Line("links", l.title.ifEmpty { host(l.url) }, listOf(if (l.title.isEmpty()) l.url.substringAfter("://") else host(l.url), res.age(l.at, now)).filter { it.isNotEmpty() }.joinToString(), { openLink(store, nav, ctx, l.projectId, l.url, l.title.ifEmpty { host(l.url) }) }, clean(
    if (r.work) Act(res.t(if (l.pinned) "project.linkUnpin" else "project.linkPin"), "star") { pin() } else null, Act(res.t("project.copyAddress"), "copy") { store.copy(l.url) }, Act(res.t("project.giveAgentMenu"), "give") { nav.sheet = Sheet.Give(l.projectId, l.title.ifEmpty { l.url }, l.url) }, l.sessionId?.let { s -> Act(res.t("project.linkSession"), "agents") { nav.open(Place.OfSession(s)) } }, Unit,
    if (r.work) Act(res.t("project.edit"), "pen") { nav.sheet = Sheet.EditLink(l.projectId, l.id) } else null, if (r.work) Act(res.t("project.remove"), "trash") { store.removed(l.id, phrase("project.linkRemoved")) { removeLink(l.id) } } else null,
  ), trail = if (r.work) ({ IconButton("star", t(if (l.pinned) "project.linkUnpin" else "project.linkPin"), pin, tint = if (l.pinned) LocalColors.current.ink else LocalColors.current.ink2, fill = l.pinned) }) else null)
}

/** Antippen klappt auf, was man mit dem Menschen tun kann */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ContactRow(x: Contact, r: Rights) {
  val store = LocalStore.current; val nav = LocalNav.current; val res = LocalResources.current; val ctx = LocalContext.current; val c = LocalColors.current; var open by rememberSaveable(x.id) { mutableStateOf(false) }
  Column(Modifier.then(if (open) Modifier.background(c.table2) else Modifier)) {
    Line("contacts", x.name, listOf(x.role, x.company).filter { it.isNotBlank() }.joinToString(), { open = !open }, clean(
      Act(res.t("project.giveAgentMenu"), "give") { nav.sheet = Sheet.Give(x.projectId, x.name, contactText(res, x)) }, if (x.email.isNotBlank()) Act(res.t("project.copyEmail"), "copy") { store.copy(x.email) } else null, Unit,
      if (r.work) Act(res.t("project.edit"), "pen") { nav.sheet = Sheet.EditContact(x.projectId, x.id) } else null, if (r.work) Act(res.t("project.remove"), "trash") { store.removed(x.id, phrase("project.contactRemoved", "name" to x.name)) { removeContact(x.id) } } else null,
    ))
    if (open) Column(Modifier.padding(start = 50.dp, end = 16.dp, bottom = 14.dp), Arrangement.spacedBy(4.dp)) {
      for (v in listOf(x.phone, x.email, x.note)) if (v.isNotBlank()) androidx.compose.foundation.text.selection.SelectionContainer { Text(v, color = c.ink2) }
      FlowRow(Modifier.padding(top = 6.dp), Arrangement.spacedBy(8.dp)) {
        if (x.phone.isNotBlank()) Button(t("app.call"), { openOutside(store, ctx, "tel:" + x.phone.filter { it.isDigit() || it == '+' }) })
        if (x.email.isNotBlank()) Button(t("app.write"), { openOutside(store, ctx, "mailto:" + android.net.Uri.encode(x.email, "@")) })
        if (r.work) Button(t("project.edit"), { nav.sheet = Sheet.EditContact(x.projectId, x.id) }, kind = Kind.Quiet)
      }
    }
  }
}
@Composable
private fun MeetingRow(m: Meeting, r: Rights) {
  val store = LocalStore.current; val nav = LocalNav.current; val res = LocalResources.current; val wide = LocalWide.current
  val sub = listOfNotNull(res.dateTime(m.at).ifEmpty { null }, if (m.audio.isEmpty() && m.videos.isEmpty()) t("project.noSound") else clock(m.durationS), if (m.videos.isNotEmpty()) t("project.videos", "n" to m.videos.size) else null, if (m.shots.isNotEmpty()) t("project.screenshots", "n" to m.shots.size) else null, if (m.hasText) t("project.withTranscript") else null).joinToString()
  Line("meetings", m.name, sub, { nav.open(Place.OfMeeting(m.id)) }, clean(
    if (wide) Act(res.t("project.openBeside"), "split") { nav.open(Place.OfMeeting(m.id), side = true) } else null, if (r.work) Act(res.t("project.giveAgentMenu"), "give") { store.give(nav, m) } else null,
    if (r.work) Act(res.t("media.rename"), "pen") { nav.sheet = Sheet.RenameMeeting(m.id) } else null, Unit, if (r.work) Act(res.t("media.toBin"), "trash", danger = true) { nav.sheet = Sheet.BinMeeting(m.id) } else null,
  ), lines = titleLines)
}
