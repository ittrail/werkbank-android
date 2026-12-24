package at.ittrail.werkbank.text

import android.content.res.Resources
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.platform.LocalResources
import at.ittrail.werkbank.kern.Phrase
import java.text.NumberFormat
import java.util.Locale

/** Text in der Sprache der Oberfläche. Schlüssel wie am Desktop, `n` bestimmt die Mehrzahl, Zahlen werden passend geschrieben. */
@Composable @ReadOnlyComposable
fun t(key: String, vararg p: Pair<String, Any>): String = LocalResources.current.t(key, *p)

/** Ein Satz aus dem Kern */
@Composable @ReadOnlyComposable
fun t(p: Phrase): String = LocalResources.current.t(p)

fun Resources.t(p: Phrase): String = fill(p.key, p.params)
fun Resources.t(key: String, vararg p: Pair<String, Any>): String = fill(key, p.toMap())

private val HOLE = Regex("\\{(\\w+)\\}")
private fun Resources.fill(key: String, p: Map<String, Any>): String {
  // Unbekanntes von einer neueren Werkbank bleibt lesbar, statt zu stören
  val id = TextTable.ids[key] ?: return p["text"]?.toString() ?: key
  val raw = if (id < 0) getQuantityString(-id, p["n"]?.toString()?.toIntOrNull() ?: 0) else getString(id)
  if (p.isEmpty()) return raw
  return HOLE.replace(raw) { m -> when (val v = p[m.groupValues[1]]) { null -> m.value; is Number -> number(v); is String -> if (m.groupValues[1] == "n") v.toLongOrNull()?.let(::number) ?: v else v; else -> v.toString() } }
}
/** Sprache der Oberfläche samt Region des Geräts */
val Resources.locale: Locale get() = configuration.locales[0]
private fun Resources.number(n: Number): String = NumberFormat.getInstance(locale).format(n)
