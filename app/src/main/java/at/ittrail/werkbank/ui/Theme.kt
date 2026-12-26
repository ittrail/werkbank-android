package at.ittrail.werkbank.ui

import android.provider.Settings
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.text.selection.LocalTextSelectionColors
import androidx.compose.foundation.text.selection.TextSelectionColors
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.sp
import at.ittrail.werkbank.R
import at.ittrail.werkbank.design.Palette

/** Farben des Themas. Gelb (`sign`) heißt immer und nur „braucht dich“, Rot heißt Löschen oder Aufnahme. */
@Immutable
class Colors(p: Palette.Set, val dark: Boolean) {
  /** Alles, auch die Farben nur eines Bausteins */
  val set = p
  val lacquer = Color(p.lack); val lacquerHigh = Color(p.lackHoch); val lacquerLow = Color(p.lackTief); val lacquerLine = Color(p.lackLinie)
  val onLacquer = Color(p.lackInk); val onLacquer2 = Color(p.lackInk2)
  val table = Color(p.tisch); val table2 = Color(p.tisch2); val table3 = Color(p.tisch3)
  val ink = Color(p.ink); val ink2 = Color(p.ink2); val line = Color(p.linie); val line2 = Color(p.linie2)
  val green = Color(p.gruen); val greenLight = Color(p.gruenHell); val onGreen = Color(p.aufGruen)
  val sign = Color(p.schild); val onSign = Color(p.schildInk); val signLow = Color(p.schildTief)
  val red = Color(p.rot); val onRed = Color(p.aufRot)
  val glass = Color(p.glas); val focus = Color(p.fokus)
  /** Schrift zweiter Ordnung auf dem gelben Schild */
  val onSign2 = Color(p.schildInk2)
  /** Bei der Arbeit, auf Lack */
  val busyOnLacquer = Color(p.lackGruen)
  val wall = Color(p.wand)
}

val LocalColors = staticCompositionLocalOf { Colors(Palette.tag, false) }
/** Der Mensch will keine Bewegung */
val LocalStill = staticCompositionLocalOf { false }

val Engraved = FontFamily(Font(R.font.ddin, FontWeight.Normal), Font(R.font.ddin_bold, FontWeight.Bold))
val Punched = FontFamily(Font(R.font.ddin_condensed_bold, FontWeight.Bold))
val Mono = FontFamily(Font(R.font.cascadia_mono, FontWeight.Normal), Font(R.font.cascadia_mono_bold, FontWeight.Bold))

/** Fließtext in der Systemschrift, Überschriften, Marken und Zahlen in D-DIN */
object Type {
  private val calm = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None)
  val body = TextStyle(fontSize = 16.sp, lineHeight = 23.sp, lineHeightStyle = calm)
  val strong = body.copy(fontWeight = FontWeight.SemiBold, lineHeight = 21.sp)
  val second = body.copy(fontSize = 14.sp, lineHeight = 19.sp)
  val small = body.copy(fontSize = 13.sp, lineHeight = 17.sp)
  val button = body.copy(fontWeight = FontWeight.SemiBold, fontSize = 15.sp, lineHeight = 20.sp)
  val huge = engraved(28, 32)
  val title = engraved(21, 25)
  val head = engraved(19, 23)
  val sub = engraved(15, 19)
  val num = engraved(13, 16)
  val peg = TextStyle(fontFamily = Punched, fontWeight = FontWeight.Bold, fontSize = 14.sp, lineHeight = 17.sp, letterSpacing = 0.2.sp, lineHeightStyle = calm)
  val mono = body.copy(fontFamily = Mono, fontSize = 13.sp, lineHeight = 19.sp)
  val read = body.copy(lineHeight = 25.sp, lineBreak = LineBreak.Paragraph)
  private fun engraved(size: Int, line: Int) = TextStyle(fontFamily = Engraved, fontWeight = FontWeight.Bold, fontSize = size.sp, lineHeight = line.sp, letterSpacing = 0.15.sp, lineHeightStyle = calm, lineBreak = LineBreak.Heading)
}

@Composable
fun WerkbankTheme(dark: Boolean, content: @Composable () -> Unit) {
  val c = remember(dark) { Colors(if (dark) Palette.nacht else Palette.tag, dark) }
  // Material dient nur als Unterbau (Blätter, Wellen beim Tippen). Was davon zu sehen ist, trägt unsere Farben.
  val scheme = remember(c) {
    (if (dark) darkColorScheme() else lightColorScheme()).copy(
      primary = c.green, onPrimary = c.onGreen, primaryContainer = c.greenLight, onPrimaryContainer = c.ink, secondary = c.green, onSecondary = c.onGreen,
      background = c.table, onBackground = c.ink, surface = c.table, onSurface = c.ink, onSurfaceVariant = c.ink2, surfaceVariant = c.table3,
      secondaryContainer = c.greenLight, onSecondaryContainer = c.ink, tertiary = c.green, onTertiary = c.onGreen, tertiaryContainer = c.greenLight, onTertiaryContainer = c.ink,
      surfaceContainer = c.table, surfaceContainerLowest = c.table, surfaceContainerLow = c.table, surfaceContainerHigh = c.table, surfaceContainerHighest = c.table2, surfaceTint = c.table,
      outline = c.line2, outlineVariant = c.line, error = c.red, onError = c.onRed, scrim = Color(0xFF0F1612),
    )
  }
  val ctx = LocalContext.current
  val still = remember(ctx) { Settings.Global.getFloat(ctx.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f }
  MaterialTheme(colorScheme = scheme) {
    CompositionLocalProvider(
      LocalColors provides c, LocalStill provides still, LocalContentColor provides c.ink, LocalTextStyle provides Type.body, LocalIndication provides ripple(),
      LocalTextSelectionColors provides TextSelectionColors(handleColor = c.green, backgroundColor = c.green.copy(alpha = .28f)), content = content,
    )
  }
}
