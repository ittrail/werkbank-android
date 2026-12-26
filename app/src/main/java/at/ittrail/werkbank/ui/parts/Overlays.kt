package at.ittrail.werkbank.ui.parts

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ModalBottomSheetProperties
import androidx.compose.material3.SheetValue
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import at.ittrail.werkbank.state.Store
import at.ittrail.werkbank.text.t
import at.ittrail.werkbank.ui.LocalColors
import at.ittrail.werkbank.ui.Type
import kotlinx.coroutines.delay

/** Breite Aufteilung wie am Desktop */
val LocalWide = staticCompositionLocalOf { false }

/** Ein Eintrag im Menü. Was gerade nicht geht, fehlt ganz, statt grau dazustehen. */
class Act(val label: String, val icon: String? = null, val danger: Boolean = false, val checked: Boolean? = null, val run: () -> Unit)

/** null trennt. Trennlinien, die am Rand oder doppelt stünden, fallen weg. */
fun clean(vararg items: Any?): List<Act?> {
  val out = ArrayList<Act?>()
  for (i in items) if (i is Act) out += i else if (i == Unit && out.lastOrNull() != null) out += null
  if (out.isNotEmpty() && out.last() == null) out.removeAt(out.lastIndex)
  return out
}

@Composable
fun Menu(open: Boolean, close: () -> Unit, items: List<Act?>, at: DpOffset = DpOffset.Zero) {
  // Mit großer Schrift bricht fast jeder Eintrag um. Ohne Abstand sähe man nicht, wo der nächste anfängt.
  val c = LocalColors.current; val apart = if (bigText) Modifier.padding(vertical = 6.dp) else Modifier
  DropdownMenu(open, close, Modifier.widthIn(min = 220.dp, max = 320.dp), offset = at, shape = RoundedCornerShape(8.dp), containerColor = c.table, tonalElevation = 0.dp, shadowElevation = 6.dp, border = androidx.compose.foundation.BorderStroke(1.dp, c.line)) {
    for (i in items) if (i == null) Divider(Modifier.padding(vertical = 4.dp)) else DropdownMenuItem(
      { Text(i.label, color = if (i.danger) c.red else c.ink, style = Type.body.copy(fontSize = Type.button.fontSize)) }, { close(); i.run() }, if (i.checked == null) apart else apart.semantics { selected = i.checked },
      leadingIcon = i.icon?.let { { Icon(it, size = 19.dp, tint = if (i.danger) c.red else c.ink2) } }, trailingIcon = if (i.checked == true) { { Icon("check", size = 18.dp, tint = c.green) } } else null,
    )
  }
}

/**
 * Eine Frage oder ein Formular. Am Handy kommt es von unten, auf breiten Fenstern steht es in der Mitte. Der Fuß mit den Knöpfen bleibt über der
 * Tastatur stehen, der Inhalt rollt. Ein Tipp daneben schließt nur, was man bloß ansieht: Ein Formular nähme er samt dem Getippten mit.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SheetFrame(title: String, close: () -> Unit, foot: (@Composable RowScope.() -> Unit)? = null, scroll: Boolean = true, body: @Composable ColumnScope.() -> Unit) {
  val c = LocalColors.current; val shut by rememberUpdatedState(close)
  // Mit großer Schrift am quer gehaltenen Handy rollt der Titel mit, sonst schnitte ein langer die Knöpfe unten ab
  val loose = scroll && short && bigText
  val inner: @Composable ColumnScope.() -> Unit = {
    val head = @Composable { Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) { Heading(title, Modifier.weight(1f).padding(vertical = 10.dp), Type.title); IconButton("close", t("common.close"), close, tint = c.ink2) } }
    if (!loose) head()
    Column(Modifier.weight(1f, false).then(if (scroll) Modifier.verticalScroll(rememberScrollState()) else Modifier)) {
      if (loose) head()
      Column(Modifier.padding(horizontal = 20.dp).padding(top = 4.dp, bottom = 20.dp), Arrangement.spacedBy(16.dp), content = body)
    }
    // Bei großer Schrift stehen die Knöpfe untereinander, statt dass ihre Wörter zerbrechen
    if (foot != null) { Divider(); FlowRow(Modifier.fillMaxWidth().background(c.table2).padding(horizontal = 20.dp, vertical = 10.dp), Arrangement.spacedBy(10.dp, Alignment.End), itemVerticalAlignment = Alignment.CenterVertically) { foot() } }
  }
  if (LocalWide.current) Dialog(close, DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
    // Das Fenster füllt den Schirm. Wäre es nur so groß wie das Formular, rückte es nach dem Erscheinen um die Ränder des Systems, und wer schon hintippt, trifft daneben.
    Box(Modifier.fillMaxSize().pointerInput(foot == null) { detectTapGestures { if (foot == null) shut() } }.windowInsetsPadding(WindowInsets.safeDrawing).padding(24.dp), Alignment.Center) { Column(Modifier.pointerInput(Unit) { detectTapGestures { } }.widthIn(max = 560.dp).fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(c.table).border(1.dp, c.line, RoundedCornerShape(10.dp)).semantics { paneTitle = title }.padding(top = 8.dp), content = inner) }
  } else {
    // Ein hohes Blatt endet unter der Statusleiste, sonst läge die Uhr auf dem Titel
    val most = with(LocalDensity.current) { (LocalWindowInfo.current.containerSize.height - WindowInsets.statusBars.getTop(this)).toDp() } - 22.dp
    ModalBottomSheet(close, sheetState = rememberBottomSheetState(SheetValue.Hidden, setOf(SheetValue.Hidden, SheetValue.Expanded)), shape = RoundedCornerShape(topStart = 14.dp, topEnd = 14.dp), containerColor = c.table, contentColor = c.ink, scrimColor = androidx.compose.ui.graphics.Color(0xB30F1612),
    dragHandle = null, contentWindowInsets = { WindowInsets(0) }, properties = ModalBottomSheetProperties(shouldDismissOnClickOutside = foot == null, isAppearanceLightStatusBars = false, isAppearanceLightNavigationBars = !c.dark)) {
    Column(Modifier.heightIn(max = most).imePadding().then(if (foot == null) Modifier.navigationBarsPadding() else Modifier.background(c.table2).navigationBarsPadding().background(c.table)).semantics { paneTitle = title }) {
      // Selbst gezeichnet: Der Griff aus Material ist für TalkBack eine zu kleine Taste ohne Namen. Ziehen lässt sich das ganze Blatt, schließen kann man es oben.
      Box(Modifier.align(Alignment.CenterHorizontally).padding(top = 10.dp, bottom = 4.dp).size(36.dp, 4.dp).background(c.line2, RoundedCornerShape(2.dp))); inner()
    }
    }
  }
}
/** Text und Eingabe sind unterschiedlich breit gut zu lesen */
fun Modifier.readable(): Modifier = widthIn(max = 760.dp)

/** Meldungszeile: sagt kurz, was geschah, und bietet an, es zurückzunehmen. */
@Composable
fun Toasts(store: Store, modifier: Modifier = Modifier) = Column(modifier.verticalScroll(rememberScrollState(), reverseScrolling = true).padding(12.dp).widthIn(max = 520.dp), Arrangement.spacedBy(8.dp)) { // Haben nicht alle Platz, steht die neueste ganz da
  val c = LocalColors.current
  // Was schnell da ist, braucht keinen Satz dazu
  for (x in store.savings) androidx.compose.runtime.key(x) {
    var long by remember { mutableStateOf(false) }; LaunchedEffect(Unit) { delay(700); long = true }
    if (long) Plate(false) { Text(t("android.fetching", "name" to x.name), Modifier.weight(1f).padding(vertical = 12.dp), c.onLacquer, style = Type.second); IconButton("close", t("android.saveStop", "name" to x.name), x::stop, tint = c.onLacquer2, size = 16.dp) }
  }
  for (x in store.toasts) androidx.compose.runtime.key(x.id) {
    LaunchedEffect(Unit) { delay(if (x.error || x.action != null) 9_000 else 4_500); store.toasts.remove(x) }
    val act = @Composable { if (x.action != null) TextButton(t(x.action), { store.toasts.remove(x); x.run() }, color = c.onLacquer) }; val big = bigText
    Plate(x.error) {
      Column(Modifier.weight(1f)) { Text(t(x.text), Modifier.padding(vertical = 12.dp), c.onLacquer, style = Type.second); if (big) Box(Modifier.offset(x = (-6).dp)) { act() } }
      if (!big) act()
      IconButton("close", t("common.closeMessage"), { store.toasts.remove(x) }, tint = c.onLacquer2, size = 16.dp)
    }
  }
}

/** Wer auf eine Meldung tippt, trifft sie und nichts darunter: Im Terminal liegen dort die Tasten, die eine Frage beantworten. */
@Composable
private fun Plate(error: Boolean, content: @Composable RowScope.() -> Unit) { val c = LocalColors.current; Row(Modifier.fillMaxWidth().pointerInput(Unit) { }.raised(if (c.dark) c.lacquerHigh else c.lacquerLow, c.dark, 8.dp).heightIn(min = 52.dp).padding(start = 16.dp, end = 4.dp).semantics { liveRegion = if (error) LiveRegionMode.Assertive else LiveRegionMode.Polite }, Arrangement.spacedBy(8.dp), Alignment.CenterVertically, content) }

/** Erscheint und verschwindet von unten */
@Composable
fun FromBelow(show: Boolean, modifier: Modifier = Modifier, content: @Composable () -> Unit) = AnimatedVisibility(show, modifier, fadeIn() + slideInVertically { it / 2 }, fadeOut() + slideOutVertically { it / 2 }) { content() }
