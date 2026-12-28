package at.ittrail.werkbank

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.KeyEvent
import android.view.KeyboardShortcutGroup
import android.view.Menu
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.core.content.IntentCompat
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.Lifecycle
import at.ittrail.werkbank.device.Notices
import at.ittrail.werkbank.state.LocalStore
import at.ittrail.werkbank.state.Nav
import at.ittrail.werkbank.state.Place
import at.ittrail.werkbank.state.Prefs
import at.ittrail.werkbank.state.Sheet
import at.ittrail.werkbank.state.Theme
import at.ittrail.werkbank.state.localized
import at.ittrail.werkbank.ui.Shell
import at.ittrail.werkbank.ui.WerkbankTheme
import at.ittrail.werkbank.ui.screens.BrokenScreen
import at.ittrail.werkbank.ui.screens.LockScreen
import at.ittrail.werkbank.ui.shortcutGroup

class MainActivity : ComponentActivity() {
  /** Wartet, bis der Kern da und die App entsperrt ist. Mehreres Geteiltes kommt der Reihe nach, jedes mit seiner Frage, wohin. */
  private val arrived = mutableStateListOf<Intent>()
  /** Was gerade offen ist; Tests springen damit an jede Stelle */
  internal var nav: Nav? = null; private set
  internal var keys: ((KeyEvent) -> Boolean)? = null

  // Ab Android 13 führt das System die Sprache je App, davor wir selbst
  override fun attachBaseContext(base: Context) = super.attachBaseContext(if (Build.VERSION.SDK_INT >= 33) base else base.localized(Prefs(base).language))

  override fun onCreate(savedInstanceState: Bundle?) {
    val app = werkbank; val store = app.store
    installSplashScreen().setKeepOnScreenCondition { store.client == null && store.broken == null }
    super.onCreate(savedInstanceState); store.speak()
    if (savedInstanceState == null) { take(intent); store.sweep() }
    setContent {
      val system = isSystemInDarkTheme(); val dark = when (store.prefs.theme) { Theme.Auto -> system; Theme.Day -> false; Theme.Night -> true }
      // Oben liegt immer Lack, darum sind die Zeichen des Systems dort immer hell
      LaunchedEffect(dark) { enableEdgeToEdge(SystemBarStyle.dark(0), if (dark) SystemBarStyle.dark(0) else SystemBarStyle.light(0, 0)); window.isNavigationBarContrastEnforced = false }
      LaunchedEffect(store.prefs.hideInRecents, store.prefs.screenshots) { app.lock.cover(this@MainActivity, lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) }
      val nav = rememberSaveable(saver = Nav.Keep) { Nav() }.also { this.nav = it }; val holder = rememberSaveableStateHolder(); val locked = app.lock.locked && store.locks && app.lock.possible && store.client != null
      LaunchedEffect(arrived.size, store.client, locked, nav.sheet) { if (store.client != null && !locked) arrived.firstOrNull { !it.shares || nav.sheet !is Sheet.Shared }?.let { arrived.remove(it); open(it, nav) } }
      LaunchedEffect(locked) { if (!locked) app.notices.clear() }
      WerkbankTheme(dark) { CompositionLocalProvider(LocalStore provides store) {
        val broken = store.broken
        if (broken != null) BrokenScreen(broken) else if (locked) LockScreen() else if (store.client != null) holder.SaveableStateProvider("offen") { Shell(nav) }
      } }
    }
  }
  override fun onResume() { super.onResume(); werkbank.lock.cover(this, true) }
  override fun onPause() { werkbank.lock.cover(this, false); super.onPause() }
  // Die Funktion gehört zu Activity und ist öffentlich. Lint hält sie nur wegen der Zwischenklasse aus androidx für gesperrt.
  @SuppressLint("RestrictedApi") override fun dispatchKeyEvent(event: KeyEvent) = keys?.invoke(event) == true || super.dispatchKeyEvent(event)
  override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); take(intent) }
  private fun take(x: Intent) {
    if (x.action != Notices.OPEN && x.action != Intent.ACTION_SEND && x.action != Intent.ACTION_SEND_MULTIPLE && x.action != Intent.ACTION_VIEW) return
    // Der Link enthält das Geheimnis der Einladung: nicht am Fenster hängen lassen
    arrived.add(x); intent = Intent(this, MainActivity::class.java)
  }
  private val Intent.shares get() = action == Intent.ACTION_SEND || action == Intent.ACTION_SEND_MULTIPLE
  // Danach kann das System die App jederzeit beenden
  override fun onStop() { super.onStop(); werkbank.store.drafts.flush() }
  private fun open(x: Intent, nav: Nav) {
    val store = werkbank.store
    when (x.action) {
      Notices.OPEN -> x.getStringExtra(Notices.SESSION)?.let { if (store.client?.session(it) != null) { nav.sheet = null; nav.open(Place.OfSession(it)) } }
      Intent.ACTION_VIEW -> x.dataString?.let { if (it.startsWith("werkbank:", true)) { if (store.prefs.demo) store.demo(false); store.invite = it; nav.sheet = null; nav.open(Place.Join) } }
      else -> {
        val files = if (x.action == Intent.ACTION_SEND) listOfNotNull(IntentCompat.getParcelableExtra(x, Intent.EXTRA_STREAM, Uri::class.java)) else IntentCompat.getParcelableArrayListExtra(x, Intent.EXTRA_STREAM, Uri::class.java).orEmpty()
        // Nur, was die andere App freigibt. Ein Pfad auf eigene Dateien dieser App hätte hier nichts verloren
        nav.sheet = Sheet.Shared(files.filter { it.scheme == "content" && it.authority != "$packageName.dateien" }, x.getStringExtra(Intent.EXTRA_TEXT).orEmpty().trim())
      }
    }
  }
  override fun onProvideKeyboardShortcuts(data: MutableList<KeyboardShortcutGroup>, menu: Menu?, deviceId: Int) { super.onProvideKeyboardShortcuts(data, menu, deviceId); data.add(shortcutGroup(this)) }
}
