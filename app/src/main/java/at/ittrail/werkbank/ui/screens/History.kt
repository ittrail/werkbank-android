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
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import at.ittrail.werkbank.kern.Rights
import at.ittrail.werkbank.kern.Session
import at.ittrail.werkbank.kern.SessionState
import at.ittrail.werkbank.kern.Turn
import at.ittrail.werkbank.state.Line
import at.ittrail.werkbank.state.LocalNav
import at.ittrail.werkbank.state.LocalStore
import at.ittrail.werkbank.state.Sheet
import at.ittrail.werkbank.state.asking
import at.ittrail.werkbank.state.attach
import at.ittrail.werkbank.state.launchHere
import at.ittrail.werkbank.state.newAgent
import at.ittrail.werkbank.state.send
import at.ittrail.werkbank.state.wake
import at.ittrail.werkbank.text.dateTime
import at.ittrail.werkbank.text.stateKey
import at.ittrail.werkbank.text.t
import at.ittrail.werkbank.ui.LocalColors
import at.ittrail.werkbank.ui.Type
import at.ittrail.werkbank.ui.openLink
import at.ittrail.werkbank.ui.parts.Beside
import at.ittrail.werkbank.ui.parts.BlockView
import at.ittrail.werkbank.ui.parts.Button
import at.ittrail.werkbank.ui.parts.ClaudeMark
import at.ittrail.werkbank.ui.parts.Divider
import at.ittrail.werkbank.ui.parts.Ellipsis
import at.ittrail.werkbank.ui.parts.Icon
import at.ittrail.werkbank.ui.parts.IconButton
import at.ittrail.werkbank.ui.parts.Kind
import at.ittrail.werkbank.ui.parts.Text
import at.ittrail.werkbank.ui.parts.TextButton
import at.ittrail.werkbank.ui.parts.bigText
import at.ittrail.werkbank.ui.parts.field
import at.ittrail.werkbank.ui.parts.key
import at.ittrail.werkbank.ui.parts.markOf
import at.ittrail.werkbank.ui.parts.pageInsets
import at.ittrail.werkbank.ui.parts.readable
import at.ittrail.werkbank.ui.parts.short
import at.ittrail.werkbank.ui.parts.sign
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Der Verlauf, unten beginnend. Er zieht bei Neuem nach und bleibt stehen, wenn man oben liest. */
@Composable
fun HistoryView(s: Session, r: Rights, modifier: Modifier = Modifier, toTerminal: () -> Unit) {
  val store = LocalStore.current; val nav = LocalNav.current; val ctx = LocalContext.current; val c = LocalColors.current; val h = remember(s.id) { store.histories[s.id] }
  LaunchedEffect(h, r.online, s.lastActivity, s.state) { if (r.online) h.refresh() }
  val list = rememberLazyListState(); val scope = rememberCoroutineScope()
  val away by remember { derivedStateOf { list.firstVisibleItemIndex > 1 } }
  // Wer ganz unten steht, will das Neue sehen; wer liest, bleibt, wo er ist
  // Was man selbst abschickt, will man sehen, auch wenn man gerade weit oben liest
  val sent = remember(h) { intArrayOf(h.pending.size) }
  DisposableEffect(h.lines, h.pending) { if (list.firstVisibleItemIndex <= 1 || h.pending.size > sent[0]) list.requestScrollToItem(0); sent[0] = h.pending.size; onDispose {} }
  val early by remember { derivedStateOf { list.layoutInfo.run { visibleItemsInfo.lastOrNull()?.index ?: 0 } >= list.layoutInfo.totalItemsCount - 6 } }
  LaunchedEffect(early, h.before, r.online) { if (early && h.loaded && h.before > 0uL && r.online) h.more() }
  val link: (String) -> Unit = remember(s.projectId) { { openLink(store, nav, ctx, s.projectId, it) } }
  val waking = s.id in store.starting || s.state == SessionState.STARTING
  // Claude hat nichts mehr zu tun, und die Nachricht steht noch immer nicht da: Dann ist „unterwegs“ nicht mehr wahr
  val still = r.online && !waking && (s.state == SessionState.READY || s.state == SessionState.DONE || s.state == SessionState.WAITING_ANSWER); LaunchedEffect(still, h.pending) { if (still && h.pending.isNotEmpty()) { delay(20_000); h.settled() } }
  Column(modifier.fillMaxSize().imePadding()) {
    Box(Modifier.weight(1f).fillMaxWidth()) {
      LazyColumn(Modifier.fillMaxSize(), list, PaddingValues(top = 16.dp, bottom = 20.dp), reverseLayout = true, horizontalAlignment = Alignment.CenterHorizontally) {
        val col = Modifier.fillMaxWidth().readable().padding(horizontal = 18.dp)
        if (s.state == SessionState.BUSY || s.state == SessionState.SHELL) item("busy") { Row(col.padding(top = 16.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) { ClaudeMark(markOf(s), size = 20.dp); Text(t(stateKey(s)), color = c.ink2, style = Type.second) } }
        items(h.pending.asReversed(), { "p${it.turn.at}" }, { "you" }) { You(it.turn, col, true) }
        items(h.lines, { it.key }, { it.javaClass }) { l ->
          when (l) {
            is Line.You -> You(l.turn, col, false)
            is Line.Lead -> Lead(l.turn, col)
            is Line.Piece -> BlockView(l.block, link, col.padding(top = if (l.block is at.ittrail.werkbank.text.Block.Item) 5.dp else 10.dp))
          }
        }
        if (h.older) item("older") { Text(t("session.olderLoading"), col.padding(vertical = 12.dp), c.ink2, style = Type.second) }
        if (h.lines.isEmpty() && h.pending.isEmpty()) item("none") {
          val said = h.error?.let { t(it) } ?: if (h.loaded) t("session.historyEmpty") else if (r.online) t("session.historyLoading") else t("session.farHistory", "name" to r.pc)
          Text(said, col.padding(vertical = 24.dp), c.ink2)
        }
      }
      if (away) JumpDown(Modifier.align(Alignment.BottomEnd).padding(14.dp)) { scope.launch { if (list.firstVisibleItemIndex > 30) list.scrollToItem(8); list.animateScrollToItem(0) } }
    }
    if (store.uploads.isNotEmpty()) Uploads()
    if (r.work) Composer(s, waking, toTerminal) else Closed(r)
  }
}

@Composable
private fun JumpDown(modifier: Modifier, go: () -> Unit) {
  val c = LocalColors.current
  Box(modifier.size(48.dp).key(c.table, c.line2, false, 8.dp)) { IconButton("down", t("app.toEnd"), go) }
}

private const val FOLD = 1400
/** Was du geschrieben hast. Sehr Langes, etwa eingefügte Protokolle, steht zusammengeklappt. */
@Composable
private fun You(x: Turn, modifier: Modifier, pending: Boolean) {
  val c = LocalColors.current; val res = LocalResources.current; val long = x.text.length > FOLD || x.text.count { it == '\n' } > 24; var open by remember(x) { mutableStateOf(false) }
  Column(modifier.padding(top = 26.dp).background(c.greenLight, RoundedCornerShape(topStart = 4.dp, topEnd = 12.dp, bottomEnd = 12.dp, bottomStart = 12.dp)).padding(start = 16.dp, end = 16.dp, top = 11.dp, bottom = if (long) 4.dp else 13.dp)) {
    val at = if (pending) t("android.onItsWay") else res.dateTime(x.at); if (at.isNotEmpty()) Text(at, Modifier.padding(bottom = 3.dp), c.ink2, style = Type.small)
    SelectionContainer { Text(if (long && !open) x.text.take(FOLD).lineSequence().take(14).joinToString("\n") + " …" else x.text, style = Type.read.copy(fontWeight = FontWeight.Medium)) }
    if (x.images > 0u) Text(t("session.images", "n" to x.images.toInt()), Modifier.padding(top = 3.dp), c.ink2, style = Type.small)
    if (long) TextButton(t(if (open) "sidebar.showLess" else "android.showWhole"), { open = !open }, flush = true)
  }
}
@Composable
private fun Lead(x: Turn, modifier: Modifier) {
  val c = LocalColors.current; val store = LocalStore.current
  Row(modifier.padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
    Text(if (x.tools > 0u) t("session.steps", "n" to x.tools.toInt()) else "Claude", Modifier.weight(1f), c.ink2, style = Type.small)
    if (x.text.isNotBlank()) IconButton("copy", t("app.copyMessage"), { store.copy(x.text) }, tint = c.ink2, size = 17.dp)
  }
}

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
