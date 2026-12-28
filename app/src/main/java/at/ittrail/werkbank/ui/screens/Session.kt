package at.ittrail.werkbank.ui.screens

import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.compose.ui.zIndex
import at.ittrail.werkbank.kern.Part
import at.ittrail.werkbank.kern.Project
import at.ittrail.werkbank.kern.Rights
import at.ittrail.werkbank.kern.Session
import at.ittrail.werkbank.kern.SessionState
import at.ittrail.werkbank.state.LocalNav
import at.ittrail.werkbank.state.LocalStore
import at.ittrail.werkbank.state.Place
import at.ittrail.werkbank.state.Sheet
import at.ittrail.werkbank.state.asking
import at.ittrail.werkbank.state.bring
import at.ittrail.werkbank.state.cut
import at.ittrail.werkbank.state.held
import at.ittrail.werkbank.state.launchHere
import at.ittrail.werkbank.state.live
import at.ittrail.werkbank.state.pcName
import at.ittrail.werkbank.state.put
import at.ittrail.werkbank.state.quote
import at.ittrail.werkbank.state.rights
import at.ittrail.werkbank.state.starts
import at.ittrail.werkbank.terminal.TerminalLook
import at.ittrail.werkbank.terminal.TerminalScreen
import at.ittrail.werkbank.terminal.TerminalState
import at.ittrail.werkbank.text.LocalNow
import at.ittrail.werkbank.text.state
import at.ittrail.werkbank.text.t
import at.ittrail.werkbank.text.tells
import at.ittrail.werkbank.ui.LocalColors
import at.ittrail.werkbank.ui.Type
import at.ittrail.werkbank.ui.openLink
import at.ittrail.werkbank.ui.parts.Beside
import at.ittrail.werkbank.ui.parts.Button
import at.ittrail.werkbank.ui.parts.ClaudeMark
import at.ittrail.werkbank.ui.parts.Ellipsis
import at.ittrail.werkbank.ui.parts.Empty
import at.ittrail.werkbank.ui.parts.HeadText
import at.ittrail.werkbank.ui.parts.Icon
import at.ittrail.werkbank.ui.parts.IconButton
import at.ittrail.werkbank.ui.parts.Kind
import at.ittrail.werkbank.ui.parts.LinkMark
import at.ittrail.werkbank.ui.parts.LocalFrame
import at.ittrail.werkbank.ui.parts.LocalWide
import at.ittrail.werkbank.ui.parts.Mark
import at.ittrail.werkbank.ui.parts.Menu
import at.ittrail.werkbank.ui.parts.Page
import at.ittrail.werkbank.ui.parts.SheetFrame
import at.ittrail.werkbank.ui.parts.Text
import at.ittrail.werkbank.ui.parts.Token
import at.ittrail.werkbank.ui.parts.Wire
import at.ittrail.werkbank.ui.parts.bigText
import at.ittrail.werkbank.ui.parts.lacquer
import at.ittrail.werkbank.ui.parts.pageInsets
import at.ittrail.werkbank.ui.parts.roomHigh
import at.ittrail.werkbank.ui.parts.short
import at.ittrail.werkbank.ui.sessionActs
import kotlinx.coroutines.delay

/** Eine Sitzung. Läuft sie hier, gibt es Verlauf und Terminal; wartet sie auf eine Freigabe, öffnet sie im Terminal, sonst im Verlauf. */
@Composable
fun SessionScreen(id: String) {
  val store = LocalStore.current; val spot = LocalNav.current.spots[id]; val s = live(Part.SESSIONS, id) { session(id) }; val r = rights(id)
  if (s == null) { Page(t("common.session")) { val since = store.starting[id]; if (since != null) Starting(since, Modifier.padding(18.dp)) else if (r.pc.isEmpty()) Empty(t("app.gone"), t("session.gone")) else if (r.online) Empty(t("android.sessionAway", "name" to r.pc), t("remote.errRefused")) else Missing(r, t("remote.farAwayTitle", "name" to r.pc), t("session.farGone")) }; return }
  LaunchedEffect(id) { store.prefs.visited(id); if (s.ptyId != null) store.starting.remove(id) }
  val p = live(Part.SESSIONS, s.projectId) { project(s.projectId) }
  // Rückt sie in die andere Hälfte, bleibt das Terminal aufgeschlagen
  var terminal by rememberSaveable(id) { mutableStateOf(id in store.inTerminal || s.asking || s.state == SessionState.STARTING || (s.live?.here == true && s.lastPrompt.isBlank())) }
  // Ein Treffer der Suche steht im Verlauf. Danach führt der Reiter wie immer ins Terminal und wieder zurück an die Stelle.
  var led by rememberSaveable(id) { mutableIntStateOf(0) }; if (spot != null && led != spot.n) { led = spot.n; terminal = false }
  // Reißt die Verbindung ab, kennt der Stand das Terminal nicht mehr. Was dasteht, bleibt trotzdem stehen, bis der PC wieder da ist.
  var last by rememberSaveable(id) { mutableStateOf(s.ptyId) }; LaunchedEffect(s.ptyId, r.online) { if (r.online) last = s.ptyId }
  LaunchedEffect(s.ptyId) { s.ptyId?.let { store.terminals[it].again() } }
  val pty = s.ptyId ?: last?.takeIf { !r.online && store.terminals.holds(it) }; val ended = pty?.let { store.terminals[it].ended }; val shown = terminal && pty != null && ended == null
  DisposableEffect(id, shown) { if (shown) store.inTerminal.add(id); onDispose { if (shown) store.inTerminal.remove(id) } }
  // Quer am Handy zählt jede Zeile vom Terminal. Die Reiter stehen dort im Kopf, außer in einer Hälfte: Da passen sie nicht neben den Titel.
  val tabs = pty != null && ended == null; val flat = tabs && short && LocalFrame.current.close == null
  Page(null, lead = { Token(p, 34.dp) }, head = { SessionHead(s, p, shown && s.asking, pty != null && store.lost.any { it.id() == pty }, flat); if (flat) Tabs(terminal, Modifier.align(Alignment.Bottom), true) { terminal = it } }, actions = { SessionActions(s, r) }, slim = true) {
    if (tabs && !flat) Tabs(terminal) { terminal = it }
    // Auch beim Start kann Claude etwas wissen wollen, etwa ob es dem Ordner trauen darf. Dann stehen die großen Tasten zum Antworten schon da.
    // In einem niedrigen Fenster gehört jede Zeile dem Terminal; der Hinweis steht auch im Verlauf, und im Kopf steht, wie lange
    if (shown && s.limit != null && !bigText && !WindowInsets.isImeVisible && LocalWindowInfo.current.containerDpSize.height > 600.dp) LimitNote(s, r, Modifier.background(LocalColors.current.table3))
    if (shown) TerminalPane(pty, s.projectId, r, s.asking || s.starts, s)
    else { if (pty != null) NotSent(pty, r, s.held); key(spot) { HistoryView(s, r, Modifier.weight(1f), spot) { terminal = true } } }
  }
}

@Composable
private fun RowScope.SessionHead(s: Session, p: Project?, asking: Boolean, lost: Boolean, flat: Boolean) {
  val nav = LocalNav.current
  // Beide Zeilen zusammen sind eine Fläche, die sich gut treffen lässt
  val state = if (s.tells) LocalResources.current.state(s, LocalNow.current) else null
  // Mit großer Schrift zählt bei einer Frage jede Zeile für die Frage, und bei Nichtgesendetem jede für die Meldung (sie nennt den PC) und das Schreibfeld
  HeadText(s.title, if (flat) "" else if (bigText && (asking || lost)) (if (asking) state.orEmpty() else "") else listOfNotNull(p?.name, state, pcName(s.projectId)).joinToString(), Modifier.clip(RoundedCornerShape(4.dp)).clickable(onClickLabel = t("session.openProject", "name" to p?.name.orEmpty()), role = Role.Button) { nav.open(Place.OfProject(s.projectId)) }.heightIn(min = 48.dp), low = short, brief = state ?: p?.name.orEmpty(), most = if (flat && !bigText) 2 else 1)
}
@Composable
private fun SessionActions(s: Session, r: Rights) {
  val store = LocalStore.current; val nav = LocalNav.current; val res = LocalResources.current; val wide = LocalWide.current; var menu by remember { mutableStateOf(false) }
  if (r.work && s.live?.here != false) IconButton("give", t("session.handOver"), { nav.sheet = Sheet.Attach(s.id) })
  Box { IconButton("dots", t("session.more"), { menu = true }); Menu(menu, { menu = false }, remember(s, r, wide, res) { sessionActs(store, nav, res, s, r, wide) }) }
}

/** Reiter im Lack; der gewählte geht in die Fläche darunter über. */
@Composable
private fun Tabs(terminal: Boolean, modifier: Modifier = Modifier.fillMaxWidth(), inHead: Boolean = false, pick: (Boolean) -> Unit) {
  val c = LocalColors.current; val wide = LocalWide.current && !inHead; val big = bigText || inHead
  // Mit offener Tastatur zählt jede Zeile. Gewechselt wird, wenn sie wieder zu ist.
  if (WindowInsets.isImeVisible && LocalWindowInfo.current.containerDpSize.height < 1000.dp) return
  // Über der Liste: Eine Zeile, die halb daruntergerollt ist, reicht als Klickziel weiter hinauf, und für TalkBack wäre der Reiter sonst nur halb so hoch
  Row(modifier.zIndex(1f).then(if (inHead) Modifier else if (wide) Modifier.background(c.table2) else Modifier.lacquer()).selectableGroup().padding(horizontal = if (inHead) 4.dp else 10.dp), Arrangement.spacedBy(4.dp)) {
    for (term in listOf(false, true)) {
      val on = term == terminal; val ink = if (!on) (if (wide) c.ink2 else c.onLacquer2) else if (term) androidx.compose.ui.graphics.Color(0xFFE4EAE1) else c.ink
      Row(Modifier.padding(top = 5.dp).heightIn(min = 48.dp).clip(RoundedCornerShape(topStart = 8.dp, topEnd = 8.dp)).background(if (!on) androidx.compose.ui.graphics.Color.Transparent else if (term) c.glass else c.table).selectable(on, role = Role.Tab) { pick(term) }.padding(horizontal = 16.dp, vertical = 8.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
        if (!big) Icon(if (term) "terminal" else "doc", size = 16.dp, tint = ink); Text(t(if (term) "app.terminal" else "session.history"), color = ink, style = Type.button)
      }
    }
  }
}

@Composable
fun ColumnScope.TerminalPane(pty: String, projectId: String, r: Rights, awaiting: Boolean, s: Session? = null) {
  val store = LocalStore.current; val nav = LocalNav.current; val ctx = LocalContext.current; val c = LocalColors.current; val x = remember(pty) { store.terminals[pty] }
  LifecycleStartEffect(x) { x.show(); onStopOrDispose { x.hide() } }
  // Darf hier niemand mehr tippen, steht die Tastatur nur im Weg. Reißt bloß die Verbindung kurz ab, bleibt sie: Gleich geht es weiter.
  val front = LocalFrame.current.front; val shut = x.gone || r.online && !r.work; LaunchedEffect(shut) { if (shut && front) x.screen.hideKeyboard() }
  // Reißt die Verbindung, gilt die Frage auf dem Schirm nicht mehr. Beantworten lässt sie sich erst wieder, wenn alles nachgereicht ist.
  LaunchedEffect(x, r.online) { if (!r.online) x.screen.away() }
  val image: (Uri) -> Unit = { uri -> store.scope.launchHere { store.bring(projectId, uri)?.let { if (s != null) store.put(s, quote(it)) else x.screen.insert(quote(it) + " ") } } }
  // Abstand zu Tastatur und Gestenleiste hält, was ganz unten steht. Hielten ihn zwei, bliebe dem Terminal mit offener Tastatur eine Zeile, und der Rest wäre nach oben hinausgeschoben
  val last = r.work && store.uploads.isEmpty() && x.ended == null
  val room = if (last) Modifier.windowInsetsPadding(pageInsets) else Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)).consumeWindowInsets(pageInsets)
  // Bei großer Schrift oder mit offener Tastatur am quer gehaltenen Handy nähme die Meldung dem Terminal den Platz. Dann rollt beides zusammen, und darunter ist es so hoch wie sonst: Der Mensch soll ja nachsehen, ob es ankam.
  val lost = store.lost.any { it.id() == pty }; val large = bigText && !LocalWide.current
  BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) { val full = roomHigh; val roll = lost && (large || full < 240.dp); Column(if (roll) Modifier.verticalScroll(rememberScrollState()) else Modifier) {
    if (x.gone) Text(t("remote.errRefused"), Modifier.fillMaxWidth().background(c.table3).padding(horizontal = 16.dp, vertical = 10.dp).semantics { liveRegion = LiveRegionMode.Polite }, c.ink, style = Type.second)
    NotSent(pty, r, s?.held)
    Box((if (roll) Modifier.height(full) else Modifier.weight(1f)).fillMaxWidth().clipToBounds().background(c.glass)) {
      TerminalScreen(x.screen, Modifier.fillMaxSize().then(room), if (c.dark) TerminalLook.night() else TerminalLook.day(), store.prefs.fontSize, { store.prefs.fontSize = it }, !r.work || x.gone, awaiting, store.prefs.speakTerminal, { openLink(store, nav, ctx, projectId, it) }, if (r.work) image else null, front = front)
    }
  } }
  PasteRuns(x.screen, r.work && !x.gone && x.ended == null)
  if (store.uploads.isNotEmpty()) Uploads(if (r.work) Modifier.background(c.table3).windowInsetsPadding(pageInsets) else Modifier)
  if (!r.work) Closed(r)
}

/** Diese Eingabezeile führte Eingefügtes sofort aus. Am Handy sieht man vorher nicht, was in der Zwischenablage steckt, und zurückholen lässt es sich nicht. */
@Composable
internal fun PasteRuns(screen: TerminalState, able: Boolean) {
  // Wer weggeht, hat nicht Ja gesagt
  DisposableEffect(screen) { onDispose(screen::dropAsked) }
  val x = screen.asked ?: return; val all = x.text.endsWith('\n'); val n = if (all) x.runs else x.runs + 1; val safe = remember { FocusRequester() }
  SheetFrame(t("app.pasteRunsTitle", "n" to n), screen::dropAsked, {
    // Ein schnelles Enter auf einer echten Tastatur trifft „Abbrechen“
    LaunchedEffect(Unit) { safe.requestFocus() }
    Button(t("common.cancel"), screen::dropAsked, Modifier.focusRequester(safe), Kind.Main); Button(t("app.pasteRunsGo"), screen::insertAsked, enabled = able)
  }) {
    Text(x.text.trimEnd('\n').take(2_000), Modifier.fillMaxWidth().background(LocalColors.current.table2, RoundedCornerShape(7.dp)).padding(13.dp), style = Type.mono.copy(lineBreak = LineBreak.Simple), maxLines = 6, overflow = TextOverflow.Ellipsis)
    Text(t(if (n == 1) "app.pasteRunsOne" else if (all) "app.pasteRunsAll" else "app.pasteRunsRest"))
  }
}

/** Getipptes kam nicht an. Was es war, steht hier nicht: Es kann ein Passwort sein. Noch einmal geht es nur, wenn der Mensch es will, und nicht, solange die Sitzung auf eine Antwort wartet (`held`): Ein Enter darin gäbe sie. */
@Composable
private fun NotSent(pty: String, r: Rights, held: String?) {
  val store = LocalStore.current; val c = LocalColors.current; DisposableEffect(pty) { store.facing.add(pty); onDispose { store.facing.remove(pty) } }
  val x = store.lost.firstOrNull { it.id() == pty } ?: return; val why = t(x.why())
  val able = r.work && x.canSendAgain() && x !in store.inField
  val again: (@Composable () -> Unit)? = if (able && held == null) { { Button(t("app.sendAgain"), { store.drop(x); x.sendAgain() }) } } else null
  val said = listOfNotNull(if (x.maybeArrived()) null else t("app.unsent"), why, if (able && held != null) t(held) else null); val full = said.joinToString(" ")
  // Mit großer Schrift verdeckte der ganze Text die Frage, die zuerst dran ist. Der Rest steht da, sobald sie beantwortet ist; vorgelesen wird alles.
  val brief = held != null && bigText
  Row(Modifier.fillMaxWidth().background(c.table3).padding(start = 16.dp, end = 4.dp, top = 6.dp, bottom = 6.dp).semantics { liveRegion = LiveRegionMode.Assertive }, Arrangement.spacedBy(4.dp), Alignment.CenterVertically) {
    Beside(Modifier.weight(1f), 12.dp, again, bigText || !LocalWide.current) { Text(if (brief) said.first() else full, it.padding(vertical = 4.dp).then(if (brief) Modifier.semantics { contentDescription = full } else Modifier), c.ink, style = Type.second) }
    IconButton("close", t("common.closeMessage"), { store.drop(x) }, size = 16.dp)
  }
}

/** Steht dort, wo etwas fehlt, weil sein PC nicht da ist. Hat er die Verbindung aufgehoben, wäre „sobald er wieder da ist“ ein falsches Versprechen. */
@Composable
fun Missing(r: Rights, title: String, text: String) {
  val store = LocalStore.current; val nav = LocalNav.current
  if (r.cut) Empty(t("remote.removed"), r.why?.let { t(it) }) { Button(t("app.connect"), { connect(store, nav) }, icon = "scan") } else Empty(title, text)
}

/** Steht dort, wo man sonst schreibt, und sagt, warum das hier nicht geht. */
@Composable
fun Closed(r: Rights) {
  val c = LocalColors.current
  Row(Modifier.fillMaxWidth().background(c.table2).windowInsetsPadding(pageInsets).padding(horizontal = 16.dp, vertical = 14.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) { if (r.online) Icon("eye", tint = c.ink2) else LinkMark(Wire.Off, tint = c.ink2); r.why?.let { Text(t(it), color = c.ink, style = Type.second) } }
}

/** Was gerade auf den PC wandert */
@Composable
fun Uploads(modifier: Modifier = Modifier) {
  val store = LocalStore.current; val c = LocalColors.current
  Column(modifier.fillMaxWidth().background(c.table3)) {
    for (u in store.uploads) Row(Modifier.fillMaxWidth().padding(start = 16.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
      Column(Modifier.weight(1f)) { Ellipsis(t("android.uploading", "name" to u.name), style = Type.small); Box(Modifier.padding(top = 5.dp).fillMaxWidth().heightIn(min = 3.dp).background(c.line)) { Box(Modifier.fillMaxWidth(u.part.coerceIn(0f, 1f)).heightIn(min = 3.dp).background(c.green)) } }
      IconButton("close", t("app.uploadCancel", "name" to u.name), { u.stopped = true }, size = 16.dp)
    }
  }
}

/** Claude startet auf dem PC. Dauert es länger, sagt die App das, statt nur zu drehen. */
@Composable
fun Starting(since: Long, modifier: Modifier = Modifier, toTerminal: (() -> Unit)? = null) {
  var now by remember { mutableLongStateOf(System.currentTimeMillis()) }; LaunchedEffect(since) { while (true) { delay(1000); now = System.currentTimeMillis() } }
  val n = ((now - since) / 1000).toInt()
  Row(modifier.fillMaxWidth().padding(vertical = 12.dp), Arrangement.spacedBy(12.dp)) { ClaudeMark(Mark.Busy, size = 22.dp); Column { Text(t("android.starting"), style = Type.second); if (n >= 8) Text(if (toTerminal != null) t("app.startingSlow") else t("session.startingSlow", "n" to n), Modifier.padding(top = 4.dp), LocalColors.current.ink2, style = Type.small); if (n >= 8 && toTerminal != null) Button(t("app.toTerminal"), toTerminal, Modifier.padding(top = 8.dp), icon = "terminal") } }
}

/** Eine Eingabezeile am PC */
@Composable
fun ShellScreen(place: Place.Shell) {
  val store = LocalStore.current; val nav = LocalNav.current; val r = rights(place.projectId); val p = live(Part.SESSIONS, place.projectId) { project(place.projectId) }; val x = remember(place.pty) { store.terminals[place.pty] }
  Page(place.title, slim = true, lead = { Token(p, 34.dp) }, actions = { if (r.work && x.ended == null && !x.gone) IconButton("stop", t("app.shellClose"), { store.act({ nav.back() }) { closeTerm(place.pty) } }) }) {
    TerminalPane(place.pty, place.projectId, r, false)
    if (x.ended != null) Beside(Modifier.fillMaxWidth().background(LocalColors.current.table2).windowInsetsPadding(pageInsets).padding(16.dp), 12.dp, { Button(t("common.close"), { nav.back() }) }) { Text(t("android.shellEnded"), it, style = Type.second) }
  }
}
