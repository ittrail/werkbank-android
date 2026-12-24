package at.ittrail.werkbank

import android.app.Notification
import android.app.NotificationManager
import android.content.Intent
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import androidx.test.platform.app.InstrumentationRegistry
import at.ittrail.werkbank.device.LinkService
import at.ittrail.werkbank.device.Notices
import at.ittrail.werkbank.device.Wakeup
import at.ittrail.werkbank.kern.PeerStatus
import at.ittrail.werkbank.text.t
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * Die stille Dauermeldung folgt den Verbindungen, auch wenn der Dienst ganz ohne Oberfläche läuft, wie nach einem Update oder einem Neustart des Geräts. Das zeigt sich nur in einem Prozess,
 * in dem es noch kein Fenster gab. Darum gehört dieser Test an den Anfang eines Laufs.
 */
class LinkTest {
  private val device = InstrumentationRegistry.getInstrumentation(); private val app = device.targetContext.werkbank; private val store get() = app.store
  private val man = app.getSystemService(NotificationManager::class.java)
  private fun shell(cmd: String) = ParcelFileDescriptor.AutoCloseInputStream(device.uiAutomation.executeShellCommand(cmd)).use { it.readBytes().decodeToString() }
  private fun until(what: String, ok: () -> Boolean) { val end = SystemClock.uptimeMillis() + 10_000; while (!ok()) { assertTrue(what, SystemClock.uptimeMillis() < end); Thread.sleep(50) } }
  private val said: String? get() = man.activeNotifications.firstOrNull { it.id == Notices.LINKED }?.notification?.extras?.getString(Notification.EXTRA_TITLE)
  private fun names() = checkNotNull(store.client).peers().filter { it.status == PeerStatus.CONNECTED }.map { it.name }
  private fun follows(what: String): List<String> { val on = names(); val want = if (on.isEmpty()) store.res.t("android.linkNone") else store.res.t("android.linkOn", "names" to on.joinToString()); until("$what: „$said“ statt „$want“") { said == want }; return on }
  private fun scene(name: String) { device.runOnMainSync { store.scene = name }; until("Die Szene $name startet nicht") { store.client != null } }

  @Before fun ohneFenster() {
    check(!Stage.opened) { "In diesem Prozess gab es schon ein Fenster. LinkTest zuerst laufen lassen." }
    // Aus dem Hintergrund darf der Dienst sonst nur nach einem Update oder Neustart in den Vordergrund
    shell("cmd deviceidle whitelist +${app.packageName}"); shell("pm grant ${app.packageName} android.permission.POST_NOTIFICATIONS")
    device.runOnMainSync { store.prefs.demo = true; store.prefs.background = true; LinkService.stop(app) }
  }
  @After fun aufraeumen() { device.runOnMainSync { store.prefs.background = false; LinkService.stop(app) }; shell("cmd deviceidle whitelist -${app.packageName}") }

  @Test fun folgt_den_verbindungen_ohne_oberflaeche() {
    // Der Dienst ist schon da, wenn der Kern mit seinen Gegenstellen erst kommt
    device.runOnMainSync { store.scene = "voll"; Wakeup().onReceive(app, Intent(Intent.ACTION_MY_PACKAGE_REPLACED)) }
    until("Der Dienst startet nicht") { said != null }; until("Die Demo startet nicht") { store.client != null }
    assertTrue("Die Demo hat zu wenige PCs dafür", follows("PCs verbunden").size > 1)
    val first = checkNotNull(store.client).peers().first { it.status == PeerStatus.CONNECTED }
    device.runOnMainSync { checkNotNull(store.client).removePeer(first.id) }; until("Der PC geht nicht") { first.name !in names() }
    assertTrue(follows("Ein PC ging").isNotEmpty())
    scene("offline"); assertEquals(emptyList<String>(), follows("Alle weg")); scene("voll"); assertTrue(follows("Alle wieder da").size > 1)
  }
}
