package at.ittrail.werkbank.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitHorizontalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import at.ittrail.werkbank.kern.ClaudeAccount
import at.ittrail.werkbank.kern.LimitKind
import at.ittrail.werkbank.kern.Part
import at.ittrail.werkbank.kern.PeerStatus
import at.ittrail.werkbank.kern.Shared
import at.ittrail.werkbank.kern.Tokens
import at.ittrail.werkbank.kern.Usage
import at.ittrail.werkbank.kern.UsageLimit
import at.ittrail.werkbank.kern.UsageShare
import at.ittrail.werkbank.state.LocalNav
import at.ittrail.werkbank.state.LocalStore
import at.ittrail.werkbank.state.Place
import at.ittrail.werkbank.state.live
import at.ittrail.werkbank.state.tried
import at.ittrail.werkbank.text.HOUR
import at.ittrail.werkbank.text.LocalNow
import at.ittrail.werkbank.text.Period
import at.ittrail.werkbank.text.Step
import at.ittrail.werkbank.text.count
import at.ittrail.werkbank.text.edges
import at.ittrail.werkbank.text.mark
import at.ittrail.werkbank.text.near
import at.ittrail.werkbank.text.range
import at.ittrail.werkbank.text.section
import at.ittrail.werkbank.text.shortDay
import at.ittrail.werkbank.text.t
import at.ittrail.werkbank.text.ticks
import at.ittrail.werkbank.ui.LocalColors
import at.ittrail.werkbank.ui.Type
import at.ittrail.werkbank.ui.parts.Button
import at.ittrail.werkbank.ui.parts.DayButton
import at.ittrail.werkbank.ui.parts.Divider
import at.ittrail.werkbank.ui.parts.Empty
import at.ittrail.werkbank.ui.parts.Icon
import at.ittrail.werkbank.ui.parts.Note
import at.ittrail.werkbank.ui.parts.Page
import at.ittrail.werkbank.ui.parts.Segments
import at.ittrail.werkbank.ui.parts.Text
import at.ittrail.werkbank.ui.parts.Token
import at.ittrail.werkbank.ui.parts.bigText
import at.ittrail.werkbank.ui.parts.raised
import at.ittrail.werkbank.ui.parts.sunk
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

/** Ab hier wird es eng: gelb, wie alles, was den Menschen braucht */
private const val TIGHT = 80.0
/** Schmaler als etwa 5 dp trifft kein Finger einen Balken */
private const val MAX_BARS = 60
private val LimitKind.key get() = if (this == LimitKind.FIVE_HOURS) "usage.fiveHour" else "usage.sevenDay"
/** Abgerundet: 100 % steht erst da, wenn nichts mehr geht */
private val UsageLimit.percent get() = floor(used).toInt()
@Composable private fun nameOf(a: ClaudeAccount) = a.name.ifEmpty { a.plan }.ifEmpty { t("usage.account") }

/* ---------------------------------------------------------------- Zeile auf der Tafel */

/** Das Konto, das seinem Limit am nächsten ist. Ohne Limits steht hier nichts. */
@Composable
fun LimitLine() {
  val a = live(Part.USAGE, LocalNow.current) { accounts() }; val top = a.firstOrNull() ?: return; val nav = LocalNav.current; val c = LocalColors.current; val open = t("usage.open")
  val said = listOf(if (a.size > 1) nameOf(top) else "") + top.limits.map { t("usage.meter", "limit" to t(it.kind.key), "n" to it.percent) }
  Column(Modifier.fillMaxWidth().clickable(onClickLabel = open, role = Role.Button) { nav.open(Place.Usage) }.semantics(mergeDescendants = true) { contentDescription = said.filter(String::isNotEmpty).joinToString() }) {
    FlowRow(Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(horizontal = 16.dp, vertical = 8.dp).clearAndSetSemantics { }, Arrangement.spacedBy(16.dp), Arrangement.spacedBy(4.dp, Alignment.CenterVertically), itemVerticalAlignment = Alignment.CenterVertically) {
      Icon("chart", size = 18.dp, tint = c.ink2)
      if (a.size > 1) Text(nameOf(top), style = Type.button)
      // Bleibt für den Balken kein Platz, bekommt jedes Limit seine eigene Zeile. Gerechnet mit kleiner Schrift, denn große Werte vergrößert Android kaum noch.
      for (l in top.limits) Row(Modifier.weight(1f).widthIn(min = with(LocalDensity.current) { 10.sp.toDp() * 15 }), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
        Text(t(l.kind.key), color = c.ink2, style = Type.small); Percent(l, Type.sub); Meter(l, Modifier.weight(1f).widthIn(min = 24.dp), 6.dp)
      }
    }
    Divider()
  }
}
@Composable
private fun Percent(l: UsageLimit, style: androidx.compose.ui.text.TextStyle) {
  val c = LocalColors.current; val tight = l.used >= TIGHT
  Text("${l.percent} %", if (tight) Modifier.background(c.sign, RoundedCornerShape(5.dp)).padding(horizontal = 6.dp, vertical = 1.dp) else Modifier, if (tight) c.onSign else c.ink, style = style, softWrap = false, maxLines = 1)
}
@Composable
private fun Meter(l: UsageLimit, modifier: Modifier, high: Dp = 9.dp) {
  val c = LocalColors.current; val own = Color(c.set.eigen); val part = (l.used / 100).coerceIn(0.0, 1.0).toFloat(); val tight = l.used >= TIGHT
  Canvas(modifier.heightIn(high, high)) {
    val r = CornerRadius(size.height / 2); drawRoundRect(c.table3, cornerRadius = r); if (part <= 0f) return@Canvas
    val w = Size(maxOf(size.height, size.width * part), size.height); drawRoundRect(if (tight) c.signLow else own, size = w, cornerRadius = r)
    if (tight) { val px = 1.dp.toPx(); drawRoundRect(c.sign, Offset(px, px), Size(w.width - 2 * px, w.height - 2 * px), r) }
  }
}

/* ---------------------------------------------------------------- Seite */

private class Shown(val usage: Usage, val edges: List<Long>, val step: Step)
private enum class By(val key: String) { Projects("usage.projects"), Sessions("usage.sessions"), Models("usage.models"), Time("usage.bars") }

@Composable
fun UsageScreen() {
  val store = LocalStore.current; val now = LocalNow.current; val res = LocalResources.current
  val peers = live(Part.PEERS) { peers() }.filter { it.status != PeerStatus.REMOVED && it.granted?.projects != Shared.NOTHING }; val accounts = live(Part.USAGE, now) { accounts() }
  var period by rememberSaveable { mutableStateOf(Period.Days7) }; var wish by rememberSaveable { mutableStateOf<Step?>(null) }; var by by rememberSaveable { mutableStateOf(By.Projects) }
  var from by rememberSaveable { mutableLongStateOf(0) }; var to by rememberSaveable { mutableLongStateOf(0) }; var pick by rememberSaveable { mutableStateOf<String?>(null) }; var since by rememberSaveable { mutableLongStateOf(0) }
  val pc = pick?.takeIf { p -> peers.any { it.id == p } }
  // Die Grenzen ändern sich nur mit der Stunde, nicht mit jedem Takt der Uhr
  val hour = now / HOUR
  val range = remember(period, since, from, to, hour) { period.range(now, since, if (from > 0) from to to else null) }
  val can = remember(range) { Step.entries.mapNotNull { s -> edges(range.first, range.second, s, MAX_BARS + 1)?.takeIf { it.size > 2 }?.let { s to it } } }
  // Von selbst die feinste Einteilung, bei der noch Luft zwischen den Balken bleibt
  val step = can.firstOrNull { it.first == wish }?.first ?: can.firstOrNull { it.second.size <= 32 }?.first ?: can.lastOrNull()?.first ?: Step.Hour
  val at = remember(range, can, step) { can.firstOrNull { it.first == step }?.second ?: listOf(range.first, range.second) }

  var shown by remember { mutableStateOf<Shown?>(null) }; var failed by remember { mutableStateOf(false) }; val life = LocalLifecycleOwner.current.lifecycle; val client = store.client; val online = peers.map { it.id to it.status }
  LaunchedEffect(client, pc, at, online) {
    if (client == null) return@LaunchedEffect
    // Nur solange jemand hinsieht: oft, bis alles gelesen ist, dann jede Minute
    life.repeatOnLifecycle(Lifecycle.State.STARTED) {
      while (true) {
        val u = tried { client.usage(pc, at) }.getOrNull(); failed = u == null
        if (u != null) { shown = Shown(u, at, step); if (u.since > 0) since = u.since }
        delay(if (u != null && u.ready < 1) 3_000 else 60_000)
      }
    }
  }
  Page(t("usage.title")) {
    if (peers.isEmpty()) { Empty(t("app.noPeers"), t("usage.noPc")); return@Page }
    val x = shown; val u = x?.usage; val fresh = x != null && x.edges == at
    val rows = remember(x, by, res) { rows(x, by, res) }; val most = maxOf(1L, rows.maxOfOrNull { it.sum.output } ?: 1L)
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(top = 4.dp, bottom = 28.dp + WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom).asPaddingValues().calculateBottomPadding())) {
      item("limits") { SectionHead(t("usage.limits")) }
      if (accounts.isEmpty()) item("no-limits") { Text(t("usage.limitsNone"), SIDE, LocalColors.current.ink2, style = Type.second) }
      items(accounts, { "account-${it.id}" }) { Account(it, now) }
      item("tokens") { SectionHead(t("usage.tokens")) }
      item("period") {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          Chips(t("usage.period"), Period.entries.map { it to t(it.key) }, period) { if (it == Period.Free && from == 0L) { from = range.first; to = range.second - 1 }; period = it }
          if (period == Period.Free) FlowRow(SIDE, Arrangement.spacedBy(10.dp), Arrangement.spacedBy(6.dp)) { val today = Instant.ofEpochMilli(now).atZone(ZoneId.systemDefault()).toLocalDate(); val past = { d: LocalDate -> !d.isAfter(today) }; DayButton(t("usage.from"), from, past) { from = it }; DayButton(t("usage.to"), to, past) { to = it } }
          if (peers.size > 1) Chips("PC", listOf<Pair<String?, String>>(null to t("usage.allPcs")) + peers.map { it.id to it.name }, pc) { pick = it }
          if (can.size > 1) Column(SIDE) { Text(t("usage.step"), Modifier.padding(bottom = 6.dp), LocalColors.current.ink2, style = Type.small); Segments(can.map { it.first to t(it.first.key) }, step, { wish = it }) }
        }
      }
      if (u == null) item("wait") { Text(t(if (failed) "remote.errFailed" else "usage.loading"), SIDE.padding(vertical = 18.dp).semantics { liveRegion = LiveRegionMode.Polite }, LocalColors.current.ink2) }
      else {
        val notes = (if (u.ready < 1) listOf(res.t("usage.reading", "n" to floor(u.ready * 100).toInt())) else emptyList()) + u.notes.map { res.t(it) }
        if (notes.isNotEmpty()) item("notes") { Note(notes.joinToString("\n"), SIDE.padding(top = 12.dp)) }
        val some = u.sum.output + u.sum.input + u.sum.cacheRead + u.sum.cacheWrite > 0
        if (some) {
          item("sum") { Figures(u.sum) }
          if (u.bars.size > 1) item("chart") { Chart(x, now) }
          item("by") { Box(SIDE.padding(top = 20.dp, bottom = 6.dp)) { Segments((if (u.bars.size > 1) By.entries else By.entries - By.Time).map { it to t(it.key) }, if (by == By.Time && u.bars.size < 2) By.Projects else by, { by = it }) } }
          items(rows, { "row-${by.name}-${it.key}" }) { Share(it, most) }
          if (by == By.Sessions) item("sessions-note") { Text(t("usage.sessionsNote"), SIDE.padding(top = 10.dp), LocalColors.current.ink2, style = Type.small) }
        } else if (fresh && u.ready >= 1) item("none") { Text(t("usage.nothing"), SIDE.padding(vertical = 18.dp), LocalColors.current.ink2) }
      }
      item("foot") { Text((if (since > 0) t("usage.since", "when" to res.shortDay(since, year = true)) + " " else "") + t("usage.noConvert"), SIDE.padding(top = 18.dp), LocalColors.current.ink2, style = Type.small) }
    }
  }
}
private val SIDE = Modifier.padding(horizontal = 16.dp).widthIn(max = 760.dp)

/** Ein Claude-Konto: wie viel verbraucht ist und wann es neu beginnt */
@Composable
private fun Account(a: ClaudeAccount, now: Long) {
  val c = LocalColors.current; val res = LocalResources.current; val name = nameOf(a); val at = a.limits.maxOf { it.at }
  Column(SIDE.fillMaxWidth().padding(vertical = 8.dp).background(c.table2, RoundedCornerShape(8.dp)).padding(14.dp), Arrangement.spacedBy(12.dp)) {
    FlowRow(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) { Text(name, Modifier.alignByBaseline(), style = Type.head); if (a.plan.isNotEmpty() && a.plan != name) Text(a.plan, Modifier.alignByBaseline(), c.ink2, style = Type.second) }
    for (l in a.limits) Column(Modifier.fillMaxWidth().semantics(mergeDescendants = true) { }, Arrangement.spacedBy(5.dp)) {
      Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) { Text(t(l.kind.key), Modifier.weight(1f)); Percent(l, Type.head) }
      Meter(l, Modifier.fillMaxWidth())
      Text(t("usage.resetsLong", "when" to res.near(l.resets, now)), color = c.ink2, style = Type.small)
    }
    Text(listOfNotNull(if (a.pcs.isEmpty()) null else t("usage.usedOn", "list" to a.pcs.joinToString()), t("usage.asOf", "when" to if (now - at < 90_000) t("time.now") else res.near(at, now))).joinToString("\n"), color = c.ink2, style = Type.small)
  }
}

/** Eine von vielen Möglichkeiten in einer Zeile, die sich schieben lässt. Bei großer Schrift bricht sie um. */
@Composable
private fun <T> Chips(label: String, options: List<Pair<T, String>>, value: T, pick: (T) -> Unit) {
  val c = LocalColors.current
  val all = @Composable { for ((v, text) in options) { val on = v == value
    Box(Modifier.heightIn(min = 48.dp).padding(vertical = 3.dp).then(if (on) Modifier.raised(c.green, c.dark, 7.dp) else Modifier.sunk(c.table3, 7.dp)).clip(RoundedCornerShape(7.dp)).selectable(on, role = Role.RadioButton) { pick(v) }.padding(horizontal = 14.dp), Alignment.Center) {
      Text(text, color = if (on) c.onGreen else c.ink, style = Type.button.copy(fontWeight = if (on) Type.button.fontWeight else null))
    }
  } }
  val group = Modifier.selectableGroup().semantics { contentDescription = label }
  if (bigText) FlowRow(group.padding(horizontal = 16.dp), Arrangement.spacedBy(7.dp)) { all() }
  else Row(group.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp), Arrangement.spacedBy(7.dp)) { all() }
}

@Composable
private fun Figures(x: Tokens) {
  val c = LocalColors.current; val res = LocalResources.current
  FlowRow(SIDE.fillMaxWidth().padding(top = 16.dp), Arrangement.spacedBy(26.dp), Arrangement.spacedBy(12.dp)) {
    @Composable fun one(name: String, n: Long, big: Boolean = false, more: String? = null) = Column(Modifier.semantics(mergeDescendants = true) { }) {
      Text(name, color = c.ink2, style = Type.small); Text(res.count(n), style = if (big) Type.huge else Type.head); if (more != null) Text(more, color = c.ink2, style = Type.small)
    }
    one(t("usage.out"), x.output, true); one(t("usage.agents"), x.agents, more = if (x.output > 0) t("usage.agentsShare", "n" to (x.agents * 100.0 / x.output).roundToInt()) else null)
    one(t("usage.input"), x.input); one(t("usage.read"), x.cacheRead); one(t("usage.write"), x.cacheWrite)
  }
}

/* ---------------------------------------------------------------- Balken */

/** Ausgabe je Abschnitt, unten die Sitzungen selbst, darauf ihre Agents. Tippen oder Ziehen nennt einen Balken. Wer nur hört, findet dieselben Zahlen unter „Zeit“. */
@Composable
private fun Chart(x: Shown, now: Long) {
  val c = LocalColors.current; val res = LocalResources.current; val own = Color(c.set.eigen); val byAgents = Color(c.set.agents); val bars = x.usage.bars; val n = bars.size; var pick by remember(x.edges) { mutableIntStateOf(-1) }
  val lines = remember(bars) { ticks(bars.maxOf { it.output }) }; val ruler = rememberTextMeasurer(); val small = Type.small.copy(color = c.ink2)
  val peak = bars.indices.maxBy { bars[it].output }; fun said(i: Int) = res.t("usage.barSaid", "when" to res.section(x.edges[i], x.edges[i + 1], x.step), "n" to res.count(bars[i].output), "agents" to res.count(bars[i].agents))
  val label = "${t("usage.chart")}. ${t("usage.peak")}: ${said(peak)}"
  Column(SIDE.fillMaxWidth().padding(top = 18.dp)) {
    // Der gewählte Balken steht hier statt daneben: Unter dem Finger läse ihn niemand
    Box(Modifier.heightIn(min = 40.dp), Alignment.CenterStart) {
      if (pick in bars.indices) Text(said(pick), Modifier.semantics { liveRegion = LiveRegionMode.Polite }, style = Type.second)
      else FlowRow(horizontalArrangement = Arrangement.spacedBy(16.dp)) { Key(own, t("usage.own")); Key(byAgents, t("usage.byAgents")) }
    }
    Canvas(Modifier.fillMaxWidth().heightIn(210.dp, 210.dp).semantics { contentDescription = label }.pointerInput(n) {
      fun at(px: Float) = (px / size.width * n).toInt().coerceIn(0, n - 1)
      awaitEachGesture {
        val down = awaitFirstDown(); val i = at(down.position.x)
        // Senkrecht gehört der Finger der Seite, waagrecht den Balken
        val drag = awaitHorizontalTouchSlopOrCancellation(down.id) { change, _ -> change.consume(); pick = at(change.position.x) }
        if (drag != null) horizontalDrag(drag.id) { it.consume(); pick = at(it.position.x) }
        else if (currentEvent.changes.none { it.pressed } && currentEvent.changes.none { it.isConsumed }) pick = if (pick == i) -1 else i
      }
    }) {
      val foot = ruler.measure("0", small).size.height + 8.dp.toPx(); val head = ruler.measure("0", small).size.height + 2.dp.toPx(); val base = size.height - foot; val high = base - head; val top = lines.last().toFloat()
      fun y(v: Float) = base - high * v / top
      for (v in lines) { val at = y(v.toFloat()); drawLine(if (v == 0L) c.line2 else c.line, Offset(0f, at), Offset(size.width, at), 1.dp.toPx()) }
      val slot = size.width / n; val wide = (slot - 2.dp.toPx()).coerceIn(1f, 26.dp.toPx()); val gap = 2.dp.toPx(); val round = CornerRadius(minOf(4.dp.toPx(), wide / 2))
      if (pick in bars.indices) drawRect(c.ink.copy(alpha = .09f), Offset(slot * pick, head), Size(slot, high))
      for ((i, b) in bars.withIndex()) {
        if (b.output <= 0) continue
        val left = slot * i + (slot - wide) / 2; val mine = b.output - b.agents; val mid = y(mine.toFloat())
        fun piece(from: Float, till: Float, color: Color, last: Boolean) { val t = minOf(from, till - 1.dp.toPx()); if (last && till - t > round.y) drawPath(Path().apply { addRoundRect(RoundRect(Rect(left, t, left + wide, till), round, round)) }, color) else drawRect(color, Offset(left, t), Size(wide, till - t)) }
        if (mine > 0) piece(mid, base, own, b.agents <= 0)
        if (b.agents > 0) piece(y(b.output.toFloat()), if (mine > 0) mid - gap else base, byAgents, true)
      }
      // Zahlen über der Linie, links in der Fläche: So bleibt den Balken am schmalen Handy die ganze Breite
      for (v in lines.drop(1)) { val m = ruler.measure(res.count(v), small); val at = y(v.toFloat()) - m.size.height; drawRect(c.table.copy(alpha = .75f), Offset(0f, at), Size(m.size.width + 4.dp.toPx(), m.size.height.toFloat())); drawText(m, topLeft = Offset(0f, at)) }
      // So viele Marken, wie ohne Gedränge Platz haben, gerechnet vom Ende
      val texts = bars.indices.map { res.mark(x.edges[it], x.step, n) }; val need = texts.maxOf { ruler.measure(it, small).size.width } + 12.dp.toPx(); val every = maxOf(1, kotlin.math.ceil(need / slot).toInt())
      for (i in bars.indices) if ((n - 1 - i) % every == 0) { val m = ruler.measure(texts[i], small); drawText(m, topLeft = Offset((slot * (i + .5f) - m.size.width / 2).coerceIn(0f, size.width - m.size.width), base + 6.dp.toPx())) }
    }
  }
}
@Composable
private fun Key(color: Color, text: String) = Row(horizontalArrangement = Arrangement.spacedBy(7.dp), verticalAlignment = Alignment.CenterVertically) { Box(Modifier.size(12.dp).background(color, RoundedCornerShape(3.dp))); Text(text, color = LocalColors.current.ink2, style = Type.small) }

/* ---------------------------------------------------------------- Aufteilung */

private class Row_(val key: String, val name: String, val sum: Tokens, val project: String? = null, val to: Place? = null)
private fun rows(x: Shown?, by: By, res: android.content.res.Resources): List<Row_> {
  val u = x?.usage ?: return emptyList(); fun name(s: UsageShare) = s.name.ifEmpty { res.t("usage.noProject") }
  return when (if (by == By.Time && u.bars.size < 2) By.Projects else by) {
    By.Projects -> u.projects.map { Row_(it.id, name(it), it.sum, it.id, if (it.id.isEmpty()) null else Place.OfProject(it.id)) }
    By.Sessions -> u.sessions.map { Row_(it.id, it.name, it.sum, it.projectId, Place.OfSession(it.id)) }
    By.Models -> u.models.map { Row_(it.id, it.name, it.sum) }
    By.Time -> u.bars.indices.reversed().filter { u.bars[it].output > 0 }.map { Row_("${x.edges[it]}", res.section(x.edges[it], x.edges[it + 1], x.step), u.bars[it]) }
  }
}
@Composable
private fun Share(r: Row_, most: Long) {
  val c = LocalColors.current; val res = LocalResources.current; val nav = LocalNav.current; val own = Color(c.set.eigen)
  val p = r.project?.let { id -> live(Part.SESSIONS, id) { project(id) } }; val to = r.to?.takeIf { p != null }
  Column(Modifier.fillMaxWidth().widthIn(max = 792.dp).then(if (to != null) Modifier.clickable(role = Role.Button) { nav.open(to) } else Modifier.semantics(mergeDescendants = true) { }).padding(start = 16.dp, end = 16.dp, top = 10.dp)) {
    Row(Modifier.fillMaxWidth().heightIn(min = 28.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
      if (p != null) Token(p, 26.dp)
      Text(r.name, Modifier.weight(1f), style = Type.strong); Text(res.count(r.sum.output), style = Type.sub)
    }
    Canvas(Modifier.fillMaxWidth().padding(top = 6.dp).heightIn(5.dp, 5.dp)) { val w = size.width * r.sum.output / most; if (w > 0) drawRoundRect(own, size = Size(maxOf(w, size.height), size.height), cornerRadius = CornerRadius(size.height / 2)) }
    Text(t("usage.sub", "agents" to res.count(r.sum.agents), "input" to res.count(r.sum.input), "read" to res.count(r.sum.cacheRead), "write" to res.count(r.sum.cacheWrite)), Modifier.padding(top = 5.dp, bottom = 10.dp), c.ink2, style = Type.small)
    Divider()
  }
}
