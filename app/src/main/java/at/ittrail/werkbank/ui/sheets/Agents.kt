package at.ittrail.werkbank.ui.sheets

import android.content.ActivityNotFoundException
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import at.ittrail.werkbank.kern.Asset
import at.ittrail.werkbank.kern.Folders as Listing
import at.ittrail.werkbank.kern.Part
import at.ittrail.werkbank.kern.Project
import at.ittrail.werkbank.kern.Session
import at.ittrail.werkbank.state.LocalNav
import at.ittrail.werkbank.state.LocalStore
import at.ittrail.werkbank.state.Place
import at.ittrail.werkbank.state.Sheet
import at.ittrail.werkbank.state.attach
import at.ittrail.werkbank.state.bare
import at.ittrail.werkbank.state.bring
import at.ittrail.werkbank.state.bringHere
import at.ittrail.werkbank.state.contactText
import at.ittrail.werkbank.state.forget
import at.ittrail.werkbank.state.giveTo
import at.ittrail.werkbank.state.launchHere
import at.ittrail.werkbank.state.live
import at.ittrail.werkbank.state.newAgent
import at.ittrail.werkbank.state.onTheWay
import at.ittrail.werkbank.state.peerOf
import at.ittrail.werkbank.state.phrase
import at.ittrail.werkbank.state.put
import at.ittrail.werkbank.state.quote
import at.ittrail.werkbank.state.rights
import at.ittrail.werkbank.state.tried
import at.ittrail.werkbank.text.LocalNow
import at.ittrail.werkbank.text.age
import at.ittrail.werkbank.text.leaf
import at.ittrail.werkbank.text.state
import at.ittrail.werkbank.text.t
import at.ittrail.werkbank.text.tells
import at.ittrail.werkbank.ui.LocalColors
import at.ittrail.werkbank.ui.Type
import at.ittrail.werkbank.ui.parts.Button
import at.ittrail.werkbank.ui.parts.ClaudeMark
import at.ittrail.werkbank.ui.parts.Ellipsis
import at.ittrail.werkbank.ui.parts.Field
import at.ittrail.werkbank.ui.parts.Heading
import at.ittrail.werkbank.ui.parts.Icon
import at.ittrail.werkbank.ui.parts.IconButton
import at.ittrail.werkbank.ui.parts.Note
import at.ittrail.werkbank.ui.parts.RadioRow
import at.ittrail.werkbank.ui.parts.SheetFrame
import at.ittrail.werkbank.ui.parts.Text
import at.ittrail.werkbank.ui.parts.TextButton
import at.ittrail.werkbank.ui.parts.Token
import at.ittrail.werkbank.ui.parts.folds
import at.ittrail.werkbank.ui.parts.markOf
import at.ittrail.werkbank.ui.parts.titleLines
import at.ittrail.werkbank.ui.screens.FileRow
import java.io.File
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

/** Zeile in einer Auswahl */
@Composable
fun Pick(spoken: String, pick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, lead: @Composable () -> Unit, content: @Composable () -> Unit) = Row(
  modifier.fillMaxWidth().heightIn(min = 54.dp).clip(RoundedCornerShape(7.dp)).clickable(enabled, role = Role.Button, onClick = pick).semantics { contentDescription = spoken }.padding(horizontal = 8.dp, vertical = 7.dp), Arrangement.spacedBy(13.dp), Alignment.CenterVertically,
) { lead(); Column(Modifier.weight(1f)) { content() } }

/** Projekt wählen: das gewählte steht als Zeile da, angetippt klappt die Liste auf. */
@Composable
fun ProjectField(list: List<Project>, id: String, pick: (String) -> Unit) {
  val c = LocalColors.current; val peers = live(Part.PEERS) { peers() }; val names = remember(peers) { peers.associate { it.id to it.name } }; var open by rememberSaveable { mutableStateOf(id.isEmpty()) }; var q by rememberSaveable { mutableStateOf("") }; val p = list.find { it.id == id }
  Column {
    Text(t("common.project"), Modifier.padding(bottom = 6.dp), style = Type.button)
    Row(Modifier.fillMaxWidth().border(1.dp, c.line2, RoundedCornerShape(7.dp)).clip(RoundedCornerShape(7.dp)).clickable(onClickLabel = t("app.pickProject"), role = Role.DropdownList) { open = !open }.heightIn(min = 54.dp).padding(horizontal = 12.dp, vertical = 7.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
      if (p == null) Text(t("app.pickProject"), Modifier.weight(1f), c.ink2) else { Token(p, 34.dp); Column(Modifier.weight(1f)) { Text(p.name, style = Type.strong); names[p.peer]?.let { Text(it, color = c.ink2, style = Type.small) } } }
      Icon(if (open) "up" else "down", size = 16.dp, tint = c.ink2)
    }
    if (open) {
      if (list.size > 8) Field(q, { q = it }, t("dialogs.moveSearch"), Modifier.padding(top = 8.dp), placeholder = t("dialogs.moveSearch"), showLabel = false)
      val hits = remember(list, q) { list.filter { it.name.contains(q.trim(), true) }.sortedByDescending { it.lastActivity }.take(30) }
      Column(Modifier.heightIn(max = 300.dp).verticalScroll(rememberScrollState()).padding(top = 6.dp)) { for (x in hits) Pick(x.name, { pick(x.id); open = false; q = "" }, lead = { Token(x, 32.dp) }) { Ellipsis(x.name, style = Type.strong); names[x.peer]?.let { Ellipsis(it, color = c.ink2, style = Type.small) } } }
    }
  }
}

@Composable
fun NewAgent(x: Sheet.NewAgent, close: () -> Unit) {
  val store = LocalStore.current; val nav = LocalNav.current; val c = LocalColors.current; val client = store.client ?: return
  val all = live(Part.SESSIONS) { projects() }; val peers = store.tick(Part.PEERS)
  // Ein mitgegebener Text kann Pfade nennen, und die gelten nur auf dem PC, von dem sie kommen
  val open = remember(all, peers) { all.filter { !it.hidden && client.rights(it.id).work && (x.prompt.isEmpty() || peerOf(it.id) == peerOf(x.projectId.orEmpty())) } }
  var pid by rememberSaveable { mutableStateOf(x.projectId?.takeIf { id -> open.any { it.id == id } } ?: open.maxByOrNull { it.lastActivity }?.id.orEmpty()) }; val p = open.find { it.id == pid }; val r = rights(pid.ifEmpty { x.projectId.orEmpty() })
  var cwd by rememberSaveable { mutableStateOf(x.cwd?.let(::bare).orEmpty()) }; var dirs by remember { mutableStateOf<List<String>>(emptyList()) }; var browse by rememberSaveable { mutableStateOf(false) }; var prompt by rememberSaveable { mutableStateOf(x.prompt) }; var busy by remember { mutableStateOf(false) }
  LaunchedEffect(pid) { if (pid.isEmpty()) return@LaunchedEffect; browse = false; dirs = tried { client.cwds(pid) }.getOrElse { emptyList() }; if (cwd.isEmpty() || (cwd !in dirs && pid != x.projectId)) cwd = dirs.firstOrNull() ?: bare(p?.root.orEmpty()) }
  val go = { if (!busy && cwd.isNotEmpty() && r.work) { busy = true; store.scope.launchHere { if (!store.newAgent(nav, pid, cwd, prompt.trim())) busy = false } } }
  SheetFrame(t("dialogs.newAgent"), close, { Foot(close, t("dialogs.start"), !busy && cwd.isNotEmpty() && r.work, "play", run = go) }) {
    if (open.isEmpty()) { Note(r.why?.let { t(it) } ?: t("android.noWork")); return@SheetFrame }
    Field(prompt, { prompt = it }, t("dialogs.firstTask"), hint = t("dialogs.firstTaskHint"), lines = 4, keys = KeyboardOptions(KeyboardCapitalization.Sentences))
    ProjectField(open, pid) { pid = it; cwd = "" }
    if (p != null) Column(Modifier.selectableGroup()) {
      Text(t("dialogs.agentFolder"), Modifier.padding(bottom = 6.dp), style = Type.button)
      if (browse) { Folders(project = pid, start = cwd) { cwd = it }; TextButton(t("dialogs.knownFolders"), { browse = false; if (cwd.isEmpty()) cwd = dirs.firstOrNull().orEmpty() }) }
      else { for (d in (dirs + listOf(cwd).filter { it.isNotEmpty() && it !in dirs }).take(9)) RadioRow(leaf(d), d == cwd, { cwd = d }, hint = folds(d)); Button(t("dialogs.otherFolder"), { browse = true }, Modifier.padding(top = 6.dp), icon = "folder") }
    }
    if (p != null) Text(t("dialogs.startsFar", "name" to r.pc), color = c.ink2, style = Type.small)
  }
}

/** Blättert durch die Ordner eines PCs. Der Ordner, in dem man gerade steht, ist der gewählte. */
@Composable
fun Folders(project: String? = null, peer: String? = null, start: String = "", choose: (String) -> Unit) {
  val client = LocalStore.current.client ?: return; val c = LocalColors.current; var want by rememberSaveable(project, peer) { mutableStateOf(start) }; var here by remember { mutableStateOf<Listing?>(null) }; var bad by remember { mutableStateOf(false) }
  LaunchedEffect(want, project, peer) { val x = tried { client.folders(project, peer, want) }.getOrNull(); val none = x == null || (x.dir.isEmpty() && x.dirs.isEmpty()); bad = none; if (!none) { here = x; choose(x.dir) } }
  val x = here
  Column(Modifier.fillMaxWidth().border(1.dp, c.line2, RoundedCornerShape(7.dp)).padding(6.dp)) {
    if (x != null) {
      Row(verticalAlignment = Alignment.CenterVertically) {
        IconButton("up", t("remote.folderUp"), { want = x.parent }, enabled = x.dir.isNotEmpty() && (project == null || x.parent.isNotEmpty())); Text(folds(x.dir).ifEmpty { t("remote.folderDrives") }, Modifier.weight(1f).padding(horizontal = 4.dp), style = Type.strong)
      }
      Column(Modifier.heightIn(max = 260.dp).verticalScroll(rememberScrollState())) { for (d in x.dirs) Pick(leaf(d), { want = d }, lead = { Icon("folder", size = 18.dp, tint = c.ink2) }) { Text(if (x.dir.isEmpty()) d else leaf(d)) } }
      if (x.dir.isNotEmpty() && x.dirs.isEmpty()) Text(t(if (project != null) "remote.folderLast" else "remote.folderNone"), Modifier.padding(10.dp), c.ink2, style = Type.second)
    } else if (!bad) Text(t("media.reading"), Modifier.padding(10.dp), c.ink2)
    if (bad) Text(t("remote.folderBad"), Modifier.padding(10.dp))
  }
}

/** Agents, in deren Eingabe etwas kommen kann: erst die des Projekts, dann die übrigen. Läuft eine Sitzung in einem fremden Terminal, fehlt sie. */
private class Agents(val own: List<Session>, val others: List<Session>, val far: Boolean)
@Composable
private fun agents(projectId: String?, samePc: Boolean, q: String): Agents {
  val client = checkNotNull(LocalStore.current.client); val names = live(Part.SESSIONS) { projects().associate { it.id to it.name } }
  return live(Part.SESSIONS, projectId, samePc, q) {
    val words = q.lowercase().split(' ').filter { it.isNotEmpty() }; val may = HashMap<String, Boolean>()
    val all = sessions().filter { s -> s.live?.here != false && may.getOrPut(s.projectId) { client.rights(s.projectId).work } && (!samePc || projectId == null || peerOf(s.id) == peerOf(projectId)) && words.all { "${s.title} ${names[s.projectId].orEmpty()}".lowercase().contains(it) } }.sortedByDescending { it.lastActivity }
    val (own, others) = all.partition { it.projectId == projectId }; val mine = own.take(if (q.isEmpty()) 12 else 30)
    Agents(mine, others.take(if (q.isEmpty()) maxOf(5, 12 - mine.size) else 30), projectId != null && all.any { peerOf(it.id) != peerOf(projectId) })
  }
}
@Composable
private fun AgentPick(s: Session, projects: Map<String, Project>, where: Boolean, enabled: Boolean, busy: Boolean, pick: () -> Unit) {
  val c = LocalColors.current; val res = LocalResources.current; val now = LocalNow.current; val p = projects[s.projectId]
  val sub = listOfNotNull(if (where) p?.name else null, if (busy) t("common.sending") else if (s.tells) res.state(s, now) else t("dialogs.parkedAge", "age" to res.age(s.lastActivity, now))).joinToString()
  Pick("${s.title}, $sub", pick, enabled = enabled, lead = { if (where) Token(p, 32.dp) else ClaudeMark(markOf(s), size = 20.dp) }) { Ellipsis(s.title, style = Type.strong, lines = titleLines); Ellipsis(sub, color = c.ink2, style = Type.small) }
}

/** Wählt den Agent, in dessen Eingabe der Hinweis kommt. Bei einem Asset steht der Pfad erst danach fest: Er muss auf dem PC des Agents gelten. */
@Composable
fun Give(x: Sheet.Give, close: () -> Unit) {
  val store = LocalStore.current; val nav = LocalNav.current; val c = LocalColors.current; var q by rememberSaveable { mutableStateOf("") }; var busy by remember { mutableStateOf("") }; val a = agents(x.projectId, x.samePc, q); val projects = live(Part.SESSIONS) { projects().associateBy { it.id } }; val r = rights(x.projectId)
  val pick: (Session) -> Unit = { s -> if (busy.isEmpty()) { busy = s.id; store.scope.launchHere { val v = if (x.asset == null) x.text else store.ask { assetPath(x.asset, s.id) }?.let(::quote); busy = ""; if (v != null && nav.sheet == x) store.giveTo(nav, s, v) } } }
  // Einen neuen Agent gibt es hier nur am selben PC: Der Pfad des Assets gilt dort schon
  val fresh = { store.client?.asset(x.asset.orEmpty()).let { a -> nav.sheet = Sheet.NewAgent(x.projectId, prompt = (if (a != null) quote(bare(a.path)) else x.text) + "\n\n") } }
  SheetFrame(t("dialogs.give"), close, scroll = false) {
    Column { Text(x.what, style = Type.strong); Text(t("dialogs.giveHint"), color = c.ink2, style = Type.second); if (x.asset != null && a.far) Text(t("dialogs.giveCopy"), color = c.ink2, style = Type.second) }
    Field(q, { q = it }, t("dialogs.giveSearch"), placeholder = t("dialogs.giveSearch"), showLabel = false)
    LazyColumn(Modifier.weight(1f, false).offset(x = (-8).dp)) {
      if (r.work && q.isEmpty()) item("new") { Pick(t("dialogs.newAgent"), fresh, enabled = busy.isEmpty(), lead = { Icon("plus", size = 20.dp, tint = c.green) }) { Text(t("dialogs.newAgent"), style = Type.strong) } }
      items(a.own, { it.id }) { AgentPick(it, projects, false, busy.isEmpty(), busy == it.id) { pick(it) } }
      if (a.others.isNotEmpty()) { item("others") { Heading(t("dialogs.giveOthers"), Modifier.padding(start = 8.dp, top = 14.dp, bottom = 4.dp), Type.sub, c.ink2) }; items(a.others, { it.id }) { AgentPick(it, projects, true, busy.isEmpty(), busy == it.id) { pick(it) } } }
      if (a.own.isEmpty() && a.others.isEmpty()) item("none") { Text(t("dialogs.giveNone"), Modifier.padding(8.dp), c.ink2) }
    }
  }
}

/** Aus einer anderen App geteilt: ins Projekt legen oder gleich einem Agent in die Eingabe */
@Composable
fun SharedIn(x: Sheet.Shared, close: () -> Unit) {
  val store = LocalStore.current; val nav = LocalNav.current; val c = LocalColors.current; val client = store.client ?: return; var q by rememberSaveable { mutableStateOf("") }; val a = agents(null, false, q); val projects = live(Part.SESSIONS) { projects() }; val byId = remember(projects) { projects.associateBy { it.id } }; val peers = store.tick(Part.PEERS)
  val homes = remember(projects, peers, q) { if (x.files.isEmpty()) emptyList() else projects.filter { !it.hidden && client.rights(it.id).work && it.name.contains(q.trim(), true) }.sortedByDescending { it.lastActivity }.take(if (q.isEmpty()) 6 else 20) }
  val toAgent: (Session) -> Unit = { s -> close(); if (x.text.isNotEmpty()) store.put(s, x.text); store.attach(s, x.files); nav.open(Place.OfSession(s.id)) }
  val toProject: (Project) -> Unit = { p -> close(); nav.open(Place.OfProject(p.id, at.ittrail.werkbank.state.Section.Assets)); store.scope.launchHere { val n = x.files.count { store.bring(p.id, it) != null }; if (n > 0) store.say(phrase("app.shareArrived", "n" to "$n")) } }
  SheetFrame(t("app.shareTitle"), close, scroll = false) {
    if (x.files.isEmpty() && x.text.isEmpty()) { Text(t("app.shareNothing")); return@SheetFrame }
    if (projects.isEmpty()) { Text(t("app.noProjects")); return@SheetFrame }
    Column { if (x.files.isNotEmpty()) Text(t("android.sharedFiles", "n" to x.files.size), color = c.ink2, style = Type.second); if (x.text.isNotEmpty()) Text(x.text.take(200), color = c.ink2, style = Type.second) }
    if (x.files.isNotEmpty() && x.text.isNotEmpty()) Text(t("android.sharedText"), color = c.ink2, style = Type.small)
    Field(q, { q = it }, t("dialogs.giveSearch"), placeholder = t("dialogs.giveSearch"), showLabel = false)
    LazyColumn(Modifier.weight(1f, false).offset(x = (-8).dp)) {
      if (homes.isNotEmpty()) { item("p") { Heading(t("app.shareProject"), Modifier.padding(start = 8.dp, top = 6.dp, bottom = 4.dp), Type.sub, c.ink2) }; items(homes, { "p" + it.id }) { p -> Pick(p.name, { toProject(p) }, lead = { Token(p, 32.dp) }) { Ellipsis(p.name, style = Type.strong) } } }
      if (a.others.isNotEmpty()) { item("a") { Heading(t("app.shareAgent"), Modifier.padding(start = 8.dp, top = 14.dp, bottom = 4.dp), Type.sub, c.ink2) }; items(a.others, { it.id }) { AgentPick(it, byId, true, true, false) { toAgent(it) } } }
      if (homes.isEmpty() && a.others.isEmpty()) item("none") { Text(t("dialogs.giveNone"), Modifier.padding(8.dp), c.ink2) }
    }
  }
}

/** Etwas mitgeben: vom Gerät oder aus dem Projekt. Alles landet in der Eingabe, abgeschickt wird erst von Hand. */
@Composable
fun Attach(id: String, close: () -> Unit) {
  val store = LocalStore.current; val nav = LocalNav.current; val ctx = LocalContext.current; val res = LocalResources.current; val c = LocalColors.current; val s = live(Part.SESSIONS, id) { session(id) } ?: return; val finds = store.tick(Part.FINDS)
  var shot by rememberSaveable { mutableStateOf<Uri?>(null) }; val done: (List<Uri>) -> Unit = { l -> if (l.isNotEmpty()) { close(); store.attach(s, l) } }
  // Fehlt dem Gerät die App dafür, sagt es der Satz
  val go: (() -> Unit) -> Unit = { try { it() } catch (_: ActivityNotFoundException) { shot?.let(store::forget); store.say(phrase("android.noAppFor"), true) } }
  val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok -> shot?.let { u -> if (ok) done(listOf(u)) else store.forget(u) } }; val photos = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(20), done); val files = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments(), done)
  val take = { val f = File(onTheWay(ctx), "${res.t("app.photoName")} ${LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH.mm.ss"))}.jpg"); shot = FileProvider.getUriForFile(ctx, "${ctx.packageName}.dateien", f); shot?.let { u -> go { camera.launch(u) } }; Unit }
  // Weil die App die Kamera für den QR-Code verlangt, braucht auch die Kamera-App hier diese Erlaubnis
  val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { if (it) take() else store.say(phrase("android.cameraDenied"), true) }
  val assets = remember(s.projectId, finds) { store.client?.assets(s.projectId).orEmpty().sortedByDescending(Asset::at) }; val meetings = remember(s.projectId, finds) { store.client?.meetings(s.projectId).orEmpty().sortedByDescending { it.at } }; val contacts = remember(s.projectId, finds) { store.client?.contacts(s.projectId).orEmpty() }
  // Einmal, auch bei zweimal Tippen: Der Pfad braucht am Netz einen Augenblick. Danach geht nur dieses Blatt zu, nicht eines, das inzwischen offen ist.
  var busy by remember { mutableStateOf(false) }; val put: (suspend () -> String?) -> Unit = { get -> if (!busy) { busy = true; store.scope.launchHere { val x = get(); busy = false; if (x != null && nav.sheet == Sheet.Attach(id)) { close(); store.put(s, x) } } } }; val r = rights(id); var more by rememberSaveable { mutableStateOf(false) }
  SheetFrame(t("app.attach"), close, scroll = false) {
    LazyColumn(Modifier.offset(x = (-8).dp)) {
      if (ctx.packageManager.hasSystemFeature(android.content.pm.PackageManager.FEATURE_CAMERA_ANY)) item("cam") { Pick(t("app.takePhoto"), { if (androidx.core.content.ContextCompat.checkSelfPermission(ctx, android.Manifest.permission.CAMERA) == android.content.pm.PackageManager.PERMISSION_GRANTED) take() else ask.launch(android.Manifest.permission.CAMERA) }, lead = { Icon("camera", size = 21.dp) }) { Text(t("app.takePhoto")) } }
      item("photos") { Pick(t("app.fromPhotos"), { go { photos.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo)) } }, lead = { Icon("assets", size = 21.dp) }) { Text(t("app.fromPhotos")) } }
      item("file") { Pick(t("app.file"), { go { files.launch(arrayOf("*/*")) } }, lead = { Icon("doc", size = 21.dp) }) { Text(t("app.file")) } }
      if (assets.isNotEmpty()) { item("ah") { Heading(t("common.assets"), Modifier.padding(start = 8.dp, top = 16.dp, bottom = 2.dp), Type.sub, c.ink2) }; items(if (more) assets else assets.take(5), { it.id }) { a -> FileRow(a, r, Modifier.padding(horizontal = (0).dp)) { put { store.ask { assetPath(a.id, id) }?.let(::quote) } } }; if (!more && assets.size > 5) item("am") { TextButton(t("sidebar.showAll", "n" to assets.size), { more = true }) } }
      if (meetings.isNotEmpty()) { item("mh") { Heading(t("common.meetings"), Modifier.padding(start = 8.dp, top = 16.dp, bottom = 2.dp), Type.sub, c.ink2) }; items(meetings.take(8), { it.id }) { m -> Pick(m.name, { put { store.ask { meetingProtocol(m.id) }?.let { res.t("session.giveMeetingText", "file" to quote(it)) } } }, lead = { Icon("meetings", size = 20.dp, tint = c.ink2) }) { Ellipsis(m.name) } } }
      if (contacts.isNotEmpty()) { item("ch") { Heading(t("common.contacts"), Modifier.padding(start = 8.dp, top = 16.dp, bottom = 2.dp), Type.sub, c.ink2) }; items(contacts, { it.id }) { x -> Pick(x.name, { put { contactText(res, x) } }, lead = { Icon("contacts", size = 20.dp, tint = c.ink2) }) { Ellipsis(x.name) } } }
    }
  }
}

@Composable
fun TakeOver(x: Sheet.TakeOver, close: () -> Unit) {
  val store = LocalStore.current; val nav = LocalNav.current; val res = LocalResources.current; val s = live(Part.SESSIONS, x.sessionId) { session(x.sessionId) } ?: return; val apps = live(Part.APPS, s.id) { appsOf(s.id) }
  SheetFrame(t("dialogs.takeOver"), close, { Foot(close, t("dialogs.takeOverGo"), true, "bring") { close(); if (x.prompt != null) store.drafts.gone(s.id, x.prompt.trim()); nav.open(Place.OfSession(s.id)); store.bringHere(s.id, x.prompt) } }) {
    Text(t("dialogs.takeOverText", "title" to s.title)); Text(t("dialogs.takeOverWarn") + if (apps.isEmpty()) "" else " " + t("dialogs.takeOverApps", "apps" to apps.joinToString { res.t("common.appPort", "app" to it.title.ifEmpty { it.process }, "port" to it.port.toString()) }))
  }
}

@Composable
fun Move(id: String, close: () -> Unit) {
  val store = LocalStore.current; val s = live(Part.SESSIONS, id) { session(id) } ?: return; var q by rememberSaveable { mutableStateOf("") }; val all = live(Part.SESSIONS) { projects() }
  val list = remember(all, q) { all.filter { it.id != s.projectId && peerOf(it.id) == peerOf(id) && it.name.contains(q.trim(), true) }.sortedByDescending { it.lastActivity }.take(40) }
  SheetFrame(t("dialogs.move"), close, scroll = false) {
    Text(t("dialogs.moveText", "title" to s.title)); Field(q, { q = it }, t("dialogs.moveSearch"), placeholder = t("dialogs.moveSearch"), showLabel = false)
    LazyColumn(Modifier.weight(1f, false).offset(x = (-8).dp)) { items(list, { it.id }) { p -> Pick(p.name, { close(); store.act { moveSession(id, p.id) } }, lead = { Token(p, 32.dp) }) { Ellipsis(p.name, style = Type.strong) } } }
  }
}
