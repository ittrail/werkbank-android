package at.ittrail.werkbank

import android.os.SystemClock
import android.view.accessibility.AccessibilityNodeInfo
import androidx.activity.compose.setContent
import androidx.compose.runtime.CompositionLocalProvider
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import at.ittrail.werkbank.state.LocalStore
import at.ittrail.werkbank.text.t
import at.ittrail.werkbank.ui.WerkbankTheme
import at.ittrail.werkbank.ui.screens.SealedPage
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import java.net.InetAddress
import java.net.ServerSocket
import kotlin.concurrent.thread

/** Eine Seite vom PC will hinaus: ohne Tippen nichts, mit Tippen eine Frage samt voller Adresse, auch wenn TalkBack den Link auslöst */
class OutsideTest {
  private val device = InstrumentationRegistry.getInstrumentation()
  private val ui = UiDevice.getInstance(device)
  private val page = """<!doctype html><meta name=viewport content="width=device-width"><h1>Seite vom PC</h1>
    <p><a href="https://example.org/weg?teil=1">Hinaus</a></p><p><a href="tel:+43100010">Anrufen</a></p>
    <script>setInterval(()=>{location.href='https://example.org/von-selbst'},400)</script>"""

  /** `UiAutomator` tippt wie ein Finger; die Bedienungshilfe bleibt dabei an, darum zählt hier das Tippen und nicht der Abstand */
  private fun link(text: String) = checkNotNull(ui.wait(Until.findObject(By.text(text)), 15_000)) { "„$text“ kommt nicht" }

  @Test fun seite_fragt_bevor_sie_hinausfuehrt() = ServerSocket(0, 20, InetAddress.getByName("127.0.0.1")).use { server ->
    thread(isDaemon = true) {
      while (!server.isClosed) try { server.accept().use { s -> val r = s.getInputStream().bufferedReader(); do { val l = r.readLine() } while (!l.isNullOrEmpty()); val b = page.toByteArray(); s.getOutputStream().run { write("HTTP/1.1 200 OK\r\nContent-Type: text/html; charset=utf-8\r\nContent-Length: ${b.size}\r\nConnection: close\r\n\r\n".toByteArray()); write(b); flush() } } } catch (_: java.io.IOException) { }
    }
    Stage().use { s ->
      val keep = s.store.res.t("app.outsideKeep"); val title = s.store.res.t("app.outsideTitle")
      s.window { w -> w.setContent { WerkbankTheme(false) { CompositionLocalProvider(LocalStore provides s.store) { SealedPage("http://127.0.0.1:${server.localPort}/seite.html") } } } }
      link("Hinaus"); Thread.sleep(2_500); assertNull("gefragt, ohne dass jemand getippt hat", ui.findObject(By.text(title)))

      link("Anrufen").click(); Thread.sleep(700); assertNull("tel: ist kein Weg hinaus", ui.findObject(By.textContains("tel:"))); ui.findObject(By.text(keep))?.click(); Thread.sleep(2_500)

      // So löst TalkBack einen Link aus: eine Aktion am Knoten, kein Berühren
      val node = checkNotNull(find(device.uiAutomation.rootInActiveWindow, "Hinaus")); check(node.performAction(AccessibilityNodeInfo.ACTION_CLICK))
      assertNotNull("mit TalkBack käme niemand hinaus", ui.wait(Until.findObject(By.text(title)), 4_000))
      link(keep).click(); ui.wait(Until.gone(By.text(title)), 4_000)
      val quiet = SystemClock.elapsedRealtime(); while (SystemClock.elapsedRealtime() - quiet < 2_500) { assertNull("fragt gleich noch einmal", ui.findObject(By.text(title))); Thread.sleep(200) }
    }
  }
  private fun find(n: AccessibilityNodeInfo?, text: String): AccessibilityNodeInfo? {
    if (n == null) return null
    if (n.isClickable && (n.text?.toString() == text || n.contentDescription?.toString() == text)) return n
    for (i in 0 until n.childCount) find(n.getChild(i), text)?.let { return it }
    return null
  }
}
