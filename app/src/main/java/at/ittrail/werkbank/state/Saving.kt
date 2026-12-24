package at.ittrail.werkbank.state

import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import android.system.ErrnoException
import android.system.OsConstants
import at.ittrail.werkbank.kern.FileKind
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** Eine Datei vom PC kommt gerade auf dieses Gerät */
class Saving(val name: String) { internal var job: Job? = null; fun stop() { job?.cancel() } }

/**
 * Legt eine Datei vom PC dort ab, wo der Mensch es im Dialog des Systems gewählt hat. Der Dialog hat sie schon angelegt, noch leer: Kommt sie nicht ganz an,
 * verschwindet sie wieder. Wer dort eine vorhandene Datei gewählt hat, behält sie, solange vom PC nichts da ist.
 */
fun Store.save(id: String, name: String, to: Uri) {
  val x = Saving(name); savings.add(x)
  x.job = scope.launch {
    val note = "$to ${Uri.encode(name)}"; var ours = false; var whole = false
    // Was dort liegt, ist ab jetzt unfertig. Auch wenn der Prozess endet, muss es noch jemand wegräumen können.
    fun claim() { if (ours) return; ours = true; prefs.unfinished += note; try { app.contentResolver.takePersistableUriPermission(to, ACCESS) } catch (_: SecurityException) { } }
    try {
      if (withContext(Dispatchers.IO) { empty(to) }) claim()
      // Der Dialog gehört einer anderen App. Stand er länger offen, ruht die Verbindung und braucht danach einen Moment.
      withTimeoutOrNull(10_000) { while (withContext(Dispatchers.Default) { client?.rights(id)?.online } != true) delay(200) }
      val from = ask(phrase("android.saveLost", "name" to name)) { file(FileKind.ASSET, id, null) } ?: return@launch
      withContext(Dispatchers.IO) {
        File(from).inputStream().use { i -> checkNotNull(app.contentResolver.openOutputStream(to, "wt")).use { o -> withContext(Dispatchers.Main) { claim() }; val b = ByteArray(1 shl 16); while (true) { ensureActive(); val n = i.read(b); if (n < 0) break; o.write(b, 0, n) } } }
      }
      whole = true; say(phrase("android.saved", "name" to name))
    } catch (e: CancellationException) { throw e } catch (e: Exception) {
      // Was hinter dem gewählten Ort steckt, ist eine fremde App, und die wirft auch anderes als IOException
      say(phrase(if (full(e)) "android.saveFull" else "android.saveFailed", "name" to name), true)
    } finally {
      savings.remove(x)
      if (ours) withContext(NonCancellable) { if (whole) forget(note, to) else drop(note, to) }
    }
  }
}
/** Was beim Speichern vom Ende des Prozesses erwischt wurde, verschwindet beim nächsten Start, und der Mensch erfährt es. */
fun Store.tidy() { for (note in prefs.unfinished) scope.launch { val (to, name) = note.split(' ', limit = 2); drop(note, Uri.parse(to)); say(phrase("android.saveCut", "name" to Uri.decode(name)), true) } }

private const val ACCESS = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
private suspend fun Store.drop(note: String, to: Uri) { withContext(Dispatchers.IO) { try { DocumentsContract.deleteDocument(app.contentResolver, to) } catch (_: Exception) { } }; forget(note, to) }
private fun Store.forget(note: String, to: Uri) { prefs.unfinished -= note; try { app.contentResolver.releasePersistableUriPermission(to, ACCESS) } catch (_: SecurityException) { } }
private fun Store.empty(u: Uri): Boolean = try { app.contentResolver.query(u, arrayOf(OpenableColumns.SIZE), null, null, null)?.use { it.moveToFirst() && !it.isNull(0) && it.getLong(0) == 0L } == true } catch (_: Exception) { false }
private fun full(e: Throwable): Boolean = generateSequence(e) { it.cause }.any { it is ErrnoException && (it.errno == OsConstants.ENOSPC || it.errno == OsConstants.EDQUOT) }
