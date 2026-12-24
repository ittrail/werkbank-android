package at.ittrail.werkbank.state

import android.content.Context
import androidx.compose.runtime.mutableStateMapOf
import at.ittrail.werkbank.device.Seal
import at.ittrail.werkbank.device.replace
import at.ittrail.werkbank.kern.KeyException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONException
import org.json.JSONObject
import java.io.File
import java.io.IOException

/** Angefangene Nachrichten, je Sitzung eine. Sie überleben das Ende der App und liegen verschlüsselt. */
class Drafts(ctx: Context, private val seal: Seal, private val scope: CoroutineScope) {
  private val file = File(ctx.noBackupFilesDir, "entwuerfe")
  private val all = mutableStateMapOf<String, String>()
  private val given = mutableStateMapOf<String, Int>()
  private var job: Job? = null
  /** Zwei zugleich schrieben sonst in dieselbe Zwischendatei */
  private val writing = Mutex()
  init {
    // Lässt sich nichts mehr lesen, sind die Entwürfe verloren, aber die App geht
    if (file.exists()) try { JSONObject(String(seal.open(file.readBytes()))).run { for (k in keys()) all[k] = getString(k) } } catch (_: KeyException) { } catch (_: JSONException) { } catch (_: IOException) { }
  }
  operator fun get(id: String): String = all[id].orEmpty()
  /** Von anderswo als aus dem Schreibfeld, etwa eine Nachricht, die nicht hinausging. Das Feld übernimmt es dann. */
  operator fun set(id: String, text: String) { typed(id, text); given[id] = given(id) + 1 }
  /** Wie oft das geschah. Nur daran richtet sich das Feld: Liefe das Getippte im Kreis, überschriebe eine alte Fassung die neueren Buchstaben. */
  fun given(id: String): Int = given[id] ?: 0
  fun typed(id: String, text: String) {
    if (text == this[id]) return
    if (text.isBlank()) all.remove(id) else all[id] = text
    job?.cancel(); job = scope.launch { delay(400); save() }
  }
  /** [text] ging hinaus. Was inzwischen dahinter getippt wurde, bleibt. */
  fun gone(id: String, text: String) { val now = this[id].trimStart(); if (now.startsWith(text)) this[id] = now.substring(text.length).trimStart() }
  /** Legt etwas dazu, ohne das Getippte zu stören */
  fun add(id: String, text: String) { val now = this[id]; this[id] = if (now.isBlank()) "$text " else now.trimEnd() + " " + text + " " }
  /** Vor dem Weggehen: Das System kann die App danach jederzeit beenden */
  fun flush() { if (job?.isActive == true) { job?.cancel(); scope.launch { save() } } }
  private suspend fun save() = writing.withLock { val s = JSONObject(all.toMap()).toString(); withContext(Dispatchers.IO) { runCatching { if (s == "{}") file.delete() else file.replace(seal.close(s.toByteArray())) } }; Unit }
}
