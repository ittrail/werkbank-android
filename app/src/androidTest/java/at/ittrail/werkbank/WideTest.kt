package at.ittrail.werkbank

import android.os.SystemClock
import android.view.InputDevice
import android.view.KeyCharacterMap
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.ViewConfiguration
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.UiObject2
import androidx.test.uiautomator.Until
import at.ittrail.werkbank.state.Nav
import at.ittrail.werkbank.state.Place
import at.ittrail.werkbank.state.Sheet
import at.ittrail.werkbank.text.t
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

/** Tablet und Desktop-Modus: Tasten, Maus und Ziehen, mit echten Eingaben des Systems statt mit denen von Compose */
class WideTest {
  private val device = InstrumentationRegistry.getInstrumentation(); private val ui = UiDevice.getInstance(device)

  private fun on(go: (Stage) -> Unit) { assumeTrue("nur auf breiten Schirmen", device.targetContext.resources.configuration.screenWidthDp >= 700); Stage().use { it.settle(); go(it) } }
  private fun <T> Stage.nav(read: (Nav) -> T): T { var x: T? = null; main { x = read(it) }; @Suppress("UNCHECKED_CAST") return x as T }
  private fun press(key: Int, ctrl: Boolean = true, shift: Boolean = false) {
    val meta = (if (ctrl) KeyEvent.META_CTRL_ON or KeyEvent.META_CTRL_LEFT_ON else 0) or (if (shift) KeyEvent.META_SHIFT_ON or KeyEvent.META_SHIFT_LEFT_ON else 0); val at = SystemClock.uptimeMillis()
    for (a in listOf(KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP)) device.sendKeySync(KeyEvent(at, SystemClock.uptimeMillis(), a, key, 0, meta, KeyCharacterMap.VIRTUAL_KEYBOARD, 0, 0, InputDevice.SOURCE_KEYBOARD)); device.waitForIdleSync()
  }
  /** Das Fenster eines Blatts geht erst mit dem nächsten Bild; bis dahin gehören ihm die Tasten */
  private fun front(s: Stage) { var ours = false; until("Das Fenster bekommt die Tasten nicht zurück") { s.window { ours = it.hasWindowFocus() }; ours } }
  private fun seen(text: String): UiObject2 = checkNotNull(ui.wait(Until.findObject(By.descContains(text)), 8000)) { "„$text“ ist nicht zu sehen" }

  @Test fun tasten_teilen_wechseln_und_schliessen() = on { s ->
    val x = s.client.needsYou().first(); s.main { it.open(Place.OfSession(x.id)) }; s.settle()
    press(KeyEvent.KEYCODE_E, shift = true); until("Die Ansicht teilt sich nicht") { s.nav { it.panes.size } == 2 }
    val one = s.nav { it.active }; press(KeyEvent.KEYCODE_TAB); until("Strg+Tab wechselt nicht") { s.nav { it.active } != one }
    press(KeyEvent.KEYCODE_W, shift = true); until("Strg+Umschalt+W schließt nicht") { s.nav { it.panes.size } == 1 }
    press(KeyEvent.KEYCODE_SPACE); until("Die Suche öffnet nicht") { s.nav { it.palette } }; s.settle(); press(KeyEvent.KEYCODE_ESCAPE, ctrl = false); until("Esc schließt die Suche nicht") { !s.nav { it.palette } }
    front(s)
    press(KeyEvent.KEYCODE_F1, ctrl = false); until("F1 zeigt die Tasten nicht") { s.nav { it.sheet } == Sheet.Keys }; s.settle(); ui.pressBack(); until("Zurück schließt die Tasten nicht") { s.nav { it.sheet } == null }; front(s)
    val bar = s.nav { it.bar }; press(KeyEvent.KEYCODE_B, shift = true); until("Die Leiste bleibt") { s.nav { it.bar } != bar }; press(KeyEvent.KEYCODE_B, shift = true); s.settle()
  }

  /** Wer in eine Hälfte ohne Terminal und ohne Feld wechselt, soll dort nicht ohne Tasten dastehen */
  @Test fun tasten_gehen_auch_wenn_nichts_den_fokus_hat() = on { s ->
    s.main { it.open(Place.Licences); it.open(Place.Board, side = true) }; s.settle()
    repeat(4) { i -> val one = s.nav { it.active }; s.window { w -> w.currentFocus?.clearFocus() }; press(KeyEvent.KEYCODE_TAB); until("Strg+Tab wechselt beim ${i + 1}. Mal nicht") { s.nav { it.active } != one } }
    s.window { w -> w.currentFocus?.clearFocus() }; press(KeyEvent.KEYCODE_W, shift = true); until("Strg+Umschalt+W schließt nicht") { s.nav { it.panes.size } == 1 }
  }

  @Test fun sitzung_nach_rechts_ziehen_stellt_sie_daneben() = on { s ->
    val (x, y) = s.client.needsYou().take(2); s.main { it.open(Place.OfSession(x.id)) }; s.settle()
    // Wie von Hand: halten, bis sie sich löst, ziehen, und erst loslassen, wenn dasteht, was dann geschieht. `ui.drag` lässt auch los, wenn der Emulator hinkt und die App noch gar nicht zieht.
    val from = seen(y.title).visibleCenter; val dx = ui.displayWidth * .9f - from.x; val dy = ui.displayHeight * .5f - from.y; val t0 = SystemClock.uptimeMillis()
    fun finger(action: Int, way: Float) { val e = MotionEvent.obtain(t0, SystemClock.uptimeMillis(), action, from.x + dx * way, from.y + dy * way, 0).apply { source = InputDevice.SOURCE_TOUCHSCREEN }; assertTrue(device.uiAutomation.injectInputEvent(e, true)); e.recycle() }
    finger(MotionEvent.ACTION_DOWN, 0f); Thread.sleep(ViewConfiguration.getLongPressTimeout() * 3L); for (i in 1..40) { finger(MotionEvent.ACTION_MOVE, i / 40f); Thread.sleep(12) }
    var n = 0; until("Es steht nicht da, was Loslassen bewirkt") { finger(MotionEvent.ACTION_MOVE, if (n++ % 2 == 0) .99f else 1f); ui.findObject(By.text(s.store.res.t("android.dropBeside"))) != null }; finger(MotionEvent.ACTION_UP, 1f)
    until("Nach dem Loslassen steht sie nicht daneben") { s.nav { it.panes.size } == 2 }; assertEquals(Place.OfSession(y.id), s.nav { n -> n.panes.last().top.place })
  }

  @Test fun rechte_maustaste_oeffnet_das_menue() = on { s ->
    val x = s.client.needsYou().first(); val at = seen(x.title).visibleCenter; val t0 = SystemClock.uptimeMillis()
    fun mouse(action: Int, buttons: Int) {
      val p = arrayOf(MotionEvent.PointerProperties().apply { id = 0; toolType = MotionEvent.TOOL_TYPE_MOUSE }); val c = arrayOf(MotionEvent.PointerCoords().apply { this.x = at.x.toFloat(); this.y = at.y.toFloat(); pressure = 1f; size = 1f })
      val e = MotionEvent.obtain(t0, SystemClock.uptimeMillis(), action, 1, p, c, 0, buttons, 1f, 1f, 0, 0, InputDevice.SOURCE_MOUSE, 0); assertTrue(device.uiAutomation.injectInputEvent(e, true)); e.recycle()
    }
    mouse(MotionEvent.ACTION_DOWN, MotionEvent.BUTTON_SECONDARY); mouse(MotionEvent.ACTION_UP, 0)
    assertNotNull("Das Menü kommt nicht", ui.wait(Until.findObject(By.text(s.store.res.t("menus.openBeside"))), 5000))
  }
}
