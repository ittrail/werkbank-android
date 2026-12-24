package at.ittrail.werkbank.terminal.probe

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import at.ittrail.werkbank.terminal.TerminalLook
import at.ittrail.werkbank.terminal.TerminalOptions
import at.ittrail.werkbank.terminal.TerminalPort
import at.ittrail.werkbank.terminal.TerminalScreen
import at.ittrail.werkbank.terminal.TerminalState
import java.util.Collections

/** Schreibt mit, was das Terminal hinausschickt, und spielt auf Wunsch ein Programm, das getippten Text zurückschreibt */
class Recorder : TerminalPort {
  val log: MutableList<String> = Collections.synchronizedList(ArrayList())
  lateinit var state: TerminalState
  /** Zeigt Getipptes an wie eine einfache Eingabezeile */
  var echo = false
  /** Antwortet auf die Übernahme der Größe wie der PC */
  @Volatile var size = 0 to 0

  override fun write(bytes: ByteArray) {
    val s = bytes.decodeToString()
    log.add(s)
    if (echo) state.data(s.replace("\u007f", "\b \b").replace("\r", "\r\n").encodeToByteArray())
  }
  override suspend fun answer(bytes: ByteArray): Boolean { write(bytes); return true }
  override fun refresh() {}
  override fun paste(text: String) { log.add("EINFÜGEN $text"); if (echo) state.data(text.replace("\n", "\r\n").encodeToByteArray()) }
  override suspend fun runsAtOnce(text: String) = 0
  /** Was beim ersten Mal kommt, wenn die Größe feststeht */
  var start: (() -> Unit)? = null
  override fun resize(cols: Int, rows: Int) { size = cols to rows; log.add("GRÖSSE ${cols}x$rows"); start?.let { start = null; it() } }
  override fun takeSize() { log.add("ÜBERNEHMEN"); state.size(size.first, size.second, true) }
  val typed: String get() = synchronized(log) { log.filterNot { it.startsWith("GRÖSSE") }.joinToString("") }
}

/**
 * Startet mit `adb shell am start -n at.ittrail.werkbank.terminal.probe/.ProbeActivity --es szene claude`, dazu `--ez nacht true`,
 * `--ez wartet true`, `--ez ansehen true`, `--ez fremd true`, `--ef schrift 13`, `--ez vorlesen true`, `--ez leiste false`.
 */
class ProbeActivity : ComponentActivity() {
  val port = Recorder()
  lateinit var state: TerminalState
  var night by mutableStateOf(false)
  var awaiting by mutableStateOf(false)
  var readOnly by mutableStateOf(false)
  var announce by mutableStateOf(false)
  var bar by mutableStateOf(true)
  var font by mutableFloatStateOf(13f)
  val links: MutableList<String> = Collections.synchronizedList(ArrayList())
  val images: MutableList<Uri> = Collections.synchronizedList(ArrayList())

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    enableEdgeToEdge(SystemBarStyle.dark(0), SystemBarStyle.dark(0))
    state = TerminalState(port, TerminalOptions(conpty = !intent.getBooleanExtra("unix", false)))
    port.state = state
    read(intent)
    setContent {
      Box(Modifier.fillMaxSize().background(Color(if (night) 0xFF222C26 else 0xFF3E5246)).statusBarsPadding()) {
        TerminalScreen(state, look = if (night) TerminalLook.night() else TerminalLook.day(), fontSize = font, onFontSize = { font = it }, readOnly = readOnly, awaiting = awaiting, announce = announce, onLink = { links.add(it) }, onImage = { images.add(it) }, keyBar = bar)
      }
    }
  }
  override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); state.reset(); state.caughtUp(); read(intent) }
  private fun read(i: Intent) {
    night = i.getBooleanExtra("nacht", false); awaiting = i.getBooleanExtra("wartet", false); readOnly = i.getBooleanExtra("ansehen", false)
    announce = i.getBooleanExtra("vorlesen", false); bar = i.getBooleanExtra("leiste", true); font = i.getFloatExtra("schrift", 13f)
    port.echo = i.getBooleanExtra("echo", false)
    val scene = i.getStringExtra("szene") ?: "claude"
    if (!i.getBooleanExtra("fremd", false)) port.start = { Scenes.play(scene, state) }
    else { state.size(i.getIntExtra("spalten", 160), i.getIntExtra("zeilen", 44), false); Scenes.play(scene, state) }
  }
  override fun onDestroy() { super.onDestroy(); state.close() }
}
