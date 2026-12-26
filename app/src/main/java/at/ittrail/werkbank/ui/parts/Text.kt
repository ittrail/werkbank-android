package at.ittrail.werkbank.ui.parts

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text as Plain
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.Hyphens
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import at.ittrail.werkbank.ui.Mono
import at.ittrail.werkbank.ui.Type

/** Dateinamen, Pfade und Adressen. Ein Trennstrich sähe darin aus wie ein Teil des Namens. */
private val NAME = Regex("""[\\/@]|[A-Za-z0-9]\.[A-Za-z]""")

/** Text wie der aus Material. Bei großer Schrift und in Titeln über mehrere Zeilen bleiben Zahl und Einheit beisammen, und ein Wort, das allein nicht in die Zeile passt, bricht an einer Silbe. */
@Composable
fun Text(text: String, modifier: Modifier = Modifier, color: Color = Color.Unspecified, style: TextStyle = LocalTextStyle.current, textAlign: TextAlign? = null, softWrap: Boolean = true, maxLines: Int = Int.MAX_VALUE, overflow: TextOverflow = TextOverflow.Clip) {
  if (!bigText && maxLines !in 2..8 || !softWrap || style.fontFamily == Mono) { Plain(if (style.fontFamily == Mono) text else glued(text), modifier, color, style = style, textAlign = textAlign, softWrap = softWrap, maxLines = maxLines, overflow = overflow); return }
  val laid = remember(text) { roomy(text) }; val name = remember(text) { NAME.containsMatchIn(text) }; var torn by remember(text) { mutableStateOf(false) }
  Plain(laid, modifier, color, style = if (torn) style.copy(hyphens = Hyphens.Auto) else style, textAlign = textAlign, maxLines = maxLines, overflow = overflow, onTextLayout = { if (!torn && !name && it.tears()) torn = true })
}

@Composable
fun Text(text: AnnotatedString, modifier: Modifier = Modifier, color: Color = Color.Unspecified, style: TextStyle = LocalTextStyle.current, softWrap: Boolean = true, maxLines: Int = Int.MAX_VALUE, overflow: TextOverflow = TextOverflow.Clip, laid: (TextLayoutResult) -> Unit = {}) {
  val big = bigText; var torn by remember(text) { mutableStateOf(false) }
  Plain(text, modifier, color, style = if (torn) style.copy(hyphens = Hyphens.Auto) else style, softWrap = softWrap, maxLines = maxLines, overflow = overflow, onTextLayout = { if (big && softWrap && !torn && it.tears()) torn = true else laid(it) })
}
/** Reißt der Umbruch ein Wort auseinander? Erst dann wird getrennt, sonst stünde in jeder zweiten Überschrift ein Trennstrich. */
private fun TextLayoutResult.tears(): Boolean { val s = layoutInput.text; return (0 until lineCount - 1).any { val e = getLineEnd(it); e in 1 until s.length && s[e - 1].isLetter() && s[e].isLetter() } }

/** Zahl und Einheit, Tag und Monat */
private val UNIT = Regex("""(\d) (?=(B|KB|MB|GB|min|h|s)\b)|(\d\.) (?=\p{Lu})""")
/** Nach diesem Schrägstrich darf keine Zeile enden: /loop, km/h */
private val SLASH = Regex("""(?<![\p{L}\p{N}/:])/(?=\p{L})|(?<=\b\p{L}{1,2})/(?=\p{L}{1,2}\b)""")
internal fun slashes(text: String): Set<Int> = if ('/' in text) SLASH.findAll(text).map { it.range.first }.toSet() else emptySet()
internal fun glued(text: String): String = if ('/' in text) text.replace(SLASH, "/\u2060") else text
private val LONG = Regex("""\S{20,}"""); private val JOINT = Regex("""[\\/](?=\S)|(?<=[\p{L}\p{N}])[._+-](?=[\p{L}\p{N}])""")
internal fun roomy(text: String): String = glued(if (ZERO in text) text else LONG.replace(text) { folds(it.value) }).replace(UNIT) { it.value.dropLast(1) + "\u00A0" }.replace(" …", "\u00A0…")
private const val ZERO = '\u200B'

/** Eine Zeile, die bei Platzmangel endet. Bei großer Schrift bricht sie um, dann geht nichts verloren; `lines` legt für Vorschauen eine feste Zahl fest. */
@Composable
fun Ellipsis(text: String, modifier: Modifier = Modifier, style: TextStyle = Type.body, color: Color = LocalContentColor.current, lines: Int = if (wraps) 8 else 1) = Text(text, modifier, color, style, maxLines = lines, overflow = TextOverflow.Ellipsis)

/** So viele Zeilen darf der Titel einer Sitzung in Listen haben: Man soll ihn erkennen, ohne sie zu öffnen */
val titleLines: Int @Composable get() = if (wraps) 8 else 2

/** Ein Pfad oder eine Adresse, die nach ihren Trennern umbricht. Das Laufwerk steht nie allein in einer Zeile, `://` bleibt ganz. */
internal fun folds(path: String): String = path.replace(":\\", ":\u2060\\").replace(JOINT) { if (it.value == "/" && path.getOrNull(it.range.first + 1) == '/') "/" else it.value + ZERO }

/** Text und Knopf nebeneinander, bei großer Schrift untereinander: Sonst bliebe dem Text eine Spalte für wenige Buchstaben. */
@Composable
fun Beside(modifier: Modifier = Modifier, gap: Dp = 10.dp, act: (@Composable () -> Unit)?, below: Boolean = bigText, text: @Composable (Modifier) -> Unit) =
  if (below && act != null) Column(modifier, Arrangement.spacedBy(4.dp)) { text(Modifier.fillMaxWidth()); act() }
  else Row(modifier, Arrangement.spacedBy(gap), Alignment.CenterVertically) { text(Modifier.weight(1f)); act?.invoke() }
