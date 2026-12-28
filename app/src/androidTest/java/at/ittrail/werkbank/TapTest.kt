package at.ittrail.werkbank

import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.StaleObjectException
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import at.ittrail.werkbank.state.Place
import at.ittrail.werkbank.state.Sheet
import at.ittrail.werkbank.state.phrase
import at.ittrail.werkbank.text.t
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.util.Random

/** Kein Tipp geht verloren, auch wenn die Oberfläche gerade stockt: Finger hinunter und hinauf im selben Augenblick, mitten in einen Wechsel der Ansicht, während der Hauptfaden bis zu 700 ms steht. */
class TapTest {
  private val device = InstrumentationRegistry.getInstrumentation(); private val ui = UiDevice.getInstance(device); private val main = Handler(Looper.getMainLooper()); private val any = Random(24)
  private fun tap(x: Int, y: Int) {
    val at = SystemClock.uptimeMillis()
    for (a in listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP)) MotionEvent.obtain(at, at, a, x.toFloat(), y.toFloat(), 0).let { it.source = InputDevice.SOURCE_TOUCHSCREEN; check(device.uiAutomation.injectInputEvent(it, true)) { "Das System nimmt den Tipp nicht an" }; it.recycle() }
  }
  private fun stall() { if (any.nextInt(3) > 0) main.post { Thread.sleep(any.nextInt(700).toLong()) } }
  private fun reached(ok: () -> Boolean): Boolean { val end = SystemClock.uptimeMillis() + 5_000; while (!ok()) { if (SystemClock.uptimeMillis() > end) return false; Thread.sleep(10) }; return true }

  /** Hin und her zwischen Tafel und Projekten, jede zweite Runde gleich nach dem Schließen eines Blatts oder mit einer Meldung im Bild */
  private fun tabs(turn: Int, rounds: Int) {
    Stage().use { s ->
      s.turn(turn); assumeTrue("so breit steht statt der Leiste die Seitenleiste da", ui.displayWidth / device.targetContext.resources.displayMetrics.density < 700)
      val order = listOf(Place.Projects to "common.projects", Place.Board to "common.board"); s.settle()
      // Von der jeweils anderen Ansicht aus gesucht: Auf ihrer eigenen steht das Wort auch als Überschrift da
      val at = order.mapIndexed { i, (_, k) -> s.main { it.tab(order[1 - i].first) }; s.settle(); Thread.sleep(800); val word = By.text(s.store.res.t(k)); ui.wait(Until.hasObject(word), 10_000); 
        // Baut sich die Ansicht noch um, gilt das Gefundene nicht mehr
        var spot: android.graphics.Point? = null; until(k) { spot = try { ui.findObjects(word).map { it.visibleCenter }.maxByOrNull { it.y } } catch (_: StaleObjectException) { null }; spot != null }; checkNotNull(spot) }; s.main { it.tab(Place.Board) }; s.settle(); val lost = ArrayList<String>()
      for (i in 0 until rounds) {
        val want = order[i % 2].first; val before = any.nextInt(4); stall()
        if (before == 0) { s.main { it.sheet = Sheet.Keys }; Thread.sleep(500 + any.nextInt(300).toLong()); s.main { it.sheet = null } }
        if (before == 1) s.main { s.store.toasts.clear(); s.store.say(phrase("app.giftWaits")) }
        // In den ersten Millisekunden nach dem Schließen gehört der Schirm noch dem Fenster des Blatts. So schnell ist kein Finger.
        val gap = if (before == 0) 100 + any.nextInt(200).toLong() else if (any.nextBoolean()) any.nextInt(300).toLong() else 0; Thread.sleep(gap)
        tap(at[i % 2].x, at[i % 2].y); stall()
        if (!reached { var top: Place? = null; s.main { top = it.top }; top == want }) { lost += "$i ($before, $gap ms)"; s.main { it.tab(want) } }
        Thread.sleep(any.nextInt(500).toLong())
      }
      assertEquals("Verloren", emptyList<String>(), lost)
    }
  }
  @Test fun leiste_nimmt_jeden_tipp() = tabs(0, 60)
  @Test fun auch_quer() = tabs(1, 30)

  /** „Stimmt überein“, kaum dass die Ziffern dastehen */
  @Test fun ziffern_nehmen_jeden_tipp() = Stage("ziffern").use { s ->
    val lost = ArrayList<String>(); val same = s.store.res.t("remote.codeSame")
    for (i in 0 until 12) {
      s.scene("ziffern"); s.main { it.open(Place.Join) }; val b = ui.wait(Until.findObject(By.text(same)), 10_000); assertNotNull("Kein Knopf", b); val at = b.visibleCenter; stall(); tap(at.x, at.y); stall()
      if (!reached { ui.findObject(By.text(same)) == null }) { val now = ui.findObject(By.text(same))?.visibleCenter; lost += "$i: getippt $at, Knopf jetzt $now" }
    }
    assertEquals("Verloren", emptyList<String>(), lost)
  }
}
