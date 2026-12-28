package at.ittrail.werkbank.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.AnchoredDraggableState
import androidx.compose.foundation.gestures.DraggableAnchors
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.anchoredDraggable
import androidx.compose.foundation.gestures.animateTo
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.collapse
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.expand
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import at.ittrail.werkbank.kern.Project
import at.ittrail.werkbank.kern.Session
import at.ittrail.werkbank.kern.SessionState
import at.ittrail.werkbank.state.LocalNav
import at.ittrail.werkbank.state.LocalStore
import at.ittrail.werkbank.state.Place
import at.ittrail.werkbank.state.park
import at.ittrail.werkbank.state.rights
import at.ittrail.werkbank.text.LocalNow
import at.ittrail.werkbank.text.age
import at.ittrail.werkbank.text.need
import at.ittrail.werkbank.text.spokenAge
import at.ittrail.werkbank.text.state
import at.ittrail.werkbank.text.t
import at.ittrail.werkbank.ui.parts.Act
import at.ittrail.werkbank.ui.parts.ClaudeMark
import at.ittrail.werkbank.ui.parts.Dim
import at.ittrail.werkbank.ui.parts.Ellipsis
import at.ittrail.werkbank.ui.parts.Icon
import at.ittrail.werkbank.ui.parts.LocalWide
import at.ittrail.werkbank.ui.parts.Menu
import at.ittrail.werkbank.ui.parts.Text
import at.ittrail.werkbank.ui.parts.Token
import at.ittrail.werkbank.ui.parts.bigText
import at.ittrail.werkbank.ui.parts.faded
import at.ittrail.werkbank.ui.parts.markOf
import at.ittrail.werkbank.ui.parts.titleLines
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

/**
 * Macht aus einer Fläche einen Eintrag: Tippen öffnet, Halten oder die rechte Maustaste zeigt das Menü. TalkBack liest `spoken` als einen Satz und
 * bietet dieselben Handgriffe als Aktionen an.
 */
@Composable
fun Entry(spoken: String, open: () -> Unit, modifier: Modifier = Modifier, acts: List<Act?> = emptyList(), chosen: Boolean? = null, cargo: Cargo? = null, content: @Composable () -> Unit) {
  var menu by remember { mutableStateOf<DpOffset?>(null) }; var height by remember { mutableStateOf(0) }; val d = LocalDensity.current
  val right = if (acts.isEmpty()) Modifier else Modifier.pointerInput(Unit) {
    awaitPointerEventScope { while (true) { val e = awaitPointerEvent(PointerEventPass.Initial); if (e.type == PointerEventType.Press && e.buttons.isSecondaryPressed) { val p = e.changes[0]; p.consume(); menu = with(d) { DpOffset(p.position.x.toDp(), (p.position.y - height).toDp()) } } } }
  }
  Box(modifier.onSizeChanged { height = it.height }.then(right).cargo(cargo.takeIf { LocalWide.current }) { menu = null }
    .combinedClickable(onClick = open, role = Role.Button, onLongClick = if (acts.isEmpty()) null else ({ menu = DpOffset(24.dp, 0.dp) }), onLongClickLabel = if (acts.isEmpty()) null else t("project.actions"))
    .semantics(mergeDescendants = true) { contentDescription = spoken; if (chosen != null) selected = chosen; customActions = acts.filterNotNull().map { a -> CustomAccessibilityAction(a.label) { a.run(); true } } }) {
    Box(Modifier.clearAndSetSemantics { }) { content() }
    if (acts.isNotEmpty()) Menu(menu != null, { menu = null }, acts, menu ?: DpOffset.Zero)
  }
}

/** Der Eintrag klappt etwas auf: TalkBack sagt, ob es offen ist, und bietet das Gegenteil an. */
fun Modifier.foldable(open: Boolean, flip: () -> Unit): Modifier = semantics { if (open) collapse { flip(); true } else expand { flip(); true } }

/** Wischen nach links legt die zwei häufigsten Handgriffe frei. */
@Composable
private fun Swipe(acts: List<Act>, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
  if (acts.isEmpty()) { Box(modifier) { content() }; return }
  val c = LocalColors.current; val scope = rememberCoroutineScope(); val each = if (bigText) 116.dp else 84.dp; val px = with(LocalDensity.current) { (each * acts.size).toPx() }
  val drag = remember(px) { AnchoredDraggableState(false, DraggableAnchors { false at 0f; true at -px }) }
  val open by remember(drag) { derivedStateOf { drag.requireOffset() < 0f } }
  Box(modifier.anchoredDraggable(drag, Orientation.Horizontal)) {
    // Erst zu sehen, wenn gewischt wird; TalkBack hat dafür die Aktionen der Zeile
    if (open) Row(Modifier.matchParentSize().background(c.table3).clearAndSetSemantics { }, Arrangement.End) {
      for (a in acts) Column(Modifier.width(each).fillMaxHeight().combinedClickable { scope.launch { drag.animateTo(false) }; a.run() }.padding(4.dp), Arrangement.spacedBy(4.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) { Icon(a.icon ?: "dots", size = 20.dp, tint = c.ink); Text(a.label, color = c.ink, style = Type.small, maxLines = 2, textAlign = androidx.compose.ui.text.style.TextAlign.Center) }
    }
    Box(Modifier.offset { IntOffset(drag.requireOffset().roundToInt(), 0) }.background(c.table)) { content() }
  }
}

/** Eine Sitzung in einer Liste: Marke, Zeichen, Titel, was los ist oder der letzte Prompt, Alter. */
@Composable
fun SessionRow(s: Session, p: Project?, modifier: Modifier = Modifier, token: Boolean = true, chosen: Boolean? = null, open: (() -> Unit)? = null) {
  val store = LocalStore.current; val nav = LocalNav.current; val res = LocalResources.current; val now = LocalNow.current; val wide = LocalWide.current; val c = LocalColors.current; val r = rights(s.id)
  val go = open ?: { nav.open(Place.OfSession(s.id)) }; var menu by remember { mutableStateOf(false) }
  val acts = remember(s, r, wide, res) { sessionActs(store, nav, res, s, r, wide) }
  val quick = remember(s, r, res) {
    listOfNotNull(
      if (r.work && s.attention != null) Act(res.t("app.seen"), "eye") { store.act { seen(s.id) } } else if (r.work && s.live?.here == true) Act(res.t("menus.park"), "park") { store.park(listOf(s)) } else null,
      if (acts.isEmpty()) null else Act(res.t("android.more"), "dots") { menu = true },
    )
  }
  val line = if (s.state == SessionState.PARKED || s.state == SessionState.BUSY || s.state == SessionState.READY) s.lastPrompt.ifBlank { res.state(s, now) } else res.state(s, now)
  val spoken = listOf(s.title, p?.name.orEmpty(), res.state(s, now, p), res.spokenAge(s.lastActivity, now)).filter { it.isNotEmpty() }.joinToString()
  Swipe(quick, modifier) {
    Entry(spoken, go, acts = acts, chosen = chosen, cargo = if (open == null) Cargo(s.title, Place.OfSession(s.id)) else null) {
      Row(Modifier.fillMaxWidth().then(if (chosen == true) Modifier.background(c.greenLight) else Modifier).heightIn(min = 64.dp).padding(horizontal = 16.dp, vertical = 10.dp), Arrangement.spacedBy(13.dp), Alignment.CenterVertically) {
        val away = p?.offline == true; if (token) Token(p, 36.dp, Modifier.faded(away))
        Dim(away) { RowText(s, line, res.age(s.lastActivity, now), if (s.attention != null && s.state != SessionState.PARKED && !away) c.ink else c.ink2, c.ink2, Modifier.weight(1f)) }
      }
    }
    Menu(menu, { menu = false }, acts, DpOffset(24.dp, 0.dp))
  }
}
@Composable
private fun RowText(s: Session, line: String, age: String, second: Color, quiet: Color, modifier: Modifier) {
  val big = bigText
  Column(modifier) {
    Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
      // Zeichen und Alter gehören zur ersten Zeile des Titels
      Box(Modifier.height(with(LocalDensity.current) { Type.strong.lineHeight.toDp() }), Alignment.Center) { ClaudeMark(markOf(s), size = 18.dp) }
      Ellipsis(s.title, Modifier.weight(1f).alignByBaseline(), Type.strong, lines = titleLines)
      if (!big) Text(age, Modifier.alignByBaseline(), quiet, style = Type.small)
    }
    Ellipsis(line, Modifier.padding(top = 1.dp), Type.second, second, if (big) 2 else 1)
    if (big) Text(age, color = quiet, style = Type.small)
  }
}

/** Kopf des gelben Schilds, mit der Zahl derer, die warten */
@Composable
fun NeedHead(n: Int, style: TextStyle = Type.head) {
  val c = LocalColors.current
  Row(Modifier.padding(horizontal = 9.dp, vertical = 6.dp).semantics(mergeDescendants = true) { heading() }, Arrangement.spacedBy(8.dp)) { Text(t("common.needsYou"), Modifier.alignByBaseline(), c.onSign, style = style); Text("$n", Modifier.alignByBaseline(), c.onSign2, style = Type.sub) }
}
/** Zeile im gelben Schild */
@Composable
fun NeedRow(s: Session, p: Project?, modifier: Modifier = Modifier, tight: Boolean = false) {
  val store = LocalStore.current; val nav = LocalNav.current; val res = LocalResources.current; val now = LocalNow.current; val wide = LocalWide.current; val c = LocalColors.current; val r = rights(s.id)
  val acts = remember(s, r, wide, res) { sessionActs(store, nav, res, s, r, wide) }; val at = s.attention?.at ?: s.lastActivity
  Entry(listOf(s.title, p?.name.orEmpty(), res.state(s, now, p), res.spokenAge(at, now)).filter { it.isNotEmpty() }.joinToString(), { nav.open(Place.OfSession(s.id)) }, modifier.clip(RoundedCornerShape(6.dp)), acts, cargo = Cargo(s.title, Place.OfSession(s.id))) {
    Row(Modifier.fillMaxWidth().heightIn(min = if (tight) 48.dp else 56.dp).padding(horizontal = 9.dp, vertical = 6.dp), Arrangement.spacedBy(11.dp), Alignment.CenterVertically) {
      Token(p, if (tight) 26.dp else 34.dp)
      androidx.compose.runtime.CompositionLocalProvider(androidx.compose.material3.LocalContentColor provides c.onSign) {
        val big = bigText
        Column(Modifier.weight(1f)) { Ellipsis(s.title, style = Type.strong, color = c.onSign, lines = titleLines); Text(res.need(s, now), color = c.onSign2, style = Type.second); if (big) Text(res.age(at, now), color = c.onSign2, style = Type.small) }
        if (!big) Text(res.age(at, now), color = c.onSign2, style = Type.small)
      }
    }
  }
}
