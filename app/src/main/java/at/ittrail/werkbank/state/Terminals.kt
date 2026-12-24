package at.ittrail.werkbank.state

import android.content.res.Resources
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import at.ittrail.werkbank.kern.InternalException
import at.ittrail.werkbank.kern.Os
import at.ittrail.werkbank.kern.Term
import at.ittrail.werkbank.kern.TermSink
import at.ittrail.werkbank.terminal.TerminalOptions
import at.ittrail.werkbank.terminal.TerminalPort
import at.ittrail.werkbank.terminal.TerminalState
import kotlinx.coroutines.delay

/** Ein Terminal auf einem PC, wie es hier zu sehen ist. Der Bildschirm bleibt stehen, auch wenn gerade niemand hinschaut. */
@Stable
class TerminalOf(private val all: Terminals, private val pty: String) : TermSink, TerminalPort {
  /** ConPTY zeichnet nach einem Größenwechsel selbst neu, das gibt es nur unter Windows */
  val screen = TerminalState(this, TerminalOptions(conpty = (all.store.client?.osOf(pty) ?: Os.WINDOWS) == Os.WINDOWS))
  private var term: Term? = null
  private var viewers = 0
  private var left = 0L
  val shown: Boolean get() = viewers > 0
  /** War schon einmal ganz da. Das bleibt stehen, auch wenn die Verbindung abreißt. */
  @Volatile var had = false; private set
  var ended by mutableStateOf<Int?>(null); private set
  /** Am PC gerade nicht zu haben: nicht mehr freigegeben, oder der PC ist neu gestartet. Welches von beiden, verrät er nicht. */
  var gone by mutableStateOf(false); private set
  /** Der Mensch schlägt es neu auf. Ob es noch zu Ende ist, sagt dann der PC. */
  fun again() { ended = null }

  /** Hängt sich an, solange es zu sehen ist. Der Kern hält eine Minute lang fest, wo es weitergeht. */
  fun show() { if (viewers++ == 0) { screen.away(); term = all.store.client?.attach(pty, this, screen.hasContent && ended == null && System.currentTimeMillis() - left < 55_000) } }
  fun hide() { if (--viewers == 0) { release(); left = System.currentTimeMillis() } }
  override fun refresh() { if (shown) { release(); term = all.store.client?.attach(pty, this, screen.hasContent && ended == null) } }
  private fun release() { term?.run { detach(); close() }; term = null }
  /** Schickt eine Nachricht ab, auch wenn gerade der Verlauf zu sehen ist. Der Kern lässt sich zwischen Einfügen und Enter etwas Zeit, so lange bleibt es angehängt. */
  fun send(text: String) { show(); term?.sendPrompt(text); all.store.scope.launchHere { delay(2_000); hide() } }

  // Kommt wieder etwas, ist es weder fort noch zu Ende: Der PC kann eine Freigabe wegnehmen und wiedergeben
  override fun reset() { screen.reset(); back() }
  override fun resumed() { screen.resumed(); back() }
  private fun back() = all.store.scope.launchHere { gone = false; ended = null }
  /** Gerade nicht zu haben. Es bleibt angehängt, und was dasteht, bleibt stehen, bis es wiederkommt. Was gerade noch nachkommen sollte, kommt nicht mehr. */
  override fun away() { screen.caughtUp(); screen.away(); all.store.scope.launchHere { gone = true } }
  override fun caughtUp() { screen.caughtUp(); had = true }
  override fun data(bytes: ByteArray) = screen.data(bytes)
  // `by` nennt immer den PC, auch wenn ein anderes Handy die Größe bestimmt. Gezeigt wird deshalb kein Name.
  override fun size(cols: UShort, rows: UShort, mine: Boolean, by: String) = screen.size(cols.toInt(), rows.toInt(), mine)
  override fun ended(code: Int) { screen.ended(code); all.store.scope.launchHere { gone = false; ended = code } }

  override fun write(bytes: ByteArray) { term?.write(bytes) }
  override suspend fun answer(bytes: ByteArray): Boolean {
    val done = try { term?.answer(bytes) == true } catch (_: InternalException) { false }
    if (done) all.store.answered(pty)
    return done
  }
  override fun paste(text: String) { term?.paste(text) }
  // Einmal zu oft fragen ist besser als ein Befehl, den niemand wollte
  override suspend fun runsAtOnce(text: String): Int = try { term?.runsAtOnce(text)?.toInt() ?: 0 } catch (_: InternalException) { text.count { it == '\n' } }
  override fun resize(cols: Int, rows: Int) { all.size = cols.toUShort() to rows.toUShort(); term?.resize(cols.toUShort(), rows.toUShort()) }
  override fun takeSize() { term?.takeSize() }
  fun close() { release(); screen.close() }
}

class Terminals(val store: Store) {
  private val all = LinkedHashMap<String, TerminalOf>(8, .75f, true)
  /** Spalten und Zeilen für das nächste neue Terminal: so groß wie das zuletzt gezeigte, vorher aus der Bildschirmgröße geschätzt */
  var size: Pair<UShort, UShort> = Resources.getSystem().displayMetrics.run { val cell = store.prefs.fontSize * scaledDensity(this); (widthPixels / (cell * .6f)).toInt().coerceIn(20, 200).toUShort() to (heightPixels * .6f / (cell * 1.25f)).toInt().coerceIn(12, 80).toUShort() }
  operator fun get(pty: String): TerminalOf {
    all[pty]?.let { return it }
    // Bildschirme mit Rollspeicher sind groß; was niemand sieht, darf gehen
    if (all.size >= 5) all.entries.firstOrNull { !it.value.shown }?.let { all.remove(it.key); it.value.close() }
    return TerminalOf(this, pty).also { all[pty] = it }
  }
  /** Steht von diesem Terminal noch etwas da? */
  fun holds(pty: String): Boolean = all[pty]?.had == true
  fun clear() { all.values.forEach(TerminalOf::close); all.clear() }
}
private fun scaledDensity(m: android.util.DisplayMetrics) = m.density * Resources.getSystem().configuration.fontScale
