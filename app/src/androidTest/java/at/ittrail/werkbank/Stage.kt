package at.ittrail.werkbank

import android.app.Instrumentation
import android.graphics.Bitmap
import android.os.ParcelFileDescriptor
import android.util.Log
import androidx.activity.compose.setContent
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Recomposer
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import at.ittrail.werkbank.kern.Client
import at.ittrail.werkbank.kern.NoHandle
import at.ittrail.werkbank.kern.Unsent
import at.ittrail.werkbank.state.Nav
import at.ittrail.werkbank.state.Place
import at.ittrail.werkbank.state.Store
import at.ittrail.werkbank.state.phrase
import at.ittrail.werkbank.terminal.TerminalPort
import at.ittrail.werkbank.terminal.TerminalState
import at.ittrail.werkbank.ui.WerkbankTheme
import at.ittrail.werkbank.ui.parts.LocalWide
import at.ittrail.werkbank.ui.screens.PasteRuns
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** Die App mit der Demo aus dem Kern, von Tests aus bedient */
class Stage(scene: String = "voll") : AutoCloseable {
  val device: Instrumentation = InstrumentationRegistry.getInstrumentation()
  val app: App = device.targetContext.werkbank
  val store: Store get() = app.store
  val client: Client get() = checkNotNull(store.client)
  private val window: ActivityScenario<MainActivity>

  /** opened: Gab es in diesem Prozess schon ein Fenster? */
  companion object { var opened = false; private set }

  init {
    opened = true
    device.runOnMainSync { store.prefs.recent = emptyList(); store.invite = null; store.prefs.demo = true; store.scene = scene }
    until("Die Demo startet nicht") { store.client != null }
    window = ActivityScenario.launch(MainActivity::class.java)
    until("Das Fenster kommt nicht") { window.state == Lifecycle.State.RESUMED && store.client != null }; turn(0); split()
  }
  /** Drehen geht erst, wenn das Fenster vorn ist: Der Startbildschirm steht immer hochkant, und Android merkt sich dahinter, wie die App zuletzt stand. */
  fun turn(to: Int) {
    var now = -1; val read = { window.onActivity { now = checkNotNull(it.display).rotation }; now }
    if (read() == to) return
    ParcelFileDescriptor.AutoCloseInputStream(device.uiAutomation.executeShellCommand("wm user-rotation lock $to")).use { while (it.read() >= 0) { } }; until("Der Schirm dreht nicht auf $to") { read() == to }; settle()
  }
  /** Mit `-e geteilt 1` laufen dieselben Wege am Tablet in der rechten Hälfte, links stehen die Lizenzen */
  private fun split() { if (InstrumentationRegistry.getArguments().getString("geteilt") != null) main { it.reset(); it.open(Place.Licences); it.open(Place.Board, side = true); check(it.panes.size == 2 && it.active == 1) } }
  fun scene(name: String) { main { nav -> nav.reset(); store.scene = name }; until("Die Szene $name startet nicht") { store.client != null }; split() }
  fun main(run: (Nav) -> Unit) { window.onActivity { run(checkNotNull(it.nav)) }; device.waitForIdleSync() }
  /** Bis das Gezeigte wirklich gezeichnet ist. Der Emulator hinkt unter Last mehrere Bilder nach. */
  fun settle() {
    until("Die Oberfläche kommt nicht zur Ruhe", 30_000) { Recomposer.runningRecomposers.value.none { it.hasPendingWork } }
    val drawn = CountDownLatch(1)
    window.onActivity { val v = it.window.decorView; v.viewTreeObserver.registerFrameCommitCallback { drawn.countDown() }; v.invalidate() }
    drawn.await(5, TimeUnit.SECONDS)
  }
  fun window(run: (MainActivity) -> Unit) { window.onActivity(run) }
  fun rebuild() { window.recreate() }
  /** In eine andere App und wieder zurück */
  fun away() { window.moveToState(Lifecycle.State.CREATED); window.moveToState(Lifecycle.State.RESUMED) }
  /** Was gerade zu sehen ist, für den Fall, dass ein Test hier hängen bleibt. Liegt danach unter files/fehler. */
  fun photo() { val f = File(app.getExternalFilesDir("fehler"), "${System.currentTimeMillis()}.png"); f.outputStream().use { device.uiAutomation.takeScreenshot()?.compress(Bitmap.CompressFormat.PNG, 100, it) }; Log.i("Werkbank", "Bild zum Fehler: ${f.name}") }
  override fun close() = window.close()
}

/** Getipptes, das nicht ankam, wie es der Kern meldet. Die Demo verliert von selbst nichts. */
class Lost(private val pty: String, private val pc: String, private val maybe: Boolean, private val said: String = "geheim") : Unsent(NoHandle) {
  var sent = 0; private set
  override fun id() = pty
  override fun why() = phrase(if (maybe) "remote.errLost" else "remote.errOffline", "name" to pc)
  override fun maybeArrived() = maybe
  override fun text() = said
  override fun chars() = said.count { it != '\n' }.toULong()
  override fun canSendAgain() = true
  override fun sendAgain() { sent++ }
}

fun until(why: String, ms: Long = 15_000, ok: () -> Boolean) {
  val end = System.currentTimeMillis() + ms
  while (!ok()) { check(System.currentTimeMillis() < end) { why }; Thread.sleep(40) }
}

/** Ein Terminal mit einer Shell, die eingefügte Zeilen sofort ausführt, und davon nur die Rückfrage. Die Shells der Demo halten Eingefügtes fest, dort fragt niemand. */
class Pasting(private val s: Stage) {
  val out = ArrayList<String>()
  private lateinit var screen: TerminalState
  init {
    s.window { w ->
      screen = TerminalState(object : TerminalPort {
        override fun write(bytes: ByteArray) {}
        override suspend fun answer(bytes: ByteArray) = true
        override fun refresh() {}
        override fun paste(text: String) { out.add(text) }
        override suspend fun runsAtOnce(text: String) = text.count { it == '\n' }
        override fun resize(cols: Int, rows: Int) {}
        override fun takeSize() {}
      })
      val wide = w.resources.configuration.screenWidthDp >= 700
      w.setContent { WerkbankTheme(isSystemInDarkTheme()) { CompositionLocalProvider(LocalWide provides wide) { PasteRuns(screen, true) } } }
    }
  }
  fun insert(text: String) = s.window { screen.insert(text) }
}
