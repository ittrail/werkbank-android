package at.ittrail.werkbank.ui.parts

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.BoxWithConstraintsScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.windowInsetsTopHeight
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import at.ittrail.werkbank.text.t
import at.ittrail.werkbank.ui.LocalColors
import at.ittrail.werkbank.ui.Type

/** Was eine Ansicht über ihren Platz wissen muss: zurück, am Tablet auch schließen, und ob ihr die Tastatur gehört. */
class Frame(val back: (() -> Unit)?, val close: (() -> Unit)?, val front: Boolean = true, val other: (() -> Unit)? = null)
val LocalFrame = compositionLocalOf { Frame(null, null) }

/** So groß geschrieben, dass Nebeneinander nicht mehr passt */
val bigText: Boolean @Composable get() = LocalDensity.current.fontScale >= 1.45f
/** Etwas größer geschrieben: Es passt noch nebeneinander, aber nicht mehr in eine Zeile */
val wraps: Boolean @Composable get() = LocalDensity.current.fontScale >= 1.15f
/** Große Schrift, und die Tastatur nimmt gerade keinen Platz weg */
@OptIn(ExperimentalLayoutApi::class)
private val roomy: Boolean @Composable get() = bigText && !WindowInsets.isImeVisible

/** Platz in dp. `maxWidth` selbst merkt nicht, wenn jemand nur die Anzeigegröße ändert: Die Pixel bleiben dieselben, und die alte Aufteilung bliebe stehen. */
val BoxWithConstraintsScope.roomWide: Dp @Composable get() = with(LocalDensity.current) { constraints.maxWidth.toDp() }
val BoxWithConstraintsScope.roomHigh: Dp @Composable get() = with(LocalDensity.current) { constraints.maxHeight.toDp() }

/** Quer gehaltenes Handy */
val short: Boolean @Composable get() = LocalWindowInfo.current.containerDpSize.height < 480.dp
/** Und dazu die Tastatur offen: Es bleiben gut hundert Punkte. Die gehören dem, worin getippt wird. */
@OptIn(ExperimentalLayoutApi::class)
val tight: Boolean @Composable get() = short && WindowInsets.isImeVisible

/** Titel einer Ansicht mit einer leiseren Zeile darunter. Beide brechen um, am schmalen Handy stünde sonst nur der halbe Titel da. Mit offener Tastatur zählt jede Zeile für den Inhalt, ebenso bei `low`; von der zweiten bleibt dann `brief`. Was dort steht, wird nie gekürzt. `most`: so viele Zeilen hat der Titel, wenn der Platz knapp ist. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RowScope.HeadText(title: String, sub: String, modifier: Modifier = Modifier, style: TextStyle = Type.head, low: Boolean = false, brief: String? = null, most: Int = 1) {
  val c = LocalColors.current; val typing = low || WindowInsets.isImeVisible; val lines = if (typing || short) 1 else if (wraps) 8 else 2
  Column(Modifier.weight(1f).then(modifier).padding(vertical = 6.dp), Arrangement.Center) {
    Ellipsis(title, Modifier.semantics { heading() }, style, c.onLacquer, if (typing) most else if (short) (if (bigText) 1 else 2) else maxOf(lines, 3))
    if (sub.isNotEmpty() && !(typing && bigText)) Ellipsis(if (typing && brief != null) brief else sub, style = Type.small.copy(lineBreak = LineBreak.Heading), color = c.onLacquer2, lines = if (brief == null) lines else if (typing) 2 else 8)
  }
}

/** Eine Ansicht: Kopf aus Lack, darunter die glatte Arbeitsfläche. Am Tablet liegt die Fläche wie ein Blatt im Gehäuse. slim: Am quer gehaltenen Handy bleibt der Kopf einzeilig, und er weicht, wenn die Tastatur fast alles nimmt. typed: Im Kopf wird getippt. Dann ordnet er sich mit der Tastatur nicht um: Das Feld entstünde neu und verlöre den Fokus, die Tastatur ginge zu und mit dem Umbau wieder auf, ohne Ende. */
@Composable
fun Page(title: String?, modifier: Modifier = Modifier, lead: (@Composable () -> Unit)? = null, actions: @Composable RowScope.() -> Unit = {}, slim: Boolean = false, typed: Boolean = false, head: (@Composable RowScope.() -> Unit)? = null, body: @Composable ColumnScope.() -> Unit) {
  val c = LocalColors.current; val f = LocalFrame.current; val wide = LocalWide.current
  val named: @Composable RowScope.() -> Unit = head ?: { if (title != null) Heading(title, Modifier.weight(1f).padding(vertical = 8.dp), Type.title) }
  val bar = @Composable { below: Boolean ->
    Column(Modifier.fillMaxWidth().then(if (wide) Modifier else Modifier.lacquer().windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)))) {
      Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        if (f.back != null) IconButton("back", t("browser.back"), f.back) else Box(Modifier.width(12.dp))
        if (lead != null) { lead(); Box(Modifier.width(10.dp)) }
        if (below) Box(Modifier.weight(1f)) else named()
        Row(horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically, content = actions)
        if (f.other != null) IconButton("split", t("android.otherHalf"), f.other)
        if (f.close != null) IconButton("close", t("common.close"), f.close)
      }
      if (below) Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 5.dp), content = named)
    }
  }
  // Quer am Handy liegt neben der Kamera ein Rand, in dem nichts zu lesen wäre. Dort bleibt Lack, die Fläche beginnt daneben.
  val side = !wide && short
  Column(modifier.fillMaxSize().then(if (wide) Modifier else if (side) Modifier.lacquer() else Modifier.background(c.table))) {
    // Zwischen Marke und Knöpfen bliebe großer Schrift nur eine schmale Spalte. Der Titel bekommt dann eine eigene Zeile.
    if (slim && tight) Box(if (wide) Modifier else Modifier.fillMaxWidth().lacquer().windowInsetsTopHeight(WindowInsets.safeDrawing))
    else OnLacquer { if (!typed && roomy && !(slim && short) && (lead != null || head != null) && (f.back != null || f.close != null)) BoxWithConstraints { bar(roomWide < 560.dp) } else bar(false) }
    Column(Modifier.weight(1f).fillMaxWidth().then(if (wide) Modifier.clip(RoundedCornerShape(8.dp)).background(c.table) else if (side) Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)).background(c.table) else Modifier), content = body)
  }
}
/** Ränder, die am Handy unten und an der Seite frei bleiben müssen */
val pageInsets: WindowInsets @Composable get() = WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom)

/** Eine Liste, die ganz oben steht, bleibt dort. Von selbst hielte sie ihre oberste Zeile fest, und was darüber dazukommt, etwa „Braucht dich“, bliebe unsichtbar über dem Rand. `what`: der Inhalt */
@Composable
fun topList(vararg what: Any?): LazyListState {
  val list = rememberLazyListState()
  DisposableEffect(*what) { if (list.firstVisibleItemIndex == 0 && list.firstVisibleItemScrollOffset == 0 && !list.isScrollInProgress) list.requestScrollToItem(0); onDispose { } }
  return list
}
