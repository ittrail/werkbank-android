package at.ittrail.werkbank.ui.parts

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicSecureTextField
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.KeyboardActionHandler
import androidx.compose.foundation.text.input.TextFieldDecorator
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import at.ittrail.werkbank.design.Palette
import at.ittrail.werkbank.ui.LocalColors
import at.ittrail.werkbank.ui.Type

/** MainOnSign: Das Schild ist auch nachts gelb, darum behält der Hauptknopf darauf das Grün vom Tag. Das helle von nachts ginge im Gelb unter. */
enum class Kind { Plain, Main, Danger, Quiet, OnSign, MainOnSign, OnLacquer, MainOnLacquer }
private val signGreen = Color(Palette.tag.gruen); private val onSignGreen = Color(Palette.tag.aufGruen)

/** Knopf mit fester Unterkante, die beim Drücken nachgibt. */
@Composable
fun Button(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, kind: Kind = Kind.Plain, icon: String? = null, enabled: Boolean = true, label: String? = null) {
  val c = LocalColors.current; val press = remember { MutableInteractionSource() }; val down by press.collectIsPressedAsState()
  val fill = when { !enabled -> c.table2; kind == Kind.Main -> c.green; kind == Kind.Danger -> c.red; kind == Kind.MainOnSign -> signGreen; kind == Kind.OnSign -> Color(0xFFFFF1BF); kind == Kind.OnLacquer -> c.lacquerHigh; kind == Kind.MainOnLacquer -> c.onLacquer; else -> c.table }
  val edge = when { !enabled -> c.line; kind == Kind.Main -> lerp(c.green, Color.Black, .3f); kind == Kind.Danger -> lerp(c.red, Color.Black, .3f); kind == Kind.MainOnSign -> lerp(signGreen, Color.Black, .3f); kind == Kind.OnSign -> Color(0xFF7A6300); kind == Kind.OnLacquer || kind == Kind.MainOnLacquer -> lerp(c.lacquerLow, Color.Black, .2f); else -> c.line2 }
  val ink = when { !enabled -> c.ink2; kind == Kind.Main -> c.onGreen; kind == Kind.Danger -> c.onRed; kind == Kind.MainOnSign -> onSignGreen; kind == Kind.OnSign -> c.onSign; kind == Kind.OnLacquer -> c.onLacquer; kind == Kind.MainOnLacquer -> c.lacquerLow; else -> c.ink }
  Row(
    modifier.defaultMinSize(minHeight = 48.dp).clip(RoundedCornerShape(7.dp)).clickable(press, null, enabled, label, Role.Button, onClick)
      .then(if (kind == Kind.Quiet) Modifier.background(if (down) c.table3 else Color.Transparent) else Modifier.padding(vertical = 2.dp).key(fill, edge, down && enabled))
      .padding(horizontal = if (kind == Kind.Quiet) 10.dp else 16.dp, vertical = 9.dp).offset { IntOffset(0, if (down && kind != Kind.Quiet) 1.dp.roundToPx() else 0) },
    Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally), Alignment.CenterVertically,
  ) {
    if (icon != null) Icon(icon, size = 18.dp, tint = ink)
    Text(text, color = ink, style = Type.button, textAlign = TextAlign.Center)
  }
}

/** Knopf, der nur aus einem Zeichen besteht: 48 dp groß, mit Namen für TalkBack. */
@Composable
fun IconButton(n: String, label: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, tint: Color = LocalContentColor.current, size: Dp = 20.dp, fill: Boolean = false) =
  Box(modifier.size(48.dp).clip(RoundedCornerShape(8.dp)).clickable(enabled = enabled, role = Role.Button, onClick = onClick).semantics { contentDescription = label }, Alignment.Center) { Icon(n, size = size, tint = if (enabled) tint else tint.copy(alpha = .4f), fill = fill) }

/** Text, der etwas tut: unterstrichen, damit er nicht nur an der Farbe zu erkennen ist. Steht er allein in einer Spalte, rückt `flush` ihn an deren Kante. */
@Composable
fun TextButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, color: Color = LocalContentColor.current, flush: Boolean = false) = Box(
  modifier.then(if (flush) Modifier.offset(x = (-6).dp) else Modifier).defaultMinSize(minHeight = 48.dp).clip(RoundedCornerShape(6.dp)).clickable(role = Role.Button, onClick = onClick).padding(horizontal = 6.dp), Alignment.CenterStart,
) { Text(text, color = color, style = Type.button.copy(textDecoration = androidx.compose.ui.text.style.TextDecoration.Underline)) }

@Composable
fun Heading(text: String, modifier: Modifier = Modifier, style: TextStyle = Type.head, color: Color = LocalContentColor.current) = Text(text, modifier.semantics { heading() }, color, style = style)

/** Eingabefeld mit eingelassenem Rand */
@Composable
fun Modifier.field(focused: Boolean, bad: Boolean = false): Modifier {
  val c = LocalColors.current
  return drawBehind {
    val r = CornerRadius(7.dp.toPx()); drawRoundRect(c.table, cornerRadius = r)
    drawRoundRect(Brush.verticalGradient(listOf(Color.Black.copy(alpha = .1f), Color.Transparent), 0f, 3.dp.toPx()), cornerRadius = r)
  }.border(if (focused) 2.dp else 1.dp, if (focused) c.green else if (bad) c.ink else c.line2, RoundedCornerShape(7.dp))
}

/** Verbindet ein Textfeld mit einem gewöhnlichen Wert. Von außen übernommen wird nur, was nicht von hier kam, sonst gingen beim schnellen Tippen Buchstaben verloren. */
@Composable
fun rememberText(value: String, onChange: (String) -> Unit): TextFieldState {
  val text = remember { TextFieldState(value) }; val mine = remember { arrayOf(value) }; val latest by rememberUpdatedState(onChange)
  LaunchedEffect(text) { snapshotFlow { text.text.toString() }.collect { if (it != mine[0]) { mine[0] = it; latest(it) } } }
  SideEffect { if (value != mine[0]) { mine[0] = value; text.setTextAndPlaceCursorAtEnd(value) } }
  return text
}

/** done: was die Eingabetaste der Tastatur auslöst, wenn sie nicht zum nächsten Feld führt */
@Composable
fun Field(
  value: String, onChange: (String) -> Unit, label: String, modifier: Modifier = Modifier, hint: String? = null, placeholder: String = "", lines: Int = 1, mono: Boolean = false,
  secret: Boolean = false, keys: KeyboardOptions = KeyboardOptions.Default, done: (() -> Unit)? = null, bad: Boolean = false, showLabel: Boolean = true,
) {
  val c = LocalColors.current; val text = rememberText(value, onChange)
  Column(modifier.fillMaxWidth()) {
    if (showLabel) Text(label, Modifier.padding(bottom = 6.dp), style = Type.button)
    val press = remember { MutableInteractionSource() }; val focus by press.collectIsFocusedAsState(); val m = Modifier.fillMaxWidth().semantics { contentDescription = label }; val style = (if (mono) Type.mono.copy(fontSize = Type.second.fontSize) else Type.body).copy(color = c.ink)
    val action = KeyboardActionHandler { otherwise -> if (done != null) done() else otherwise() }
    val frame = TextFieldDecorator { inner -> Box(Modifier.field(focus, bad).defaultMinSize(minHeight = 48.dp).padding(horizontal = 12.dp, vertical = 12.dp), if (lines == 1) Alignment.CenterStart else Alignment.TopStart) { if (text.text.isEmpty() && placeholder.isNotEmpty()) Text(placeholder, color = c.ink2); inner() } }
    if (secret) BasicSecureTextField(text, m, textStyle = style, cursorBrush = SolidColor(c.green), keyboardOptions = keys, onKeyboardAction = action, interactionSource = press, decorator = frame)
    else BasicTextField(text, m, textStyle = style, cursorBrush = SolidColor(c.green), keyboardOptions = keys, onKeyboardAction = action, interactionSource = press, decorator = frame, lineLimits = if (lines == 1) TextFieldLineLimits.SingleLine else TextFieldLineLimits.MultiLine(lines, maxOf(lines, 8)))
    if (hint != null) Text(hint, Modifier.padding(top = 6.dp), if (bad) c.ink else c.ink2, style = Type.small)
  }
}

/** Umschalter mit mehreren Stellungen, wie am Desktop */
@Composable
fun <T> Segments(options: List<Pair<T, String>>, value: T, onPick: (T) -> Unit, modifier: Modifier = Modifier) {
  // Kein Wort bricht um: Erst rücken sie zusammen, dann stehen sie untereinander
  val ruler = rememberTextMeasurer(); val words = with(LocalDensity.current) { options.sumOf { ruler.measure(it.second, Type.button).size.width + 1 }.toDp() } + 6.dp
  BoxWithConstraints(modifier) {
    val air = listOf(14.dp, 8.dp).firstOrNull { words + it * 2 * options.size <= roomWide }
    if (air != null) Row(Modifier.track()) { for (o in options) Segment(o, value, onPick, Modifier, air) } else Column(Modifier.fillMaxWidth().track()) { for (o in options) Segment(o, value, onPick, Modifier.fillMaxWidth(), 14.dp) }
  }
}
@Composable
private fun Modifier.track() = selectableGroup().sunk(LocalColors.current.table3, 8.dp).padding(3.dp)
@Composable
private fun <T> Segment(option: Pair<T, String>, value: T, onPick: (T) -> Unit, modifier: Modifier, air: Dp) {
  val c = LocalColors.current; val (v, text) = option; val on = v == value
  Box(
    modifier.heightIn(min = 42.dp).then(if (on) Modifier.raised(c.table, c.dark, 6.dp) else Modifier).clip(RoundedCornerShape(6.dp)).selectable(on, role = Role.RadioButton) { onPick(v) }.padding(horizontal = air, vertical = 6.dp), Alignment.Center,
  ) { Text(text, color = if (on) c.ink else c.ink2, style = if (on) Type.button else Type.button.copy(fontWeight = null), textAlign = TextAlign.Center) }
}

/** Zeile mit Schalter; die ganze Zeile schaltet. */
@Composable
fun SwitchRow(title: String, on: Boolean, set: (Boolean) -> Unit, modifier: Modifier = Modifier, hint: String? = null, enabled: Boolean = true) {
  val c = LocalColors.current
  Row(modifier.fillMaxWidth().toggleable(on, enabled, Role.Switch, onValueChange = set).padding(horizontal = 18.dp, vertical = 12.dp), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
    Column(Modifier.weight(1f)) { Text(title, color = if (enabled) c.ink else c.ink2); if (hint != null) Text(hint, Modifier.padding(top = 2.dp), c.ink2, style = Type.small) }
    Switch(on)
  }
}
@Composable
private fun Switch(on: Boolean) {
  val c = LocalColors.current
  Box(Modifier.size(46.dp, 26.dp).drawBehind {
    val r = CornerRadius(size.height / 2); drawRoundRect(if (on) c.green else c.table3, cornerRadius = r); drawRoundRect(if (on) c.green else c.line2, cornerRadius = r, style = androidx.compose.ui.graphics.drawscope.Stroke(1.dp.toPx()))
    drawCircle(if (on) c.onGreen else c.ink2, 9.dp.toPx(), Offset(if (on) size.width - 13.dp.toPx() else 13.dp.toPx(), center.y))
  })
}
/** Nur der Schalter, etwa am Ende einer Zeile, die selbst etwas anderes tut. Schalten lässt sich seine ganze Fläche. */
@Composable
fun Toggle(label: String, on: Boolean, set: (Boolean) -> Unit, modifier: Modifier = Modifier) = Box(modifier.size(70.dp, 56.dp).clip(RoundedCornerShape(8.dp)).toggleable(on, role = Role.Switch, onValueChange = set).semantics { contentDescription = label }, Alignment.Center) { Switch(on) }

/** Auswahl aus wenigen Möglichkeiten, je eine Zeile */
@Composable
fun RadioRow(title: String, on: Boolean, pick: () -> Unit, modifier: Modifier = Modifier, hint: String? = null, mono: Boolean = false) {
  val c = LocalColors.current
  Row(modifier.fillMaxWidth().heightIn(min = 48.dp).clip(RoundedCornerShape(7.dp)).then(if (on) Modifier.background(c.greenLight) else Modifier).selectable(on, role = Role.RadioButton, onClick = pick).padding(horizontal = 12.dp, vertical = 8.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
    Box(Modifier.size(20.dp).border(2.dp, if (on) c.green else c.line2, CircleShape), Alignment.Center) { if (on) Box(Modifier.size(10.dp).background(c.green, CircleShape)) }
    Column(Modifier.weight(1f)) { Text(title, style = if (hint != null) Type.strong else Type.body); if (hint != null) Text(hint, color = c.ink2, style = if (mono) Type.mono.copy(fontSize = Type.small.fontSize) else Type.small) }
  }
}

/** Ruhiger Hinweis in der Fläche. Nie gelb und nie rot, die bedeuten hier schon etwas. */
@Composable
fun Note(text: String, modifier: Modifier = Modifier, lead: (@Composable () -> Unit)? = null, trail: (@Composable () -> Unit)? = null) {
  val c = LocalColors.current
  val y = if (trail == null || bigText) 10.dp else 2.dp
  Beside(modifier.fillMaxWidth().background(c.table3, RoundedCornerShape(7.dp)).padding(start = 13.dp, end = if (trail == null) 13.dp else 4.dp, top = y, bottom = if (trail == null) y else 2.dp), 11.dp, trail) { m ->
    Row(m, Arrangement.spacedBy(11.dp), Alignment.CenterVertically) { lead?.invoke(); Text(text, Modifier.weight(1f), c.ink, style = Type.second) }
  }
}

@Composable
fun Divider(modifier: Modifier = Modifier, color: Color = LocalColors.current.line) = Box(modifier.fillMaxWidth().drawBehind { drawRect(color, size = Size(size.width, 1.dp.toPx())) }.padding(top = 1.dp))

/** Leerer Bereich: was es hier gäbe und wie es entsteht. Füllt er eine ganze Seite, lässt er sich schieben, damit der Knopf auch bei großer Schrift zu erreichen ist. */
@Composable
fun Empty(title: String, text: String?, modifier: Modifier = Modifier, action: (@Composable () -> Unit)? = null) = BoxWithConstraints(modifier) {
  Column((if (constraints.hasBoundedHeight) Modifier.verticalScroll(rememberScrollState()) else Modifier).fillMaxWidth().padding(horizontal = 20.dp, vertical = 32.dp)) {
    Heading(title); if (!text.isNullOrEmpty()) Text(text, Modifier.padding(top = 6.dp, bottom = 18.dp), LocalColors.current.ink2); action?.invoke()
  }
}
