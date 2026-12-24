package at.ittrail.werkbank.ui.parts

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.graphics.toColorInt
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import at.ittrail.werkbank.design.Glyphs
import at.ittrail.werkbank.design.Palette
import at.ittrail.werkbank.kern.AttentionReason
import at.ittrail.werkbank.kern.LiveStatus
import at.ittrail.werkbank.kern.PeerStatus
import at.ittrail.werkbank.kern.Project
import at.ittrail.werkbank.kern.Session
import at.ittrail.werkbank.ui.LocalColors
import at.ittrail.werkbank.ui.LocalStill
import at.ittrail.werkbank.ui.Punched
import kotlinx.coroutines.delay

/* ---------------------------------------------------------------- Zeichen */

/** Die Pfade liegen im 16er-Raster und werden nur einmal gelesen. */
private val glyphs = HashMap<String, Path>()
private fun glyph(n: String): Path = glyphs.getOrPut(n) { PathParser().parsePathString(Glyphs.paths.getValue(n)).toPath() }

@Composable
fun Icon(n: String, modifier: Modifier = Modifier, size: Dp = 20.dp, tint: Color = LocalContentColor.current, fill: Boolean = false) = Canvas(modifier.size(size)) {
  val dots = n == "dots"
  scale(this.size.width / 16f, Offset.Zero) {
    if (fill) drawPath(glyph(n), tint, style = Fill)
    drawPath(glyph(n), tint, style = Stroke(if (dots) 2.4f else 1.5f, cap = if (dots || n == "board") StrokeCap.Round else StrokeCap.Square, join = StrokeJoin.Miter))
  }
}

/** Zwei Schilder, dazwischen die Leitung: ganz, unterbrochen oder erst als Punkt. Der Zustand steckt in der Form, nicht in der Farbe. */
enum class Wire { On, Dial, Off }
fun wireOf(s: PeerStatus): Wire = when (s) { PeerStatus.CONNECTED -> Wire.On; PeerStatus.CONNECTING -> Wire.Dial; else -> Wire.Off }
private val plates by lazy { PathParser().parsePathString("M1.2 5.2h3.3v5.6H1.2zM11.5 5.2h3.3v5.6h-3.3z").toPath() }

@Composable
fun LinkMark(wire: Wire, modifier: Modifier = Modifier, size: Dp = 22.dp, tint: Color = LocalContentColor.current) = Canvas(modifier.size(size)) {
  scale(this.size.width / 16f, Offset.Zero) {
    drawPath(plates, tint, style = Stroke(1.5f, cap = StrokeCap.Square))
    when (wire) { Wire.On -> drawLine(tint, Offset(5.4f, 8f), Offset(10.6f, 8f), 1.5f, StrokeCap.Square); Wire.Dial -> drawLine(tint, Offset(7.7f, 8f), Offset(8.3f, 8f), 1.5f, StrokeCap.Square); Wire.Off -> {} }
  }
}

/* ---------------------------------------------------------------- Projektmarke */

private fun disc(small: Boolean): Path = Path().apply {
  fillType = PathFillType.EvenOdd
  addOval(Rect(0f, 0f, 24f, 24f))
  addOval(if (small) Rect(8.6f, 4.2f, 15.4f, 11f) else Rect(10.25f, 2.1f, 13.75f, 5.6f))
}
private val bigDisc by lazy { disc(false) }
private val smallDisc by lazy { disc(true) }

/** Farbe des Punkts je Gegenstelle, '' = keine eigene */
val LocalPeerColors = staticCompositionLocalOf<Map<String, String>> { emptyMap() }

/** Die Projektmarke, dazu der Punkt für den PC */
@Composable
fun Token(p: Project?, size: Dp, modifier: Modifier = Modifier, hung: Boolean = false, dot: Boolean = true) = Disc(p?.hue?.toInt() ?: 11, p?.mark ?: "?", size, modifier, hung) {
  if (dot && p != null) LocalPeerColors.current[p.peer]?.let { PeerDot(it, maxOf(6.dp, size * .28f), Modifier.align(Alignment.BottomEnd)) }
}
/** Gelochte Emaille-Scheibe mit zwei eingeschlagenen Buchstaben. `hung` = sie hängt an einem Haken der Lochwand. */
@Composable
fun Disc(hue: Int, mark: String, size: Dp, modifier: Modifier = Modifier, hung: Boolean = false, dot: @Composable BoxScope.() -> Unit = {}) {
  val color = Color(Palette.marken[hue.mod(12)]); val small = size < 18.dp
  Box(modifier.size(size).clearAndSetSemantics {}.drawWithCache {
    val shape = if (small) smallDisc else bigDisc; val k = this.size.width / 24f; val drop = (if (hung) 2.5.dp else 1.dp).toPx() / k
    onDrawBehind {
      scale(k, Offset.Zero) {
        if (hung) translate(top = drop * .55f) { drawPath(shape, Color.Black.copy(alpha = .2f), style = Stroke(1.4f)) }
        translate(top = drop) { drawPath(shape, Color.Black.copy(alpha = .42f)) }
        drawPath(shape, color); drawPath(shape, Color.White.copy(alpha = .62f), style = Stroke(.9f))
        // Der Haken, an dem sie hängt
        if (hung) { drawCircle(Color.Black.copy(alpha = .7f), 1.9f, Offset(12f, 4.1f)); drawCircle(Color(0xFFD9DED6), 1.8f, Offset(12f, 3.5f)) }
      }
    }
  }, Alignment.Center) {
    // Die Buchstaben gehören zur Scheibe und wachsen mit ihr, nicht mit der Schriftgröße
    if (!small) Text(mark, Modifier.offset(y = size * .13f), Color.White, style = with(LocalDensity.current) { TextStyle(fontFamily = Punched, fontWeight = FontWeight.Bold, fontSize = (size * .47f).toSp(), lineHeight = (size * .47f).toSp()) }, softWrap = false, maxLines = 1)
    dot()
  }
}

/** Winziger Punkt: auf welchem PC das Projekt liegt. Heller Kern, dunkler Ring; auf Emaille trägt der Kern, auf hellem Grund der Ring. */
@Composable
fun PeerDot(color: String, size: Dp, modifier: Modifier = Modifier) {
  val fill = remember(color) { runCatching { Color(color.toColorInt()) }.getOrDefault(Color(0xFFE9EDE6)) }
  Canvas(modifier.size(size)) { drawCircle(Color(0xFF131A16), this.size.width / 2 + 1.5.dp.toPx()); drawCircle(fill) }
}

/* ---------------------------------------------------------------- Zeichen von Claude Code */

/** Ein Takt für alle Zeichen, damit sie im Gleichschritt wechseln wie im Terminal. Gelesen wird er erst beim Zeichnen. */
val LocalBeat = staticCompositionLocalOf<State<Boolean>> { mutableStateOf(false) }
@Composable
fun rememberBeat(): State<Boolean> {
  val beat = remember { mutableStateOf(false) }; val still = LocalStill.current; val owner = LocalLifecycleOwner.current
  if (!still) LaunchedEffect(owner) { owner.repeatOnLifecycle(Lifecycle.State.RESUMED) { while (true) { delay(950); beat.value = !beat.value } } }
  return beat
}

enum class Mark { Parked, Ready, Busy, Shell, Needs }
fun markOf(s: Session): Mark {
  val now = s.live?.status ?: return if (s.attention?.reason == AttentionReason.WAITING) Mark.Needs else Mark.Parked
  return when {
    now == LiveStatus.BUSY || now == LiveStatus.STARTING || s.icon == "◐" || s.icon == "◑" -> if (now == LiveStatus.SHELL) Mark.Shell else Mark.Busy
    s.attention != null || now == LiveStatus.WAITING -> Mark.Needs
    now == LiveStatus.SHELL -> Mark.Shell
    else -> Mark.Ready
  }
}

/** Dasselbe Zeichen, das Claude Code in den Tab schreibt: ✳ bereit, bei der Arbeit im Wechsel ◐ und ◑. Selbst gezeichnet, denn manche Geräte machen aus ✳ ein Emoji. */
@Composable
fun ClaudeMark(mark: Mark, modifier: Modifier = Modifier, size: Dp = 20.dp, onLacquer: Boolean = false, plain: Boolean = false) {
  val c = LocalColors.current; val beat = LocalBeat.current
  val color = when (mark) {
    Mark.Needs -> c.onSign
    Mark.Busy, Mark.Shell -> if (onLacquer) c.busyOnLacquer else c.green
    Mark.Parked -> if (onLacquer) c.onLacquer2 else c.ink2
    Mark.Ready -> if (onLacquer) c.onLacquer else c.ink
  }
  Canvas(modifier.size(size)) {
    if (mark == Mark.Needs && !plain) drawRoundRect(c.sign, cornerRadius = CornerRadius(4.dp.toPx()))
    if (mark == Mark.Busy || mark == Mark.Shell) half(color, beat.value) else star(color, if (mark == Mark.Parked) .8f else 1f)
  }
}
private fun DrawScope.star(c: Color, a: Float) {
  val l = size.width * .34f; val d = l * .7071f; val m = center; val w = size.width * .07f
  for (o in arrayOf(Offset(l, 0f), Offset(0f, l), Offset(d, d), Offset(d, -d))) drawLine(c, m - o, m + o, w, StrokeCap.Round, alpha = a)
}
private fun DrawScope.half(c: Color, right: Boolean) {
  val r = size.width * .34f; val box = Offset(center.x - r, center.y - r); val s = Size(2 * r, 2 * r)
  drawCircle(c, r, style = Stroke(size.width * .075f)); drawArc(c, if (right) -90f else 90f, 180f, true, box, s)
}
