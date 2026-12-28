package at.ittrail.werkbank

import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.UiObject2
import androidx.test.uiautomator.Until
import at.ittrail.werkbank.kern.Asset
import at.ittrail.werkbank.kern.FileKind
import at.ittrail.werkbank.state.Place
import at.ittrail.werkbank.state.save
import at.ittrail.werkbank.state.tidy
import at.ittrail.werkbank.text.t
import java.io.File
import java.security.MessageDigest
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** Eine Datei vom PC auf dem Gerät ablegen, mit dem echten Dialog des Systems und dem, was dort schiefgehen kann */
class SaveTest {
  private val device = InstrumentationRegistry.getInstrumentation(); private val ui = UiDevice.getInstance(device)
  private fun shell(s: String) = ParcelFileDescriptor.AutoCloseInputStream(device.uiAutomation.executeShellCommand(s)).use { String(it.readBytes()) }
  private fun there(): List<String> = shell("ls -1 /sdcard/Download").lines().filter { it.startsWith(PROBE) }
  private fun find(by: androidx.test.uiautomator.BySelector, what: String): UiObject2 = checkNotNull(ui.wait(Until.findObject(by), 15_000)) { "$what kommt nicht" }

  @Before @After fun aufraeumen() { for (f in there()) shell("rm /sdcard/Download/$f"); shell("wm user-rotation lock 0") }

  /** Bis zum Dialog des Systems, über „Mehr“ wie ein Mensch. Der Name darin ist überschrieben, damit der Test nur Eigenes aufräumt. */
  private fun Stage.ask(a: Asset) {
    main { it.open(Place.OfAsset(a.id)) }; settle(); find(By.desc(store.res.t("common.moreAbout", "name" to a.name)), "„Mehr“").click(); find(By.text(store.res.t("android.save")), "„Speichern“").click()
    name(a)
  }
  private fun name(a: Asset) { find(By.clazz("android.widget.EditText").text(a.name), "Der Dialog mit dem Namen der Datei").text = "$PROBE.${a.name.substringAfterLast('.')}" }
  private fun ok() = find(By.res("android:id/button1"), "Der Knopf im Dialog").click()
  /** Aufgeräumt wird, nachdem die Anzeige schon weg ist */
  private fun Stage.done() = until("Es wartet weiter") { store.savings.isEmpty() && store.prefs.unfinished.isEmpty() }
  private fun Stage.any() = client.projects().flatMap { client.assets(it.id) }.first { it.name.endsWith(".png") }
  private fun Stage.said(key: String, name: String) = until("Der Satz „$key“ kommt nicht") { store.toasts.any { it.text.key == key && it.text.params.toString().contains(name) } }

  @Test fun gespeichert_ist_sie_bytegleich() = Stage().use { s ->
    val a = s.any(); s.ask(a); ok(); s.said("android.saved", a.name)
    val sum = MessageDigest.getInstance("SHA-256").digest(File(runBlocking { s.client.file(FileKind.ASSET, a.id, null) }).readBytes()).joinToString("") { "%02x".format(it) }
    assertEquals(listOf("$PROBE.png"), there()); assertEquals(sum, shell("sha256sum /sdcard/Download/$PROBE.png").substringBefore(' ')); assertTrue(s.store.savings.isEmpty() && s.store.prefs.unfinished.isEmpty())
  }
  @Test fun gedreht_waehrend_der_dialog_offen_ist() = Stage().use { s ->
    val a = s.any(); val way = ui.displayRotation; s.ask(a); shell("wm user-rotation lock ${(way + 1) % 4}"); until("Der Schirm dreht nicht") { ui.displayRotation != way }; Thread.sleep(1500)
    // Der Dialog des Systems vergisst beim Drehen, was man in das Feld geschrieben hat
    name(a); ok(); s.said("android.saved", a.name); assertEquals(listOf("$PROBE.png"), there())
  }
  @Test fun abgebrochen_bleibt_nichts() = Stage().use { s ->
    s.ask(s.any()); ui.pressBack(); if (ui.wait(Until.gone(By.res("android:id/button1")), 1500) != true) ui.pressBack()
    find(By.desc(s.store.res.t("common.moreAbout", "name" to s.any().name)), "Die App").click(); Thread.sleep(800); assertTrue(there().isEmpty()); assertTrue(s.store.toasts.isEmpty() && s.store.savings.isEmpty() && s.store.prefs.unfinished.isEmpty())
  }
  /** Der PC ist weg, bis der Dialog zugeht. Die leere Datei, die das System schon angelegt hat, darf nicht liegen bleiben. */
  @Test fun ohne_pc_bleibt_keine_leere_datei() = Stage().use { s ->
    s.ask(s.any()); device.runOnMainSync { s.store.scene = "offline" }; until("Die Demo startet nicht neu") { s.store.client != null }
    ok(); until("Niemand sagt, dass es nicht ging", 30_000) { s.store.toasts.any { it.error } }; until("Es wartet weiter") { s.store.savings.isEmpty() }; until("Die leere Datei bleibt liegen") { there().isEmpty() }
  }
  @Test fun ohne_platz_sagt_sie_es_und_raeumt_auf() = Stage().use { s ->
    val a = s.client.projects().flatMap { s.client.assets(it.id) }.maxBy { it.size }; assertTrue("Zu klein für diese Probe", a.size > 70_000uL)
    val at = Uri.parse(VOLL); s.main { s.store.save(a.id, a.name, at) }; s.said("android.saveFull", a.name); s.done()
    val left = checkNotNull(s.app.contentResolver.call(at, "stand", null, null)); assertTrue("Ein Teil war schon geschrieben", left.getInt("written") > 0); assertTrue("Die halbe Datei liegt noch da", left.getBoolean("deleted"))
    assertFalse(s.store.toasts.any { it.text.key == "android.saved" })
  }
  /** Der Prozess endete beim Speichern: Der nächste Start räumt auf und sagt es */
  @Test fun was_der_prozess_mitnahm_raeumt_der_naechste_start_weg() = Stage().use { s ->
    s.device.runOnMainSync { s.store.prefs.unfinished = listOf("content://at.ittrail.werkbank.test.voll/document/2 Rechnung%20M%C3%A4rz.pdf"); s.store.tidy() }; s.said("android.saveCut", "Rechnung März.pdf")
    assertTrue("Die halbe Datei liegt noch da", checkNotNull(s.app.contentResolver.call(Uri.parse(VOLL), "stand", null, null)).getBoolean("deleted")); assertTrue(s.store.prefs.unfinished.isEmpty())
  }
  /** Wo sich nichts öffnen lässt, wurde auch nichts angefangen: Eine Datei, die schon da war, bleibt */
  @Test fun was_sich_nicht_oeffnen_laesst_bleibt_unberuehrt() = Stage().use { s ->
    val a = s.any(); s.main { s.store.save(a.id, a.name, Uri.parse("$VOLL/zu")) }; s.said("android.saveFailed", a.name); s.done()
    assertFalse(checkNotNull(s.app.contentResolver.call(Uri.parse(VOLL), "stand", null, null)).getBoolean("deleted")); assertTrue(s.store.prefs.unfinished.isEmpty())
  }
  private companion object { const val PROBE = "werkbank-probe"; const val VOLL = "content://at.ittrail.werkbank.test.voll/document/1" }
}
