package at.ittrail.werkbank

import android.content.ContextWrapper
import androidx.test.platform.app.InstrumentationRegistry
import at.ittrail.werkbank.device.Seal
import at.ittrail.werkbank.state.Drafts
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import java.io.File

/** Angefangene Nachrichten überstehen das Ende der App */
class DraftsTest {
  private val device = InstrumentationRegistry.getInstrumentation(); private val dir = File(device.targetContext.cacheDir, "entwurfstest"); private val scope = MainScope()
  private val ctx = object : ContextWrapper(device.targetContext) { override fun getNoBackupFilesDir() = dir }
  private fun open() = Drafts(ctx, Seal(device.targetContext), scope)
  @Before fun begin() { dir.deleteRecursively(); dir.mkdirs() }
  @After fun end() { scope.cancel(); dir.deleteRecursively() }

  /** Beim Weggehen wird gleich gesichert, nicht erst nach der Schreibpause */
  @Test fun weggehen_sichert_sofort() {
    device.runOnMainSync { open().run { typed("a", "Halb fer"); flush() } }; Thread.sleep(250); assertEquals("Halb fer", open()["a"])
  }
  /** Wer schnell zwischen Apps wechselt, löst mehrere Sicherungen aus. Es zählt die letzte. */
  @Test fun viele_sicherungen_stoeren_einander_nicht() {
    val d = open(); val long = "x".repeat(400_000)
    repeat(40) { i -> device.runOnMainSync { d.typed("a", "$i $long"); d.flush() }; if (i % 7 == 0) Thread.sleep(5) }
    until("Die letzte Fassung kommt nicht an") { open()["a"].startsWith("39 ") }; assertEquals("39 $long", open()["a"]); until("Es bleibt etwas liegen") { dir.list()?.toList() == listOf("entwuerfe") }
  }
  @Test fun was_dazukam_bleibt_wenn_der_anfang_hinausging() {
    val d = open(); device.runOnMainSync { d["a"] = "Bau das\nund das"; d.gone("a", "Bau das"); assertEquals("und das", d["a"]); d.gone("a", "Bau das"); assertEquals("und das", d["a"]); d.gone("a", "und das"); assertEquals("", d["a"]) }
  }
}
