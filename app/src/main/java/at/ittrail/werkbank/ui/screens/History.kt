package at.ittrail.werkbank.ui.screens

import android.content.ClipData
import android.view.KeyEvent.KEYCODE_ENTER
import android.view.KeyEvent.KEYCODE_NUMPAD_ENTER
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.content.consume
import androidx.compose.foundation.content.contentReceiver
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import at.ittrail.werkbank.kern.AgentStatus
import at.ittrail.werkbank.kern.Asset
import at.ittrail.werkbank.kern.AssetKind
import at.ittrail.werkbank.kern.LimitKind
import at.ittrail.werkbank.kern.Part
import at.ittrail.werkbank.kern.Phrase
import at.ittrail.werkbank.kern.Rights
import at.ittrail.werkbank.kern.Session
import at.ittrail.werkbank.kern.SessionState
import at.ittrail.werkbank.kern.Turn
import at.ittrail.werkbank.state.Goal
import at.ittrail.werkbank.state.HistoryOf
import at.ittrail.werkbank.state.Line
import at.ittrail.werkbank.state.LocalNav
import at.ittrail.werkbank.state.LocalStore
import at.ittrail.werkbank.state.Sheet
import at.ittrail.werkbank.state.Spot
import at.ittrail.werkbank.state.asking
import at.ittrail.werkbank.state.attach
import at.ittrail.werkbank.state.goalIn
import at.ittrail.werkbank.state.launchHere
import at.ittrail.werkbank.state.newAgent
import at.ittrail.werkbank.state.send
import at.ittrail.werkbank.state.wake
import at.ittrail.werkbank.text.LocalNow
import at.ittrail.werkbank.text.dateTime
import at.ittrail.werkbank.text.halted
import at.ittrail.werkbank.text.near
import at.ittrail.werkbank.text.span
import at.ittrail.werkbank.text.state
import at.ittrail.werkbank.text.t
import at.ittrail.werkbank.ui.Entry
import at.ittrail.werkbank.ui.LocalColors
import at.ittrail.werkbank.ui.Type
import at.ittrail.werkbank.ui.foldable
import at.ittrail.werkbank.ui.openLink
import at.ittrail.werkbank.ui.parts.Beside
import at.ittrail.werkbank.ui.parts.BlockView
import at.ittrail.werkbank.ui.parts.Button
import at.ittrail.werkbank.ui.parts.ClaudeMark
import at.ittrail.werkbank.ui.parts.Divider
import at.ittrail.werkbank.ui.parts.Ellipsis
import at.ittrail.werkbank.ui.parts.Find
import at.ittrail.werkbank.ui.parts.Icon
import at.ittrail.werkbank.ui.parts.IconButton
import at.ittrail.werkbank.ui.parts.Kind
import at.ittrail.werkbank.ui.parts.LocalFind
import at.ittrail.werkbank.ui.parts.Mark
import at.ittrail.werkbank.ui.parts.SwitchRow
import at.ittrail.werkbank.ui.parts.Text
import at.ittrail.werkbank.ui.parts.TextButton
import at.ittrail.werkbank.ui.parts.bigText
import at.ittrail.werkbank.ui.parts.field
import at.ittrail.werkbank.ui.parts.key
import at.ittrail.werkbank.ui.parts.markOf
import at.ittrail.werkbank.ui.parts.pageInsets
import at.ittrail.werkbank.ui.parts.readable
import at.ittrail.werkbank.ui.parts.roomWide
import at.ittrail.werkbank.ui.parts.short
import at.ittrail.werkbank.ui.parts.sign
import at.ittrail.werkbank.ui.parts.titleLines
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** Der Verlauf, unten beginnend. Er zieht bei Neuem nach und bleibt stehen, wenn man oben liest. spot: Er beginnt an einer früheren Stelle, und statt des Schreibfelds steht der Weg ans Ende da. */
@Composable
fun HistoryView(s: Session, r: Rights, modifier: Modifier = Modifier, spot: Spot? = null, toTerminal: () -> Unit) {
  val store = LocalStore.current; val nav = LocalNav.current; val ctx = LocalContext.current; val c = LocalColors.current; val res = LocalResources.current; val now = LocalNow.current; val h = remember(s.id, spot) { store.histories[s.id, spot?.before] }
  // Nennt der Stand neue Dateien, nennt sie auch der Verlauf. Und wie lange ein Subagent schon läuft, soll stimmen.
  val files = store.tick(Part.FINDS); val beat = if (h.now?.agents.orEmpty().any { it.status == AgentStatus.RUNNING }) now else 0L
  LaunchedEffect(h, r.online, s.lastActivity, s.state, files, beat) { if (r.online) h.refresh() }
  val list = rememberLazyListState(); val scope = rememberCoroutineScope()
  val away by remember { derivedStateOf { list.firstVisibleItemIndex > 1 } }
  // Wer etwas auf- oder zuklappt, liest dort: Dann bleibt auch ganz unten alles stehen, bis wieder jemand rollt
  val held = remember(h) { booleanArrayOf(false) }; LaunchedEffect(list, held) { snapshotFlow { list.isScrollInProgress }.collect { if (it) held[0] = false } }
  val act: (HistoryOf.() -> Unit) -> Unit = remember(h) { { go -> held[0] = true; h.go() } }
  // Von wem gerade etwas zu sehen ist, den fragt die App neu
  val seen by remember(h) { derivedStateOf { list.layoutInfo.visibleItemsInfo.flatMap { h.within[it.key as? String ?: ""].orEmpty() }.toSet() } }
  if (r.online) for (a in seen) key(a) { Watch(h, a, files) }
  // Hier gelesen und nicht erst in der Liste: Sonst zeichnet sie sich manchmal schon mit den neuen Zeilen, bevor feststeht, wohin gerollt wird
  val lines = h.lines; val doing = h.doing; val pending = h.pending
  // Wer ganz unten steht, will das Neue sehen; wer liest, bleibt, wo er ist
  // Was man selbst abschickt, will man sehen, auch wenn man gerade weit oben liest
  val sent = remember(h) { intArrayOf(pending.size) }
  // Von unten: Limit, Subagents von jetzt, „arbeitet“, Abgeschicktes, Verlauf
  val limit = spot == null && s.limit != null; val busy = spot == null && (s.state == SessionState.BUSY || s.state == SessionState.SHELL)
  val first = if (limit) 1 else 0; val ahead = first + doing.size + if (busy) 1 else 0
  // Was zuunterst steht. Ändert sich nur etwas darüber, etwa die Dauer eines Subagents, rückt nichts nach, solange man nicht genau am Ende ist.
  val last = remember(h) { arrayOfNulls<Any>(1) }; val newest = listOf(limit, busy, doing.firstOrNull()?.key, pending.size, lines.firstOrNull()?.key)
  DisposableEffect(lines, doing, pending, limit, busy) {
    val end = list.firstVisibleItemIndex <= 1 && !held[0] && (newest != last[0] || list.firstVisibleItemIndex == 0 && list.firstVisibleItemScrollOffset == 0); last[0] = newest
    if (spot == null && (end || pending.size > sent[0])) { held[0] = false; list.requestScrollToItem(0) }
    else if (!list.isScrollInProgress) keep(list.layoutInfo.visibleItemsInfo.map { it.key to it.offset }, h.over) { k -> lines.at(k, ahead + pending.size) ?: doing.at(k, first) }?.let { (i, off) -> list.requestScrollToItem(i, off) }
    sent[0] = pending.size; onDispose {}
  }
  val goal = remember(h, h.loaded) { if (spot != null && h.loaded) goalIn(lines, spot.at, spot.q) else null }; val find = remember(goal) { goal?.let { Find(it.terms, true) } }; val also = remember(goal) { goal?.let { Find(it.terms, false) } }; val word = remember(goal) { goal?.word?.let { lines[it].key } }
  // Gedreht oder zurückgekommen steht die Liste schon, wo zuletzt gelesen wurde
  var at by rememberSaveable { mutableLongStateOf(0) }; LaunchedEffect(goal) { if (goal != null && find != null && at != h.born) { at = h.born; list.show(goal, find) } }
  val early by remember { derivedStateOf { list.layoutInfo.run { visibleItemsInfo.lastOrNull()?.index ?: 0 } >= list.layoutInfo.totalItemsCount - 6 } }
  LaunchedEffect(early, h.before, r.online) { if (early && h.loaded && h.before > 0uL && r.online) h.more() }
  val link: (String) -> Unit = remember(s.projectId) { { openLink(store, nav, ctx, s.projectId, it) } }
  val waking = s.id in store.starting || s.state == SessionState.STARTING
  // Claude hat nichts mehr zu tun, und die Nachricht steht noch immer nicht da: Dann ist „unterwegs“ nicht mehr wahr
  val still = r.online && !waking && (s.state == SessionState.READY || s.state == SessionState.DONE || s.state == SessionState.WAITING_ANSWER || s.halted && s.live?.here == true); LaunchedEffect(still, pending) { if (still && pending.isNotEmpty()) { delay(20_000); h.settled() } }
  // Wo in der Liste deine Nachrichten stehen, das Neueste zuerst
  val yours = remember(lines, pending, ahead) { yoursIn(lines, pending.size, ahead) }
  Column(modifier.fillMaxSize().imePadding()) {
    Box(Modifier.weight(1f).fillMaxWidth()) {
      LazyColumn(Modifier.fillMaxSize(), list, PaddingValues(top = 16.dp, bottom = if (yours.isEmpty()) 20.dp else 72.dp), reverseLayout = true, horizontalAlignment = Alignment.CenterHorizontally) {
        val col = Modifier.fillMaxWidth().readable().padding(horizontal = 18.dp)
        if (limit) item("limit") { LimitNote(s, r, col.padding(top = 20.dp).background(c.table3, RoundedCornerShape(8.dp))) }
        items(doing, { it.key }, { it.javaClass }) { LineView(it, r, col, link, null, act) }
        if (busy) item("busy") { Working(if (s.state == SessionState.BUSY) t("session.working") else res.state(s, now), h.now?.tools ?: 0u, markOf(s), col.padding(top = 16.dp)) }
        items(pending.asReversed(), { "p${it.turn.at}" }, { "you" }) { You(it.turn, col, true, 0) }
        items(lines, { it.key }, { it.javaClass }) { LineView(it, r, col, link, if (goal == null || it !is Line.Piece || it.turn !== goal.turn) null else if (it.key == word) find else also, act) }
        if (h.older) item("older") { Text(t("session.olderLoading"), col.padding(vertical = 12.dp), c.ink2, style = Type.second) }
        if (lines.isEmpty() && pending.isEmpty() && doing.isEmpty()) item("none") { Text(blank(h.error, h.loaded, "session.historyEmpty", r), col.padding(vertical = 24.dp), c.ink2) }
      }
      val toEnd: () -> Unit = { scope.launch { if (list.firstVisibleItemIndex > 30) list.scrollToItem(8); list.animateScrollToItem(0) } }
      Row(Modifier.align(Alignment.BottomEnd).padding(14.dp), Arrangement.spacedBy(8.dp)) {
        if (away && spot == null) Plate(Modifier.size(48.dp)) { IconButton("bottom", t("app.toEnd"), toEnd) }
        if (yours.isNotEmpty()) Hops(list, yours, h, toEnd)
      }
    }
    if (store.uploads.isNotEmpty()) Uploads()
    if (spot != null) AtSpot(h.loaded && goal == null) { nav.spots.remove(s.id) } else if (r.work) Composer(s, waking, toTerminal) else Closed(r)
  }
}

@Composable
private fun Plate(modifier: Modifier = Modifier, content: @Composable RowScope.() -> Unit) { val c = LocalColors.current; Row(modifier.key(c.table, c.line2, false, 8.dp), verticalAlignment = Alignment.CenterVertically, content = content) }

/** Fragt einen aufgeklappten Subagent, solange etwas von ihm im Bild ist und jemand hinsieht */
@Composable
private fun Watch(h: HistoryOf, agent: String, files: Int) {
  val owner = LocalLifecycleOwner.current; val runs = agent in h.running
  LaunchedEffect(h, agent, runs, files, owner) { owner.repeatOnLifecycle(Lifecycle.State.STARTED) { h.watch(agent, files) } }
}
private fun List<Line>.at(key: Any, ahead: Int): Int? = indexOfFirst { it.key == key }.takeIf { it >= 0 }?.plus(ahead)
/**
 * Die Liste hält von selbst ihre unterste Zeile fest. Kommt im Bild etwas dazu oder weg, schöbe das alles darüber. Hier bleibt darum die oberste stehen,
 * die es noch gibt. seen: Schlüssel und Abstand von unten, die unterste zuerst; over: Unter dieser Zeile kam Früheres dazu, dann zählt, was unter ihr
 * steht; at: neue Stelle einer Zeile. Heraus kommt, wohin gerollt wird.
 */
internal fun keep(seen: List<Pair<Any, Int>>, over: String?, at: (Any) -> Int?): Pair<Int, Int>? {
  val i = seen.indexOfFirst { it.first == over }
  return (if (i < 0) seen else seen.take(i)).asReversed().firstNotNullOfOrNull { (k, off) -> at(k)?.let { it to -off } }
}

/** Stellt den Kopf der gefundenen Antwort nach oben. Ist sie lang, geht es weiter bis zum ersten gesuchten Wort. */
private suspend fun LazyListState.show(goal: Goal, find: Find) {
  toTop(goal.lead); val word = goal.word ?: return
  if (layoutInfo.visibleItemsInfo.none { it.index == word }) { scrollToItem(word); val size = layoutInfo.visibleItemsInfo.firstOrNull { it.index == word }?.size ?: return; scrollToItem(word, size - edge / 2) }
  val (view, place) = withTimeoutOrNull(2_000) { snapshotFlow { find.at }.filterNotNull().first() } ?: return
  // Darüber und darunter etwas Luft, damit die Stelle weder am Rand noch unter den Knöpfen liegt
  view.bringIntoView(place.inflate(layoutInfo.viewportSize.height * .18f))
}
/** Die Liste rechnet von unten. Bis hierher reicht der Platz nach oben. */
private val LazyListState.edge get() = layoutInfo.run { viewportEndOffset - afterContentPadding }
private suspend fun LazyListState.toTop(i: Int) { scrollToItem(i); val size = layoutInfo.visibleItemsInfo.firstOrNull { it.index == i }?.size ?: return; scrollToItem(i, size - edge) }

/** Steht an einer früheren Stelle anstelle des Schreibfelds: Wer hier schriebe, sähe weder seine Nachricht noch die Antwort. */
@Composable
private fun AtSpot(gone: Boolean, toEnd: () -> Unit) {
  val c = LocalColors.current
  Column(Modifier.fillMaxWidth().background(c.table2), horizontalAlignment = Alignment.CenterHorizontally) {
    // Am schmalen Handy bliebe dem Satz neben dem Knopf nur ein Wort je Zeile
    Divider(); Beside(Modifier.fillMaxWidth().readable().windowInsetsPadding(pageInsets).padding(horizontal = 16.dp, vertical = 9.dp), 12.dp, { Button(t("session.spotEnd"), toEnd, kind = Kind.Main, icon = "bottom") }, bigText || LocalWindowInfo.current.containerDpSize.width < 390.dp) { Text(t(if (gone) "session.spotGone" else "session.spot"), it.semantics { liveRegion = LiveRegionMode.Polite }, c.ink2, style = Type.second) }
  }
}

/** Am Limit des Kontos stehen geblieben: bis wann, und ob sie danach von selbst weitermacht. Ruhig, denn tun muss hier niemand etwas. */
@Composable
fun LimitNote(s: Session, r: Rights, modifier: Modifier = Modifier) {
  val l = s.limit ?: return; val store = LocalStore.current; val res = LocalResources.current; val now = LocalNow.current; var busy by remember { mutableStateOf(false) }; val again = l.again
  val on = t(if (again != null) "plan.goesOn" else "plan.goOnOffer", "when" to res.near(again ?: now, now)); val side = Modifier.padding(horizontal = 18.dp)
  Column(modifier.padding(top = 12.dp, bottom = if (r.plan) 0.dp else 12.dp)) {
    Text(t(if (l.kind == LimitKind.FIVE_HOURS) "plan.limitFive" else "plan.limitSeven"), side, style = Type.strong)
    Text(if (l.resets > now) t("plan.limitUntil", "when" to res.near(l.resets, now)) else t("plan.limitOver"), side, LocalColors.current.ink2, style = Type.second)
    if (r.plan) SwitchRow(on, again != null, { to -> if (!busy) { busy = true; store.scope.launch { store.ask { setGoOn(s.id, to); true }; busy = false } } }) else if (again != null) Text(on, side.padding(top = 6.dp))
  }
}

/** Stellen deiner Nachrichten in der Liste, die unten mit dem Neuesten beginnt. ahead: Zeilen noch davor, etwa „arbeitet“ */
internal fun yoursIn(lines: List<Line>, pending: Int, ahead: Int): List<Int> = (ahead until ahead + pending) + lines.indices.filter { lines[it] is Line.You }.map { it + ahead + pending }

/** Zwei Knöpfe von einer deiner Nachrichten zur nächsten. Davor wird nachgeladen, bis eine kommt; hinter der letzten geht es ans Ende. */
@Composable
private fun Hops(list: LazyListState, yours: List<Int>, h: HistoryOf, toEnd: () -> Unit) {
  val scope = rememberCoroutineScope(); val slop = with(LocalDensity.current) { 6.dp.roundToPx() }; val tall = with(LocalDensity.current) { 180.dp.roundToPx() }; val all by rememberUpdatedState(yours)
  fun find(back: Boolean): Int? {
    val at = list.layoutInfo.visibleItemsInfo.filter { it.offset < list.edge - slop }.maxByOrNull { it.index } ?: return null
    return if (back) all.firstOrNull { it > at.index || it == at.index && at.offset + at.size > list.edge + slop } else all.lastOrNull { it < at.index }
  }
  val back by remember(h) { derivedStateOf { h.before > 0uL || find(true) != null } }; val on by remember { derivedStateOf { list.canScrollBackward } }
  // Mit offener Tastatur im Querformat bleibt kaum Platz: Dort lägen die Knöpfe auf dem Text
  val low by remember { derivedStateOf { list.layoutInfo.viewportSize.height < tall } }
  if (low || !back && !on) return
  val job = remember { arrayOfNulls<Job>(1) }
  fun go(back: Boolean) {
    if (job[0]?.isActive == true) return
    job[0] = scope.launch {
      while (back && find(true) == null && h.before > 0uL) { val had = h.before; h.more(); snapshotFlow { h.older }.first { !it }; if (h.before == had) return@launch; withFrameNanos { } }
      val to = find(back) ?: if (back) list.layoutInfo.totalItemsCount - 1 else return@launch toEnd()
      list.toTop(to)
    }
  }
  val c = LocalColors.current
  Plate(Modifier.height(48.dp)) {
    IconButton("up", t("session.promptBack"), { go(true) }, enabled = back); Box(Modifier.size(1.dp, 24.dp).background(c.line2)); IconButton("down", t("session.promptOn"), { go(false) }, enabled = on)
  }
}

private const val FOLD = 1400
/** Was du geschrieben hast. Sehr Langes, etwa eingefügte Protokolle, steht zusammengeklappt. hidden: Bilder dabei, die nicht darunter stehen */
@Composable
private fun You(x: Turn, modifier: Modifier, pending: Boolean, hidden: Int) {
  val c = LocalColors.current; val res = LocalResources.current; val long = x.text.length > FOLD || x.text.count { it == '\n' } > 24; var open by remember(x) { mutableStateOf(false) }
  Column(modifier.padding(top = 26.dp).background(c.greenLight, RoundedCornerShape(topStart = 4.dp, topEnd = 12.dp, bottomEnd = 12.dp, bottomStart = 12.dp)).padding(start = 16.dp, end = 16.dp, top = 11.dp, bottom = if (long) 4.dp else 13.dp)) {
    val at = if (pending) t("android.onItsWay") else res.dateTime(x.at); if (at.isNotEmpty()) Text(at, Modifier.padding(bottom = 3.dp), c.ink2, style = Type.small)
    if (x.text.isNotBlank()) SelectionContainer { Text(if (long && !open) x.text.take(FOLD).lineSequence().take(14).joinToString("\n") + " …" else x.text, style = Type.read.copy(fontWeight = FontWeight.Medium)) }
    if (hidden > 0) Text(t("session.images", "n" to hidden), Modifier.padding(top = 3.dp), c.ink2, style = Type.small)
    if (long) TextButton(t(if (open) "sidebar.showLess" else "android.showWhole"), { open = !open }, flush = true)
  }
}
@Composable
private fun steps(n: UInt): String = if (n > 0u) t("session.steps", "n" to n.toInt()) else ""
private fun told(vararg x: String): String = x.filter { it.isNotEmpty() }.joinToString()
/** agent: Name des Subagents, von dem die Antwort ist. Wer zuhört, sieht nicht, dass sie eingerückt ist. */
@Composable
private fun Lead(x: Turn, modifier: Modifier, agent: String?) {
  val c = LocalColors.current; val store = LocalStore.current; val head = told(LocalResources.current.dateTime(x.at), steps(x.tools)).ifEmpty { "Claude" }
  val whose = agent?.let { if (it.isEmpty()) t("session.agent") else t("session.agentHistory", "name" to it) }
  Row(modifier.padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
    Text(head, Modifier.weight(1f).then(if (whose == null) Modifier else Modifier.semantics { contentDescription = "$whose, $head" }), c.ink2, style = Type.small)
    if (x.text.isNotBlank()) IconButton("copy", t("app.copyMessage"), { store.copy(x.text) }, tint = c.ink2, size = 17.dp)
  }
}

/** Eine Zeile im Verlauf. find: Hier steht das Gesuchte. act: tut etwas im Verlauf, bei dem alles stehen bleiben soll. */
@Composable
private fun LineView(l: Line, r: Rights, col: Modifier, link: (String) -> Unit, find: Find?, act: (HistoryOf.() -> Unit) -> Unit) {
  val c = LocalColors.current; val m = col.inside(l.depth, c.line2)
  when (l) {
    is Line.You -> You(l.turn, m, false, l.hidden)
    is Line.Lead -> Lead(l.turn, m, l.agent)
    is Line.Piece -> { val block = @Composable { BlockView(l.block, link, m.padding(top = if (l.block is at.ittrail.werkbank.text.Block.Item) 5.dp else 10.dp)) }
      if (find == null) block() else CompositionLocalProvider(LocalFind provides find, content = block) }
    is Line.Files -> Files(l.files, r, m.padding(top = 14.dp))
    is Line.Agent -> AgentHead(l, m.padding(top = 6.dp)) { act { unfold(l.run.id) } }
    is Line.Brief -> FoldRow(t("session.agentBrief"), l.open, m, { act { brief(l.agent, l.key) } }) { Text(t("session.agentBrief"), style = Type.second) }
    is Line.Task -> SelectionContainer(m.padding(bottom = 6.dp)) { Text(l.text) }
    is Line.Older -> Box(m) { TextButton(t(if (l.busy) "session.olderLoading" else "session.older"), { act { earlier(l.agent) } }, flush = true) }
    is Line.Works -> Working(t("session.agentWorks"), l.tools, Mark.Busy, m.padding(vertical = 10.dp))
    is Line.Blank -> Text(blank(l.error, l.loaded, "session.agentEmpty", r), m.padding(vertical = 10.dp), c.ink2, style = Type.second)
  }
}
/** Rückt ein, was zu einem Subagent gehört. Der Strich je Stufe läuft unter dessen Zeichen durch alle Zeilen. Ab der vierten Stufe bliebe am Handy zu wenig Breite. */
private fun Modifier.inside(depth: Int, line: Color): Modifier {
  val n = depth.coerceAtMost(3); if (n == 0) return this
  return drawBehind { for (i in 0 until n) drawRect(line, Offset((18 * i + 6).dp.toPx(), 0f), Size(2.dp.toPx(), size.height)) }.padding(start = (18 * n).dp)
}
/** Zeile zum Auf- und Zuklappen */
@Composable
private fun FoldRow(spoken: String, open: Boolean, modifier: Modifier, flip: () -> Unit, content: @Composable RowScope.() -> Unit) = Entry(spoken, flip, modifier.foldable(open, flip)) {
  Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(vertical = 5.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) { Icon(if (open) "down" else "chevron", size = 14.dp, tint = LocalColors.current.ink2); content() }
}
@Composable
private fun AgentHead(l: Line.Agent, modifier: Modifier, flip: () -> Unit) {
  val c = LocalColors.current; val res = LocalResources.current; val a = l.run; val kind = t("session.agent")
  val facts = told(a.model, if (a.at > 0 && a.until > a.at) res.span(a.until - a.at) else "", t(when (a.status) { AgentStatus.RUNNING -> "session.agentRuns"; AgentStatus.DONE -> "session.agentDone"; AgentStatus.STOPPED -> "session.agentStopped" }))
  FoldRow(told(a.title, kind, facts), l.open, modifier, flip) {
    Icon("agents", size = 18.dp, tint = c.ink2)
    Column(Modifier.weight(1f)) { Ellipsis(a.title.ifEmpty { kind }, style = Type.strong, lines = titleLines); Text(facts, color = c.ink2, style = Type.small) }
    if (a.status == AgentStatus.RUNNING) ClaudeMark(Mark.Busy, size = 16.dp)
  }
}
/** Dateien zu einer Nachricht, wie auf der Seite Assets: Bilder als Vorschau, alles andere als Zeile. Die Reihenfolge bleibt, nur Bilder hintereinander teilen sich eine Reihe. */
@Composable
private fun Files(files: List<Asset>, r: Rights, modifier: Modifier) {
  val said = t("session.assets"); val c = LocalColors.current
  BoxWithConstraints(modifier.semantics { contentDescription = said; isTraversalGroup = true }) {
    val columns = columnsIn(roomWide); val rows = remember(files, columns) { rowsOf(files, columns) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) { for (x in rows) key(x[0].id) { if (x[0].kind == AssetKind.IMAGE) Tiles(x, columns, r) else FileRow(x[0], r, Modifier.clip(RoundedCornerShape(7.dp)).background(c.table2)) } }
  }
}
internal fun rowsOf(files: List<Asset>, columns: Int): List<List<Asset>> {
  val out = ArrayList<List<Asset>>()
  for (a in files) { val last = out.lastOrNull(); if (last != null && a.kind == AssetKind.IMAGE && last[0].kind == AssetKind.IMAGE && last.size < columns) out[out.lastIndex] = last + a else out.add(listOf(a)) }
  return out
}
/** Es arbeitet noch jemand: Claude selbst oder ein Subagent */
@Composable
private fun Working(text: String, tools: UInt, mark: Mark, modifier: Modifier) = Row(modifier, Arrangement.spacedBy(10.dp), Alignment.CenterVertically) { ClaudeMark(mark, size = 20.dp); Text(told(text, steps(tools)), color = LocalColors.current.ink2, style = Type.second) }
/** Warum hier noch nichts steht. empty: wenn es wirklich nichts gibt */
@Composable
private fun blank(error: Phrase?, loaded: Boolean, empty: String, r: Rights): String = if (error != null) t(error) else if (loaded) t(empty) else if (r.online) t("session.historyLoading") else t("session.farHistory", "name" to r.pc)

/** Das Schreibfeld. Darunter steht immer, wohin die Nachricht geht. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun Composer(s: Session, waking: Boolean, toTerminal: () -> Unit) {
  val store = LocalStore.current; val nav = LocalNav.current; val c = LocalColors.current; val haptic = LocalHapticFeedback.current
  val text = remember(s.id) { TextFieldState(store.drafts[s.id]) }
  // known: was der Entwurf vom Feld schon weiß. Sonst meldete das geleerte Feld sich verspätet und löschte eine Nachricht, die eben zurückkam.
  val known = remember(s.id) { arrayOf(text.text.toString()) }
  LaunchedEffect(text) {
    launch { snapshotFlow { text.text.toString() }.collect { if (it != known[0]) { known[0] = it; store.drafts.typed(s.id, it) } } }
    snapshotFlow { store.drafts.given(s.id) }.collect { val x = store.drafts[s.id]; if (x != text.text.toString()) { known[0] = x; text.setTextAndPlaceCursorAtEnd(x) } }
  }
  fun take(): String { val said = text.text.toString().trim(); known[0] = ""; text.setTextAndPlaceCursorAtEnd(""); store.drafts.typed(s.id, ""); return said }
  val extern = s.live?.here == false; val busy = extern && (s.state == SessionState.BUSY || s.state == SessionState.SHELL || s.state == SessionState.STARTING); val filled = text.text.isNotBlank()
  // Das Enter hinter der Nachricht bestätigte sonst, was im Terminal gerade gefragt wird
  var branching by remember(s.id) { mutableStateOf(false) }
  // Unabhängig von dieser Ansicht, denn gelingt es, steht gleich die neue Sitzung da
  val branch = { if (!branching) { branching = true; val said = text.text.toString().trim(); store.scope.launchHere { if (store.newAgent(nav, s.projectId, s.cwd, said)) store.drafts.gone(s.id, said); branching = false } } }
  val send = { if (!waking && !branching && !s.asking && (filled || s.live == null)) { haptic.performHapticFeedback(HapticFeedbackType.Confirm); val said = take(); if (said.isEmpty()) store.wake(s.id) else store.send(s, said) } }
  Column(Modifier.fillMaxWidth().background(c.table2), horizontalAlignment = Alignment.CenterHorizontally) {
    Divider()
    val col = Modifier.fillMaxWidth().readable().windowInsetsPadding(pageInsets).padding(horizontal = 12.dp)
    when {
      extern -> Beside(col.padding(vertical = 14.dp), 12.dp, if (busy) null else ({ Button(t("session.bringHere"), { nav.sheet = Sheet.TakeOver(s.id, text.text.toString().ifBlank { null }) }) })) { m ->
        Row(m, Arrangement.spacedBy(12.dp), Alignment.CenterVertically) { Icon("external", tint = c.ink2); Column { Text(t(if (busy) "session.externBusy" else "session.extern"), style = Type.strong); Text(t(if (busy) "session.externBusyHint" else "session.externHint"), color = c.ink2, style = Type.small) } }
      }
      waking -> Starting(store.starting[s.id] ?: s.live?.startedAt ?: 0L, col.padding(horizontal = 6.dp), if (s.ptyId != null) toTerminal else null)
      // Am quer gehaltenen Handy ist das Schild selbst der Knopf, und reicht die Höhe trotzdem nicht, rollt das Ganze
      else -> Column(col.then(if (short) Modifier.verticalScroll(rememberScrollState()) else Modifier).padding(top = if (short) 6.dp else 10.dp, bottom = 6.dp)) {
        if (s.asking && short) Box(Modifier.padding(bottom = 6.dp).fillMaxWidth().sign().clip(RoundedCornerShape(8.dp)).clickable(role = Role.Button, onClickLabel = t("app.toTerminal"), onClick = toTerminal).heightIn(min = 48.dp).padding(horizontal = 14.dp, vertical = 6.dp), Alignment.CenterStart) {
          Text(t(if (s.state == SessionState.WAITING_PERMISSION) "android.asksPermission" else "android.asksDialog"), color = c.onSign, style = Type.strong)
        } else if (s.asking) Beside(Modifier.padding(bottom = 10.dp).fillMaxWidth().sign().padding(start = 14.dp, end = 8.dp, top = 6.dp, bottom = 8.dp), act = { Button(t("app.toTerminal"), toTerminal, kind = Kind.OnSign) }) {
          Text(t(if (s.state == SessionState.WAITING_PERMISSION) "android.asksPermission" else "android.asksDialog"), it, c.onSign, style = Type.strong)
        }
        val press = remember { MutableInteractionSource() }; val focus by press.collectIsFocusedAsState(); val label = t("session.message", "title" to s.title)
        Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          IconButton("plus", t("app.attach"), { nav.sheet = Sheet.Attach(s.id) })
          BasicTextField(text, Modifier.weight(1f).semantics { contentDescription = label }
            .contentReceiver { t -> t.consume { item: ClipData.Item -> item.uri?.takeIf { it.scheme == "content" && it.authority != "${store.app.packageName}.dateien" }?.let { store.attach(s, listOf(it)); true } ?: false } }
            .onPreviewKeyEvent { e -> val k = e.nativeKeyEvent; if ((k.keyCode == KEYCODE_ENTER || k.keyCode == KEYCODE_NUMPAD_ENTER) && !e.isShiftPressed && k.device?.isVirtual == false) { if (e.type == KeyEventType.KeyDown) send(); true } else false },
            textStyle = Type.body.copy(color = c.ink), cursorBrush = SolidColor(c.green), lineLimits = TextFieldLineLimits.MultiLine(1, 6), interactionSource = press,
            decorator = { inner -> Box(Modifier.field(focus).heightIn(min = 48.dp).padding(horizontal = 13.dp, vertical = 12.dp), Alignment.CenterStart) { if (text.text.isEmpty()) Ellipsis(t(if (s.live == null) "session.placeholder" else "app.reply"), color = c.ink2); inner() } })
          val on = !s.asking && !branching && (filled || s.live == null); val say = t(if (s.live == null && !filled) "session.wake" else "session.send")
          Box(Modifier.size(48.dp).key(if (on) c.green else c.table2, if (on) androidx.compose.ui.graphics.lerp(c.green, Color.Black, .3f) else c.line, false).clip(RoundedCornerShape(7.dp))) { IconButton("send", say, send, enabled = on, tint = if (on) c.onGreen else c.ink2) }
        }
        if (s.asking && filled) Text(t("app.sendAfter"), Modifier.padding(start = 4.dp, top = 6.dp, bottom = 6.dp), c.ink2, style = Type.small)
        if (s.live == null) Beside(Modifier.fillMaxWidth().heightIn(min = 36.dp).padding(start = 4.dp), 8.dp, if (filled) ({ TextButton(t("session.asNewAgent"), branch, flush = bigText) }) else null) {
          Text(t("app.asleep"), it.padding(vertical = 6.dp), c.ink2, style = Type.small)
        }
      }
    }
  }
}
