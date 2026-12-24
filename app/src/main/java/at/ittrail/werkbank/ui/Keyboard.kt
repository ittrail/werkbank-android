package at.ittrail.werkbank.ui

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.res.Resources
import android.net.Uri
import android.view.KeyEvent
import android.view.KeyboardShortcutGroup
import android.view.KeyboardShortcutInfo
import androidx.activity.compose.LocalActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import at.ittrail.werkbank.MainActivity
import at.ittrail.werkbank.state.LocalStore
import at.ittrail.werkbank.state.Nav
import at.ittrail.werkbank.state.Place
import at.ittrail.werkbank.state.Sheet
import at.ittrail.werkbank.state.Store
import at.ittrail.werkbank.state.phrase
import at.ittrail.werkbank.text.t

/** Tasten wie am Desktop. Strg gilt auch als ⌘, falls eine Mac-Tastatur angeschlossen ist. */
class Shortcut(val key: Int, val shift: Boolean, val shown: String, val text: String, val run: (Store, Nav) -> Unit)
val SHORTCUTS = listOf(
  Shortcut(KeyEvent.KEYCODE_SPACE, false, "common.keySpace", "dialogs.keyPalette") { _, n -> n.jump() },
  Shortcut(KeyEvent.KEYCODE_SPACE, true, "common.keySpace", "dialogs.keyNext") { s, n -> next(s, n) },
  Shortcut(KeyEvent.KEYCODE_H, true, "H", "dialogs.keyHome") { _, n -> n.open(Place.Board) },
  Shortcut(KeyEvent.KEYCODE_N, true, "N", "dialogs.keyNewAgent") { s, n -> n.sheet = Sheet.NewAgent(s.projectAt(n.top)) },
  Shortcut(KeyEvent.KEYCODE_E, true, "E", "android.keySplit") { _, n -> n.beside() },
  Shortcut(KeyEvent.KEYCODE_W, true, "W", "android.keyClose") { _, n -> if (n.panes.size > 1) n.closePane(n.active) else n.back() },
  Shortcut(KeyEvent.KEYCODE_B, true, "B", "dialogs.keySidebar") { _, n -> n.bar = !n.bar },
  Shortcut(KeyEvent.KEYCODE_TAB, false, "Tab", "android.keyOther") { _, n -> if (n.panes.size > 1) n.active = 1 - n.active },
)
private fun Nav.jump() { palette = true }
/** Reihum durch alles, was wartet */
private fun next(store: Store, nav: Nav) {
  val list = store.client?.needsYou().orEmpty(); if (list.isEmpty()) { store.say(phrase("common.nothingWaiting")); return }
  val at = list.indexOfFirst { it.id == (nav.top as? Place.OfSession)?.id }; nav.open(Place.OfSession(list[(at + 1) % list.size].id))
}
/** Zu welchem Projekt das gehört, was gerade zu sehen ist */
fun Store.projectAt(p: Place): String? = when (p) {
  is Place.OfProject -> p.id; is Place.OfSession -> client?.session(p.id)?.projectId; is Place.OfAsset -> client?.asset(p.id)?.projectId; is Place.Web -> p.projectId; is Place.Shell -> p.projectId; else -> null
}

/** Die Tasten kommen vom Fenster und nicht von Compose: Dort bekäme sie nur, was gerade den Fokus hat, und nach einem Wechsel der Hälfte hat ihn oft nichts. */
@Composable
fun Shortcuts(nav: Nav) {
  val store = LocalStore.current; val window = LocalActivity.current as? MainActivity ?: return
  DisposableEffect(window, store, nav) {
    val take = fun(e: KeyEvent): Boolean {
      val down = e.action == KeyEvent.ACTION_DOWN && e.repeatCount == 0; if (e.keyCode == KeyEvent.KEYCODE_F1) { if (down) nav.sheet = Sheet.Keys; return true }
      if (!e.isCtrlPressed && !e.isMetaPressed || e.isAltPressed) return false
      val s = SHORTCUTS.find { it.key == e.keyCode && it.shift == e.isShiftPressed } ?: return false
      if (down) s.run(store, nav)
      return true
    }
    window.keys = take; onDispose { if (window.keys === take) window.keys = null }
  }
}
/** Dieselbe Liste für die Tastenhilfe des Systems */
fun shortcutGroup(ctx: Context): KeyboardShortcutGroup = KeyboardShortcutGroup("Werkbank", SHORTCUTS.map { KeyboardShortcutInfo(ctx.resources.t(it.text), it.key, KeyEvent.META_CTRL_ON or if (it.shift) KeyEvent.META_SHIFT_ON else 0) })

private val LOCAL = Regex("^https?://(localhost|127\\.\\d+\\.\\d+\\.\\d+|0\\.0\\.0\\.0|\\[::1?])(:\\d+)?(/.*)?$", RegexOption.IGNORE_CASE)
/** Was auf dem PC „localhost“ heißt, läuft dort und nicht hier: Das geht durch den Tunnel. Alles andere öffnet der Browser. */
fun openLink(store: Store, nav: Nav, ctx: Context, projectId: String, url: String, title: String = url) { if (LOCAL.matches(url)) nav.open(Place.Web(projectId, url, title)) else openOutside(store, ctx, url) }
/** Die Seiten von Werkbank im Netz. Zieht die Adresse um, ändert sie sich nur hier. */
object OnTheWeb {
  private const val HOME = "https://werkbank.ittrail.at/"
  fun privacy(res: Resources) = HOME + if (german(res)) "datenschutz/" else "privacy/"
  fun help(res: Resources) = HOME + if (german(res)) "hilfe/" else "help/"
  private fun german(res: Resources) = res.configuration.locales[0].language == "de"
}
fun openOutside(store: Store, ctx: Context, url: String) {
  val uri = Uri.parse(url); if (uri.scheme?.lowercase() !in setOf("http", "https", "mailto", "tel")) return
  try { ctx.startActivity(Intent(if (uri.scheme == "tel") Intent.ACTION_DIAL else if (uri.scheme == "mailto") Intent.ACTION_SENDTO else Intent.ACTION_VIEW, uri)) } catch (_: ActivityNotFoundException) { store.say(phrase("android.noAppFor"), true) }
}
