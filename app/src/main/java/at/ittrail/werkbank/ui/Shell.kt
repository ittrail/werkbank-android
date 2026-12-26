package at.ittrail.werkbank.ui

import android.content.pm.ActivityInfo
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.core.SeekableTransitionState
import androidx.compose.animation.core.rememberTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.SaveableStateHolder
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.LifecycleStartEffect
import at.ittrail.werkbank.kern.PairStep
import at.ittrail.werkbank.kern.Part
import at.ittrail.werkbank.state.Entry
import at.ittrail.werkbank.state.LocalNav
import at.ittrail.werkbank.state.LocalStore
import at.ittrail.werkbank.state.Nav
import at.ittrail.werkbank.state.Pane
import at.ittrail.werkbank.state.Place
import at.ittrail.werkbank.state.live
import at.ittrail.werkbank.state.phrase
import at.ittrail.werkbank.text.LocalNow
import at.ittrail.werkbank.text.t
import at.ittrail.werkbank.ui.parts.Frame
import at.ittrail.werkbank.ui.parts.Icon
import at.ittrail.werkbank.ui.parts.LocalBeat
import at.ittrail.werkbank.ui.parts.LocalFrame
import at.ittrail.werkbank.ui.parts.LocalPeerColors
import at.ittrail.werkbank.ui.parts.LocalWide
import at.ittrail.werkbank.ui.parts.OnLacquer
import at.ittrail.werkbank.ui.parts.Text
import at.ittrail.werkbank.ui.parts.TextButton
import at.ittrail.werkbank.ui.parts.Toasts
import at.ittrail.werkbank.ui.parts.bigText
import at.ittrail.werkbank.ui.parts.lacquer
import at.ittrail.werkbank.ui.parts.rememberBeat
import at.ittrail.werkbank.ui.parts.roomWide
import at.ittrail.werkbank.ui.parts.short
import at.ittrail.werkbank.ui.parts.tight
import at.ittrail.werkbank.ui.screens.AssetScreen
import at.ittrail.werkbank.ui.screens.Badge
import at.ittrail.werkbank.ui.screens.BoardScreen
import at.ittrail.werkbank.ui.screens.ConnectionsScreen
import at.ittrail.werkbank.ui.screens.JoinScreen
import at.ittrail.werkbank.ui.screens.LicencesScreen
import at.ittrail.werkbank.ui.screens.LocalPages
import at.ittrail.werkbank.ui.screens.LocalSaver
import at.ittrail.werkbank.ui.screens.MeetingScreen
import at.ittrail.werkbank.ui.screens.Pages
import at.ittrail.werkbank.ui.screens.Palette
import at.ittrail.werkbank.ui.screens.ProjectScreen
import at.ittrail.werkbank.ui.screens.ProjectsScreen
import at.ittrail.werkbank.ui.screens.SearchScreen
import at.ittrail.werkbank.ui.screens.SessionScreen
import at.ittrail.werkbank.ui.screens.SettingsScreen
import at.ittrail.werkbank.ui.screens.ShellScreen
import at.ittrail.werkbank.ui.screens.Sidebar
import at.ittrail.werkbank.ui.screens.UsageScreen
import at.ittrail.werkbank.ui.screens.WebScreen
import at.ittrail.werkbank.ui.screens.WelcomeScreen
import at.ittrail.werkbank.ui.screens.rememberSaver
import at.ittrail.werkbank.ui.sheets.Sheets
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Ab hier passt die Aufteilung des Desktops: links die Leiste, rechts die Arbeitsfläche */
private val WIDE = 700.dp
/** Ein quer gehaltenes Handy braucht mehr: Neben der Leiste sollen Titel, Reiter und Knöpfe einer Sitzung in eine Zeile passen */
private val FLAT = 840.dp
private val TWO = 900.dp

@Composable
fun Shell(nav: Nav) {
  val store = LocalStore.current; val peers = live(Part.PEERS) { peers() }; val pairing = live(Part.PAIRING) { pairing() }; val sessions = live(Part.SESSIONS) { projects() }
  var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
  LifecycleResumeEffect(Unit) { now = System.currentTimeMillis(); onPauseOrDispose { } }
  Low(tight); Shortcuts(nav)
  LaunchedEffect(store.tick(Part.SESSIONS)) { while (true) { now = System.currentTimeMillis(); delay(30_000) } }
  // Mit nur einem PC sagte der Punkt an jeder Marke dasselbe
  val colors = remember(peers) { if (peers.size > 1) peers.associate { it.id to it.color } else emptyMap() }
  // Beim Vergleichen der Ziffern zählt nichts anderes, auch wenn die Kopplung über einen Link in einer Nachricht begann
  LaunchedEffect(pairing?.step) { if (pairing != null && pairing.step != PairStep.CONNECTING && nav.panes.none { it.top.place == Place.Join }) nav.open(Place.Join) }
  // Getipptes kam nicht an, und wer es tippte, ist schon woanders: Am Terminal sähe es niemand
  LaunchedEffect(store) {
    store.astray.collect { x ->
      // Ohne Verbindung ist nicht bekannt, zu welcher Sitzung es gehört. Dann bleibt der Satz ohne Knopf, und am Terminal steht er, sobald der PC wieder da ist.
      val s = withContext(Dispatchers.Default) { store.client?.sessions()?.firstOrNull { it.ptyId == x.id() } }
      if (x.id() in store.facing) return@collect
      store.say(if (x.maybeArrived()) x.why() else phrase("app.unsent"), true, s?.let { phrase("app.toTerminal") }) { s?.let { nav.open(Place.OfSession(it.id)) } }
    }
  }
  // Auch eine Hälfte, die gerade keinen Platz hat, soll so wiederkommen, wie sie war: derselbe Reiter, dieselbe Stelle
  val kept = rememberSaveableStateHolder(); val open = nav.panes.flatMap { p -> p.stack.map { p.keep(it) } }.toSet(); val seen = remember { HashSet<String>() }
  LaunchedEffect(open) { seen.addAll(open); delay(400); (seen - open).forEach(kept::removeState); seen.retainAll(open) }
  val pages = remember(store.client) { Pages(store) }; DisposableEffect(pages) { onDispose { pages.close() } }; Turn(pages, nav)
  CompositionLocalProvider(LocalNow provides now, LocalPeerColors provides colors, LocalBeat provides rememberBeat(), LocalNav provides nav, LocalPages provides pages, LocalSaver provides rememberSaver()) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
      // Quer am Handy mit doppelter Schrift bliebe neben der Leiste vom Terminal eine Zeile
      val wide = if (short) roomWide >= FLAT && !bigText else roomWide >= WIDE; val joining = nav.panes.any { p -> p.stack.any { it.place == Place.Join || it.place == Place.Settings || it.place == Place.Licences } }
      CompositionLocalProvider(LocalWide provides wide) {
        if (peers.isEmpty() && sessions.isEmpty() && !joining && !store.prefs.demo) WelcomeScreen()
        else Desk(nav, kept, wide, roomWide >= TWO)
        if (nav.palette && wide) Palette()
        LaunchedEffect(nav.palette, wide) { if (nav.palette && !wide) { nav.palette = false; nav.tab(Place.Search) } }
        Sheets()
        Toasts(store, Modifier.align(if (wide) Alignment.BottomEnd else Alignment.BottomCenter).windowInsetsPadding(WindowInsets.safeDrawing).padding(bottom = if (wide) 8.dp else 72.dp))
      }
    }
  }
  Looking(nav)
}

/** Sagt dem PC, welche Sitzung der Mensch gerade vor sich hat: Sie gilt als gesehen. */
@Composable
private fun Looking(nav: Nav) {
  val store = LocalStore.current; val id = (nav.top as? Place.OfSession)?.id.orEmpty()
  LifecycleResumeEffect(id, store.client) { store.looking = id; store.client?.viewing(emptyList(), id); onPauseOrDispose { store.looking = ""; store.client?.viewing(emptyList(), "") } }
}

/* ---------------------------------------------------------------- Arbeitsfläche */

/**
 * Am Handy eine Ansicht über die ganze Fläche und darunter drei Reiter; breit wie am Desktop, links die Leiste, rechts bis zu zwei Hälften. Mit Absicht
 * ein einziger Baum: Klappt ein Faltgerät auf oder ändert jemand die Anzeigegröße, bleibt jede Ansicht samt Terminal stehen, statt neu anzufangen.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Desk(nav: Nav, kept: SaveableStateHolder, wide: Boolean, room: Boolean) {
  val c = LocalColors.current; val safe = WindowInsets.safeDrawing; val top = safe.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)
  // Über der Tastatur nähme die Leiste den Treffern den Platz weg
  val tabs = !wide && (nav.top == Place.Board || nav.top == Place.Projects || nav.top == Place.Search) && !WindowInsets.isImeVisible
  Column(Modifier.fillMaxSize().then(if (wide) Modifier.lacquer().windowInsetsPadding(top) else Modifier.background(c.table))) {
    DemoBar(if (wide) Modifier else Modifier.lacquer().windowInsetsPadding(top))
    Row(Modifier.weight(1f)) {
      if (wide && nav.bar) Sidebar(Modifier.width(300.dp).fillMaxHeight())
      val two = wide && nav.panes.size > 1 && (room || !nav.bar); val held = remember { BooleanArray(2) }; val focus = LocalFocusManager.current; var total by remember { mutableIntStateOf(1) }
      // Getipptes gehört in die Hälfte, die zuletzt gewählt wurde. Ein Terminal dort holt sich die Tastatur selbst; steht keines da, darf sie wenigstens nicht in der anderen weiterschreiben.
      LaunchedEffect(nav.active, two) { repeat(3) { withFrameNanos { } }; if (two && held[1 - nav.active.coerceIn(0, 1)]) focus.clearFocus() }
      // Am Handy hat die Leiste des Beispiels den Rand oben schon, und die Reiter haben den unten
      val edge = if (wide) Modifier.padding(start = if (nav.bar) 0.dp else 8.dp, end = 8.dp).windowInsetsPadding(safe.only(WindowInsetsSides.Bottom)).padding(bottom = 8.dp)
        else Modifier.then(if (LocalStore.current.prefs.demo) Modifier.consumeWindowInsets(safe.only(WindowInsetsSides.Top)) else Modifier).then(if (tabs) Modifier.consumeWindowInsets(safe.only(WindowInsetsSides.Bottom)) else Modifier)
      Row(Modifier.weight(1f).fillMaxHeight().then(edge).onSizeChanged { total = it.width.coerceAtLeast(1) }) {
        // Reicht der Platz nicht für zwei, ist die gewählte Hälfte zu sehen. Die andere bleibt offen, breit führt ein Knopf im Kopf hin.
        val shown = if (two) nav.panes.indices.toList() else listOf(nav.active.coerceIn(nav.panes.indices))
        for (i in shown) key(nav.panes[i].id) {
          val pane = nav.panes[i]; val here = remember(nav, pane) { nav.at(pane) }; val pair = wide && nav.panes.size > 1
          if (i == 1 && two) Handle { dx -> nav.ratio = (nav.ratio + dx / total).coerceIn(.28f, .72f) }
          val share = if (!two) 1f else if (i == 0) nav.ratio else 1f - nav.ratio
          Box(Modifier.weight(share).fillMaxHeight().onFocusChanged { held[i.coerceAtMost(1)] = it.hasFocus }.zIndex(if (nav.active == i) 1f else 0f).pointerInput(i) { awaitPointerEventScope { while (true) if (awaitPointerEvent(PointerEventPass.Initial).type == PointerEventType.Press) nav.active = i.coerceIn(nav.panes.indices) } }) {
            CompositionLocalProvider(LocalNav provides here) { DropZone(here, pane.top.place, { p, beside -> here.open(p, beside && wide) }, wide && room && !pair) { Stack(here, pane, i, kept, if (pair) ({ nav.closePane(nav.panes.indexOf(pane)) }) else null, if (pair && !two) ({ nav.active = 1 - i }) else null) } }
          }
        }
      }
    }
    if (tabs) OnLacquer {
      Row(Modifier.fillMaxWidth().lacquer().windowInsetsPadding(safe.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal)).selectableGroup().padding(horizontal = 8.dp)) {
        TabItem(nav, Place.Board, "board", t("common.board"), live(Part.SESSIONS) { needsYou().size }); TabItem(nav, Place.Projects, "folder", t("common.projects")); TabItem(nav, Place.Search, "search", t("palette.search"))
      }
    }
  }
}
@Composable
private fun RowScope.TabItem(nav: Nav, place: Place, icon: String, label: String, needs: Int = 0) {
  val c = LocalColors.current; val on = nav.top == place
  // So viele warten. Das soll man auch sehen, während man in den Projekten oder beim Suchen ist.
  val say = if (needs > 0) t("sidebar.needsTip", "n" to needs) else ""
  val picture = @Composable { Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) { Icon(icon, size = 21.dp, tint = if (on) c.onLacquer else c.onLacquer2); if (needs > 0) Box(Modifier.clearAndSetSemantics { contentDescription = say }) { Badge("$needs", c.sign, c.onSign) } } }
  val word = @Composable { Text(label, color = if (on) c.onLacquer else c.onLacquer2, style = Type.num, maxLines = 1) }
  val room = Modifier.weight(1f).heightIn(min = if (short) 48.dp else 60.dp).padding(horizontal = 4.dp, vertical = if (short) 2.dp else 5.dp).clip(RoundedCornerShape(8.dp)).then(if (on) Modifier.background(c.lacquerLow) else Modifier).selectable(on, role = Role.Tab) { nav.tab(place) }.padding(vertical = 5.dp)
  // Quer am Handy ist Breite da und Höhe nicht: Zeichen und Wort stehen nebeneinander
  if (short) Row(room, Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally), Alignment.CenterVertically) { picture(); word() } else Column(room, Arrangement.spacedBy(3.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) { picture(); word() }
}

/** Wer am quer gehaltenen Handy tippt, sieht vom Terminal sonst zwei Zeilen. Die Statusleiste gibt ihre Höhe so lange her; vom Rand gezogen kommt sie wieder. */
@Composable
private fun Low(on: Boolean) {
  val window = LocalActivity.current?.window ?: return
  DisposableEffect(window, on) {
    val bars = WindowCompat.getInsetsController(window, window.decorView)
    if (on) { bars.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE; bars.hide(WindowInsetsCompat.Type.statusBars()) }
    onDispose { if (on) bars.show(WindowInsetsCompat.Type.statusBars()) }
  }
}

/** Der Quer-Knopf einer Web-App. Er gilt, bis man sie verlässt, und steht hier oben, weil quer am Handy die Aufteilung des Tablets kommt und die Ansicht selbst neu entsteht. */
@Composable
private fun Turn(pages: Pages, nav: Nav) {
  val activity = LocalActivity.current ?: return; val on = pages.turned
  LaunchedEffect(nav.top) { if (nav.top !is Place.Web) pages.turned = false }
  LifecycleStartEffect(pages) { pages.here(); onStopOrDispose { pages.away() } }
  DisposableEffect(activity, on) { if (on) activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE; onDispose { if (on) activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED } }
}

/** Oben deutlich als Beispiel gekennzeichnet, mit dem Weg zurück */
@Composable
private fun DemoBar(modifier: Modifier) {
  val store = LocalStore.current; val nav = LocalNav.current; val c = LocalColors.current
  if (!store.prefs.demo) return
  // Am quer gehaltenen Handy steht es auf der Tafel, bei den Projekten und beim Suchen. Weiter drinnen gehört die Höhe dem Inhalt.
  if (tight || (short && !LocalWide.current && nav.top != Place.Board && nav.top != Place.Projects && nav.top != Place.Search)) { if (!LocalWide.current) Box(modifier.fillMaxWidth()); return }
  Row(modifier.consumeWindowInsets(WindowInsets.safeDrawing.only(WindowInsetsSides.Top)).fillMaxWidth().background(c.lacquerLow).padding(start = 16.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
    // Bei großer Schrift sagt der Knopf allein, dass es ein Beispiel ist; vorgelesen wird beides
    val strip = t("app.demoStrip"); val leave = t("app.demoLeave"); val big = bigText
    if (!big) Text(strip, Modifier.weight(1f).padding(vertical = 6.dp), c.onLacquer, style = Type.second)
    TextButton(leave, { nav.reset(); store.demo(false) }, if (big) Modifier.semantics { contentDescription = "$strip, $leave" } else Modifier, c.onLacquer, flush = big)
  }
}

/* ---------------------------------------------------------------- Stapel einer Ansicht */

/** Zeigt die oberste Ansicht eines Stapels. Beim Zurückwischen ist die darunter schon zu sehen; jede behält, wie weit gerollt war. */
@Composable
private fun Stack(nav: Nav, pane: Pane, index: Int, kept: SaveableStateHolder, close: (() -> Unit)? = null, other: (() -> Unit)? = null) {
  val top = pane.top; val wide = LocalWide.current; val still = LocalStill.current
  val seek = remember(pane) { SeekableTransitionState(top) }; val transition = rememberTransition(seek, "Ansicht"); var swiping by remember { mutableStateOf(false) }
  val focus = LocalFocusManager.current; val first = remember { top.key }; val scope = rememberCoroutineScope()
  // Sonst bliebe die Tastatur der alten Ansicht über der neuen stehen
  LaunchedEffect(top.key) { if (top.key != first) focus.clearFocus() }
  LaunchedEffect(top, pane) { if (seek.currentState != top || seek.targetState != top) seek.animateTo(top, if (still) tween(0) else tween(220)) }
  if (nav.active == index && (pane.stack.size > 1 || (wide && nav.panes.size > 1))) PredictiveBackHandler { progress ->
    val under = pane.stack.getOrNull(pane.stack.lastIndex - 1)
    try { progress.collect { if (under != null) { swiping = true; seek.seekTo(it.progress * .6f, under) } }; nav.back(); swiping = false }
    // Abgebrochen endet auch dieser Ablauf. Zurückrollen muss deshalb ein anderer, sonst bliebe die Ansicht halb weggeschoben stehen.
    catch (e: CancellationException) { scope.launch { if (under != null) seek.animateTo(top); swiping = false }; throw e }
  }
  transition.AnimatedContent(Modifier.fillMaxSize(), {
    val deeper = pane.stack.indexOfFirst { it.key == targetState.key } >= pane.stack.indexOfFirst { it.key == initialState.key } && pane.stack.any { it.key == initialState.key } && !swiping
    // Beim Wischen liegt die Ansicht wie ein Blatt auf der darunter und rückt zur Seite. Durchsichtig wird sie erst nach dem Loslassen, sonst läse man zwei Schriften übereinander.
    if (swiping) ContentTransform(EnterTransition.None, scaleOut(tween(220), .86f) + slideOutHorizontally(tween(220)) { it / 4 } + fadeOut(tween(70, 150)), -1f)
    else if (deeper) slideInHorizontally(tween(220)) { it / 8 } + fadeIn(tween(160)) togetherWith fadeOut(tween(120))
    else (fadeIn(tween(160)) + scaleIn(tween(200), .985f)) togetherWith slideOutHorizontally(tween(200)) { it / 8 } + fadeOut(tween(120))
  }, contentKey = { it.key }) { e ->
    val under = pane.stack.indexOfFirst { it.key == e.key }
    CompositionLocalProvider(LocalFrame provides Frame(if (under > 0 && !(under == 1 && !wide && (e.place == Place.Projects || e.place == Place.Search))) ({ nav.back() }) else null, close, nav.active == index, other)) { kept.SaveableStateProvider(pane.keep(e)) { View(e) } }
  }
}

@Composable
private fun View(e: Entry) = when (val p = e.place) {
  Place.Board -> BoardScreen(); Place.Projects -> ProjectsScreen(); Place.Search -> SearchScreen(); Place.Connections -> ConnectionsScreen(); Place.Settings -> SettingsScreen(); Place.Usage -> UsageScreen(); Place.Licences -> LicencesScreen()
  is Place.OfSession -> SessionScreen(p.id); is Place.OfProject -> ProjectScreen(p); is Place.OfAsset -> AssetScreen(p.id); is Place.OfMeeting -> MeetingScreen(p.id); is Place.Web -> WebScreen(p); is Place.Shell -> ShellScreen(p); Place.Join -> JoinScreen()
}

/** Trennlinie zwischen zwei Bereichen, mit Finger, Maus oder Pfeiltasten zu verschieben */
@Composable
private fun Handle(move: (Float) -> Unit) {
  val c = LocalColors.current; val label = t("app.divider"); val drag = rememberDraggableState(move)
  Box(Modifier.width(20.dp).fillMaxHeight().pointerHoverIcon(PointerIcon.Hand).draggable(drag, Orientation.Horizontal).semantics { contentDescription = label }.focusable(), Alignment.Center) { Box(Modifier.size(4.dp, 56.dp).background(c.onLacquer2.copy(alpha = .7f), RoundedCornerShape(2.dp))) }
}
