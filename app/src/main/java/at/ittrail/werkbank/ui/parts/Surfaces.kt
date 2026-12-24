package at.ittrail.werkbank.ui.parts

import android.graphics.Matrix
import android.graphics.Shader
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalTextStyle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ImageShader
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import at.ittrail.werkbank.R
import at.ittrail.werkbank.ui.LocalColors
import at.ittrail.werkbank.ui.Type

/** Kachel, die sich in alle Richtungen wiederholt; `side` ist ihre Kantenlänge auf dem Bildschirm */
@Composable
private fun rememberTile(id: Int, side: Dp): Brush {
  val image = ImageBitmap.imageResource(id); val px = with(LocalDensity.current) { side.toPx() }
  return remember(image, px) {
    ShaderBrush(ImageShader(image, TileMode.Repeated, TileMode.Repeated).also { s: Shader -> s.setLocalMatrix(Matrix().apply { setScale(px / image.width, px / image.height) }) })
  }
}

/** Hammerschlaglack: das Gehäuse. Kopf, Fuß und Leiste. */
@Composable
fun Modifier.lacquer(): Modifier {
  val tile = rememberTile(R.drawable.hammerschlag, 300.dp); val c = LocalColors.current
  return drawBehind { drawRect(c.lacquer); drawRect(tile) }
}

/** Lochwand, an der die Marken hängen: oben im Schatten des Gehäuses, unten eine dunkle Kante. */
@Composable
fun Modifier.pegboard(): Modifier {
  val tile = rememberTile(R.drawable.lochwand, 28.dp); val c = LocalColors.current
  return drawWithCache {
    val shade = Brush.verticalGradient(listOf(Color.Black.copy(alpha = .3f), Color.Transparent), 0f, 7.dp.toPx())
    onDrawBehind { drawRect(c.wall); drawRect(tile); drawRect(shade); drawRect(Color.Black.copy(alpha = .35f), Offset(0f, size.height - 1.dp.toPx()), Size(size.width, 1.dp.toPx())) }
  }
}

/** Inhalt auf Lack: helle Schrift */
@Composable
fun OnLacquer(content: @Composable () -> Unit) = CompositionLocalProvider(LocalContentColor provides LocalColors.current.onLacquer, content = content)

private fun DrawScope.round(c: Color, r: Float, top: Float = 0f, bottom: Float = 0f, side: Float = 0f) =
  drawRoundRect(c, Offset(side, top), Size(size.width - 2 * side, size.height - top - bottom), CornerRadius(maxOf(0f, r - side)))

/** Ins Material eingelassen: Suchfeld im Lack, Zähler */
fun Modifier.sunk(color: Color, radius: Dp = 7.dp): Modifier = drawWithCache {
  val r = radius.toPx(); val shade = Brush.verticalGradient(listOf(Color.Black.copy(alpha = .3f), Color.Transparent), 0f, 4.dp.toPx())
  onDrawBehind { round(color, r); drawRoundRect(shade, cornerRadius = CornerRadius(r)); drawLine(Color.White.copy(alpha = .09f), Offset(r, size.height), Offset(size.width - r, size.height), 1.dp.toPx()) }
}

/** Erhabene Platte auf Lack: gewählter Eintrag, Knopf im Kopf */
fun Modifier.raised(color: Color, dark: Boolean, radius: Dp = 7.dp): Modifier = drawBehind {
  val r = radius.toPx(); val px = 1.dp.toPx()
  round(Color.Black.copy(alpha = if (dark) .4f else .22f), r); round(color, r, bottom = px)
  drawLine(Color.White.copy(alpha = if (dark) .07f else .16f), Offset(r * .8f, px / 2), Offset(size.width - r * .8f, px / 2), px)
}

/** Das gelbe Schild. Gelb heißt immer und nur „braucht dich“. */
@Composable
fun Modifier.sign(radius: Dp = 8.dp): Modifier {
  val c = LocalColors.current
  return drawBehind {
    val r = radius.toPx(); val px = 1.dp.toPx()
    drawRoundRect(Color.Black.copy(alpha = .22f), Offset(0f, 2 * px), size, CornerRadius(r))
    round(c.signLow, r); round(c.sign, r, bottom = 2 * px)
    drawLine(Color(0xFFFFE88F), Offset(r * .8f, px / 2), Offset(size.width - r * .8f, px / 2), px)
  }
}

/** Rand und kräftige Unterkante eines Knopfs */
fun Modifier.key(fill: Color, edge: Color, down: Boolean, radius: Dp = 7.dp): Modifier = drawBehind {
  val px = 1.dp.toPx(); val r = radius.toPx()
  round(edge, r, top = if (down) px else 0f); round(fill, r, top = if (down) 2 * px else px, bottom = if (down) px else 2 * px, side = px)
}

/** Geräte sind eckige Schilder aus Blech mit zwei Nieten, Projekte sind runde Marken. */
@Composable
fun MetalPlate(dim: Boolean, modifier: Modifier = Modifier, content: @Composable RowScope.() -> Unit) {
  val c = LocalColors.current
  val fill = if (c.dark) Color(if (dim) 0xFF8D978F else 0xFFC4CCC3) else Color(if (dim) 0xFFB9C1B7 else 0xFFE3E8DF)
  Row(
    modifier.drawBehind {
      val px = 1.dp.toPx(); val r = 4.dp.toPx()
      drawRoundRect(Color.Black.copy(alpha = .45f), Offset(0f, px), size, CornerRadius(r)); round(fill, r)
      drawLine(Color.White.copy(alpha = .55f), Offset(r, px / 2), Offset(size.width - r, px / 2), px)
    }.padding(start = 9.dp, end = 9.dp, top = 7.dp, bottom = 6.dp),
    Arrangement.spacedBy(9.dp), Alignment.CenterVertically,
  ) {
    CompositionLocalProvider(LocalContentColor provides Color(0xFF17201B), LocalTextStyle provides Type.head.copy(fontSize = Type.sub.fontSize * 1.2f)) { Rivet(); content(); Rivet() }
  }
}
@Composable private fun Rivet() = Box(Modifier.size(5.dp).background(Color(0xFF5D6A62), CircleShape))

/** Verblasst, was gerade nicht erreichbar ist */
fun Modifier.faded(on: Boolean, left: Float = .55f): Modifier = if (on) drawWithContent {
  // Größer als die Fläche selbst, sonst schnitte die Ebene Rand und Schatten einer Marke ab
  val m = 6.dp.toPx(); drawIntoCanvas { it.saveLayer(Rect(-m, -m, size.width + m, size.height + m), Paint().apply { alpha = left }); drawContent(); it.restore() }
} else this

/** Inhalt eines PCs, der gerade nicht da ist: Schrift zweiter Ordnung, aber weiter gut zu lesen */
@Composable
fun Dim(on: Boolean, color: Color = LocalColors.current.ink2, content: @Composable () -> Unit) = if (on) CompositionLocalProvider(LocalContentColor provides color, content = content) else content()
