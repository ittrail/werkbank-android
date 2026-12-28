package at.ittrail.werkbank.state

import android.app.LocaleManager
import android.content.Context
import android.content.SharedPreferences
import android.os.Build
import android.os.LocaleList
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.edit
import kotlin.properties.ReadWriteProperty
import kotlin.reflect.KProperty

enum class Theme { Auto, Day, Night }

/** Einstellungen dieses Geräts. Lesen zeichnet neu, Schreiben legt sofort ab. */
@Stable
class Prefs(private val ctx: Context) {
  private val p: SharedPreferences = ctx.getSharedPreferences("einstellungen", Context.MODE_PRIVATE)
  private inner class Kept<T>(val key: String, first: T, val write: SharedPreferences.Editor.(String, T) -> Unit) : ReadWriteProperty<Prefs, T> {
    private var v by mutableStateOf(first)
    override fun getValue(thisRef: Prefs, property: KProperty<*>): T = v
    override fun setValue(thisRef: Prefs, property: KProperty<*>, value: T) { v = value; p.edit { write(key, value) } }
  }
  private fun lines(key: String) = Kept(key, p.getString(key, "").orEmpty().split('\n').filter(String::isNotEmpty)) { k, v -> putString(k, v.joinToString("\n")) }
  private fun flag(key: String, otherwise: Boolean) = Kept(key, p.getBoolean(key, otherwise)) { k, v -> putBoolean(k, v) }

  var theme by Kept("thema", Theme.entries.getOrElse(p.getInt("thema", 0)) { Theme.Auto }) { k, v -> putInt(k, v.ordinal) }
  var fontSize by Kept("schrift", p.getFloat("schrift", 12f)) { k, v -> putFloat(k, v) }
  /** Vordergrunddienst: Meldungen kommen sofort */
  var background by flag("hintergrund", false)
  /** Auf dem Sperrbildschirm steht nur, dass etwas wartet, nicht was */
  var discreet by flag("verschwiegen", true)
  /** Von Hand gewählt; solange niemand wählt, gilt die Sperre, sobald irgendwo „Arbeiten“ erlaubt ist */
  var lock by Kept("sperre", if (p.contains("sperre")) p.getBoolean("sperre", true) else null) { k, v -> if (v == null) remove(k) else putBoolean(k, v) }
  var lockAfter by Kept("sperreNach", p.getInt("sperreNach", 60)) { k, v -> putInt(k, v) }
  var hideInRecents by flag("verdecken", true)
  var screenshots by flag("bildschirmfotos", true)
  /** Vorschaubilder und Videos nur ohne Volumentarif */
  var saveData by flag("sparen", false)
  var demo by flag("beispiel", false)
  var onlyRunning by flag("nurLaufende", false)
  var speakTerminal by flag("terminalVorlesen", false)
  /** Zuletzt geöffnete Sitzungen, neueste vorn */
  var recent by lines("zuletzt")
  fun visited(id: String) { if (recent.firstOrNull() != id) recent = (listOf(id) + recent.filter { it != id }).take(12) }

  /** Dateien, die gerade auf diesem Gerät abgelegt werden: Ort und Name, siehe [save] */
  var unfinished by lines("unfertig")

  private var oldLanguage by Kept("sprache", p.getString("sprache", "").orEmpty()) { k, v -> putString(k, v) }
  /** „“ = wie das System. Ab Android 13 führt das System die Sprache je App, dort steht sie auch in dessen Einstellungen. */
  var language: String
    get() = if (Build.VERSION.SDK_INT >= 33) ctx.getSystemService(LocaleManager::class.java).applicationLocales.let { if (it.isEmpty) "" else it[0].language } else oldLanguage
    set(v) { if (Build.VERSION.SDK_INT >= 33) ctx.getSystemService(LocaleManager::class.java).applicationLocales = if (v.isEmpty()) LocaleList.getEmptyLocaleList() else LocaleList.forLanguageTags(v) else oldLanguage = v }
}
