package at.ittrail.werkbank.state

import android.app.Application
import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.content.res.Configuration
import android.content.res.Resources
import android.os.Build
import android.os.PersistableBundle
import android.provider.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import at.ittrail.werkbank.BuildConfig
import at.ittrail.werkbank.device.Connectivity
import at.ittrail.werkbank.device.KeystoreIdentity
import at.ittrail.werkbank.device.KeystoreVault
import at.ittrail.werkbank.device.Seal
import at.ittrail.werkbank.device.forgetAll
import at.ittrail.werkbank.kern.Client
import at.ittrail.werkbank.kern.Fail
import at.ittrail.werkbank.kern.InternalException
import at.ittrail.werkbank.kern.Level
import at.ittrail.werkbank.kern.LiveStatus
import at.ittrail.werkbank.kern.MessageKind
import at.ittrail.werkbank.kern.Options
import at.ittrail.werkbank.kern.Part
import at.ittrail.werkbank.kern.Phrase
import at.ittrail.werkbank.kern.PeerStatus
import at.ittrail.werkbank.kern.Rights
import at.ittrail.werkbank.kern.Unsent
import at.ittrail.werkbank.kern.Watcher
import at.ittrail.werkbank.text.locale
import java.io.File
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

fun phrase(key: String, vararg p: Pair<String, String>) = Phrase(key, p.toMap())

data class Tally(val live: Int, val busy: Int, val needs: Int)
class Toast(val id: Int, val text: Phrase, val error: Boolean, val action: Phrase?, val run: () -> Unit)

val LocalStore = staticCompositionLocalOf<Store> { error("Store fehlt") }
val LocalNav = staticCompositionLocalOf<Nav> { error("Nav fehlt") }

/** Liest aus dem Kern und liest neu, sobald er meldet, dass sich dieser Teil geändert hat. */
@Composable
fun <T> live(part: Part, vararg keys: Any?, read: Client.() -> T): T {
  val s = LocalStore.current; val c = checkNotNull(s.client)
  return remember(c, s.tick(part), *keys) { c.read() }
}
/** Rechte ändern sich mit den Gegenstellen. Hat der PC die Verbindung aufgehoben, kommt nichts von selbst wieder, und der Grund sagt das auch. */
@Composable fun rights(id: String): Rights = live(Part.PEERS, id) { rights(id).let { r -> if (!r.online && peers().any { it.status == PeerStatus.REMOVED && id.startsWith("@${it.id.take(10)}~") }) r.copy(why = phrase(REMOVED, "name" to r.pc)) else r } }
private const val REMOVED = "remote.removedText"
val Rights.cut get() = why?.key == REMOVED
/** Auf welchem PC etwas liegt. Bei nur einem fragt danach niemand. */
@Composable fun pcName(id: String): String? = live(Part.PEERS, id) { if (peers().size > 1) rights(id).pc.ifEmpty { null } else null }

/** Gezählt statt gemerkt: Zieht eine Sitzung in die andere Hälfte, ist die neue Ansicht schon da, während die alte noch hinausgleitet. */
@Stable
class Shown {
  private val views = mutableStateMapOf<String, Int>()
  operator fun contains(id: String) = id in views
  fun add(id: String) { views[id] = (views[id] ?: 0) + 1 }
  fun remove(id: String) { val n = (views[id] ?: 0) - 1; if (n > 0) views[id] = n else views.remove(id) }
}

/** Die eine Stelle, an der die App mit dem Kern spricht. Lebt so lange wie der Prozess, nicht wie ein Fenster. */
@Stable
class Store(val app: Application) : Watcher {
  val scope: CoroutineScope = MainScope()
  private val seal = Seal(app)
  val prefs = Prefs(app)
  val drafts = Drafts(app, seal, scope)
  val network = Connectivity(app) { scope.launch { client?.networkChanged() } }
  /** Fehlt nur beim Anlaufen und wenn der Sicherheitsspeicher nichts hergibt */
  var client by mutableStateOf<Client?>(null); private set
  /** Welches Beispiel die Demo zeigt. Tests wählen andere, siehe `Client.demo` */
  var scene = BuildConfig.SCENE; set(x) { field = x; if (prefs.demo) { unload(); load() } }
  var broken by mutableStateOf<Phrase?>(null); private set
  val toasts = mutableStateListOf<Toast>()
  /** Getipptes, das nicht ankam, das älteste zuerst. Es wartet am Terminal, bis der Mensch entschieden hat. */
  val lost = mutableStateListOf<Unsent>()
  /** Zuletzt aus einem Verlauf abgeschickt, je Terminal: Sitzung und Text. Nur im Speicher, damit es wieder im Schreibfeld steht, wenn der PC es nicht annimmt */
  val prompts = HashMap<String, Pair<String, String>>()
  /** Davon steht der Text wieder im Schreibfeld. Ein zweiter Knopf dafür schickte ihn doppelt hinaus. */
  val inField = mutableStateListOf<Unsent>()
  /** Dasselbe im Augenblick, in dem es geschieht: Vielleicht ist das Terminal gerade nicht zu sehen */
  /** Terminals, deren Ansicht gerade offen ist. Dort steht die Meldung schon, ein zweites Mal unten braucht es sie nicht. */
  val facing = ArrayList<String>()
  val astray = MutableSharedFlow<Unsent>(extraBufferCapacity = 8)
  val terminals = Terminals(this)
  val histories = Histories(this)
  /** Startet gerade: Sitzung, deren Terminal es noch nicht gibt, und seit wann */
  val starting = mutableStateMapOf<String, Long>()
  val uploads = mutableStateListOf<Upload>()
  val savings = mutableStateListOf<Saving>()
  /** Sitzung, die der Mensch vor sich hat: Für sie braucht es keine Meldung. Darunter jene, von denen gerade das Terminal zu sehen ist */
  var looking = ""
  /** Einladung aus einem Link in einer Nachricht. Sie steht nur hier, nie im gesicherten Zustand der Ansichten: Sie enthält ein Geheimnis */
  var invite by mutableStateOf<String?>(null)
  /** Texte in der gewählten Sprache, auch ohne Fenster */
  val res: Resources get() = if (Build.VERSION.SDK_INT >= 33) app.resources else app.localized(prefs.language).resources
  /** Sitzungen, deren Terminal gerade zu sehen ist */
  val inTerminal = Shown()
  /** Wird bei Änderungen gerufen, auch ohne Fenster: Meldungen */
  var onSessions: () -> Unit = {}
  /** Ebenso bei den Gegenstellen: Dauermeldung */
  var onPeers: () -> Unit = {}
  private val ticks = Part.entries.associateWith { mutableIntStateOf(0) }
  fun tick(p: Part): Int = ticks.getValue(p).intValue
  private var toastId = 0
  private var told = ""
  private var loading: Job? = null
  private val dataDir = File(app.noBackupFilesDir, "kern")

  init { load() }

  private var swept = false
  /** Räumt weg, was ein beendeter Lauf unterwegs liegen ließ. Nicht, wenn das Fenster nur wiederkommt: Dann ist vielleicht gerade die Kamera offen, und ihr Foto fehlt noch. */
  fun sweep() { if (!swept) { swept = true; scope.launch(Dispatchers.IO) { onTheWay(app).listFiles()?.forEach(File::delete) } } }

  /** Der Kern liest beim Anlegen den letzten Stand vom Gerät; danach stehen alle Listen sofort da. */
  fun load() {
    if (loading?.isActive == true) return
    broken = null
    val demo = prefs.demo; told = res.locale.language
    loading = scope.launch {
      try {
        val c = withContext(Dispatchers.IO) {
          if (demo) Client.demo(told, scene, app.cacheDir.path, this@Store)
          else Client(Options(dataDir.path, app.cacheDir.path, Settings.Global.getString(app.contentResolver, Settings.Global.DEVICE_NAME) ?: Build.MODEL, BuildConfig.VERSION_NAME), KeystoreIdentity(app), KeystoreVault(app, seal), this@Store)
        }
        // Während des Anlaufens umgeschaltet: Dieser hier ist schon überholt
        if (demo != prefs.demo) { loading = null; launch(Dispatchers.IO) { c.stop() }; load(); return@launch }
        c.start(); client = c; bump(Part.entries)
      } catch (e: Fail) { broken = e.phrase() }
      // Ein Fehler im Kern selbst. Ohne diese Zeile stürzte die App bei jedem Start ab, und es gäbe keinen Weg zurück
      catch (e: InternalException) { broken = phrase("app.errUnknown") }
      if (broken != null) onPeers()
    }
  }
  private fun unload() { terminals.clear(); histories.clear(); starting.clear(); toasts.clear(); lost.clear(); prompts.clear(); inField.clear(); client?.let { c -> client = null; scope.launch(Dispatchers.IO) { c.stop() } } }
  fun demo(on: Boolean) { if (prefs.demo == on && client != null) return; unload(); prefs.demo = on; prefs.recent = emptyList(); load() }
  /** Die Beispieldaten sprechen die Sprache, in der sie angelegt wurden. Nach einem Wechsel braucht es sie neu. */
  fun speak() { if (prefs.demo && client != null && told != res.locale.language) { unload(); load() } }
  /** Neuer Anfang, wenn der Sicherheitsspeicher den Schlüssel verloren hat: Die alten Kopplungen sind damit ohnehin hinfällig */
  fun startOver() { unload(); forgetAll(app); load() }

  override fun changed(parts: List<Part>) { scope.launch { bump(parts) } }
  private fun bump(parts: List<Part>) { for (p in parts) ticks.getValue(p).intValue++; if (Part.SESSIONS in parts) { count(); onSessions() }; if (Part.PEERS in parts) onPeers() }

  /** Je Projekt, was gerade läuft. Alle Sitzungen anzusehen dauert bei Tausenden spürbar, darum nebenher. */
  var tallies by mutableStateOf<Map<String, Tally>>(emptyMap()); private set
  private var counting: Job? = null
  private var recount = false
  private fun count() {
    if (counting?.isActive == true) { recount = true; return }
    val c = client ?: return
    counting = scope.launch {
      tallies = withContext(Dispatchers.Default) {
        val m = HashMap<String, Tally>()
        for (s in c.sessions()) { val live = s.live != null; if (live || s.attention != null) m[s.projectId] = (m[s.projectId] ?: Tally(0, 0, 0)).let { t -> Tally(t.live + if (live) 1 else 0, t.busy + if (s.live?.status == LiveStatus.BUSY) 1 else 0, t.needs + if (s.attention != null) 1 else 0) } }
        m
      }
      if (recount) { recount = false; counting = null; count() }
    }
  }
  override fun message(kind: MessageKind, phrase: Phrase) { scope.launch { say(phrase, kind == MessageKind.ERROR) } }
  override fun unsent(lost: Unsent) { scope.launch { if (this@Store.lost.size >= 12) drop(this@Store.lost[0]); takeBack(lost); this@Store.lost.add(lost); astray.emit(lost) } }
  /** Die Frage ist beantwortet: Dass eine Antwort davor verloren ging, ist erledigt. Steht ein Text ohne sein Enter am PC, ist es das nicht. */
  fun answered(pty: String) { lost.filter { it.id() == pty && !it.canSendAgain() && it.why().key != "remote.errPasted" }.forEach(::drop) }
  fun drop(x: Unsent) { lost.remove(x); inField.remove(x) }
  /** Eine Nachricht aus dem Verlauf, die nicht hinausging, steht dort nicht länger als gesendet, sondern wieder im Schreibfeld. Getipptes aus dem Terminal rührt das nicht an, es kann ein Passwort sein. */
  private fun takeBack(x: Unsent) {
    val (id, said) = prompts[x.id()] ?: return
    val all = solid(x.text()); if (x.chars() > 0u && !all.endsWith(solid(said))) return
    prompts.remove(x.id()); histories[id].failed(said); if (all == solid(said) && !x.maybeArrived() && drafts[id].isBlank()) { drafts[id] = said; inField.add(x) }
  }

  fun say(text: Phrase, error: Boolean = false, action: Phrase? = null, run: () -> Unit = {}) {
    toasts.removeAll { it.text == text }; if (toasts.size > 2) toasts.removeAt(0)
    toasts.add(Toast(++toastId, text, error, action, run))
  }
  /** Fragt den Kern. Geht es nicht, steht der Satz dazu in der Meldungszeile, und es kommt null. lost: siehe [FETCH] */
  suspend fun <T : Any> ask(lost: Phrase? = null, run: suspend Client.() -> T): T? = try { client?.run() } catch (e: Fail) { say(e.phrase(lost), true); null } catch (e: InternalException) { say(phrase("app.errUnknown"), true); null }
  /** Wie `ask`, aber unabhängig von der Ansicht, die es ausgelöst hat */
  fun act(done: (() -> Unit)? = null, lost: Phrase? = null, run: suspend Client.() -> Unit): Job = scope.launch { if (ask(lost) { run(); true } == true) done?.invoke() }

  /** Liegt Text in der Zwischenablage? Gelesen wird er erst mit `clip`, davon sagt Android dem Menschen Bescheid. */
  val hasClip: Boolean get() = app.getSystemService(ClipboardManager::class.java).primaryClipDescription?.hasMimeType("text/*") == true
  fun clip(): String = app.getSystemService(ClipboardManager::class.java).primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(app)?.toString().orEmpty().trim()
  fun copy(text: String, secret: Boolean = false) {
    val clip = ClipData.newPlainText("Werkbank", text)
    if (secret) clip.description.extras = PersistableBundle().apply { putBoolean(if (Build.VERSION.SDK_INT >= 33) ClipDescription.EXTRA_IS_SENSITIVE else "android.content.extra.IS_SENSITIVE", true) }
    app.getSystemService(ClipboardManager::class.java).setPrimaryClip(clip)
    // Ab Android 13 bestätigt das System selbst
    if (Build.VERSION.SDK_INT < 33) say(phrase("common.copied"))
  }
  /** Wer das Gerät hat, könnte an einem PC arbeiten */
  val mayWork: Boolean get() = !prefs.demo && client?.peers().orEmpty().any { it.granted?.level == Level.WORK }
  val locks: Boolean get() = prefs.lock ?: mayWork
}

/** Dieselbe Umgebung in einer anderen Sprache; leer = wie das System */
fun Context.localized(language: String): Context = if (language.isEmpty()) this else createConfigurationContext(Configuration(resources.configuration).apply { setLocale(Locale.forLanguageTag(language)) })

fun Fail.phrase(lost: Phrase? = null): Phrase = when (this) { is Fail.Failed -> if (lost != null && phrase.key == "remote.errLost") lost else phrase }
/** Reißt die Verbindung, während hier etwas geholt wird, kam nichts an. „Schau nach, ob es noch angekommen ist“ gilt nur für das, was zum PC unterwegs war. */
val FETCH = phrase("android.fetchLost")
/** Fängt nur, was der Kern sagt; Abbrüche laufen weiter */
suspend fun <T> tried(run: suspend () -> T): Result<T> = try { Result.success(run()) } catch (e: CancellationException) { throw e } catch (e: Fail) { Result.failure(e) } catch (e: InternalException) { Result.failure(Fail.Failed(phrase("app.errUnknown"))) }
