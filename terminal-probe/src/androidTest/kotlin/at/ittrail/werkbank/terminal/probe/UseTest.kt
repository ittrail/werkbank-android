package at.ittrail.werkbank.terminal.probe

import android.content.ClipboardManager
import android.content.Intent
import android.graphics.Point
import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TestWatcher
import org.junit.runner.Description

/** Bedienung mit dem Finger, mit der Maus und über die Tastenleiste, so wie sie jemand benutzt */
class UseTest {
    private val tools = InstrumentationRegistry.getInstrumentation()
    private val device = UiDevice.getInstance(tools)
    private lateinit var app: ProbeActivity
    /** Bei einem Fehlschlag liegt das Bild dazu in /data/local/tmp/fehlschlag */
    @get:Rule val photo = object : TestWatcher() {
        override fun failed(e: Throwable?, description: Description) { device.executeShellCommand("mkdir -p /data/local/tmp/fehlschlag"); device.executeShellCommand("screencap -p /data/local/tmp/fehlschlag/${description.methodName}.png") }
        override fun finished(description: Description) = stop()
    }
    private val e = "\u001b"

    private fun start(scene: String = "", extra: Intent.() -> Unit = {}) {
        device.executeShellCommand("cmd locale set-app-locales ${tools.targetContext.packageName} --locales de-AT")
        val intent = Intent(tools.targetContext, ProbeActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK).putExtra("szene", scene).apply(extra)
        app = tools.startActivitySync(intent) as ProbeActivity
        assertTrue(device.wait(Until.hasObject(By.desc("Terminal")), 10_000))
        rest(400)
        assertFalse("Von selbst geht keine Tastatur auf", keyboardOpen())
    }
    private fun stop() { device.setOrientationNatural(); device.unfreezeRotation(); if (::app.isInitialized) tools.runOnMainSync { app.getSystemService(android.view.inputmethod.InputMethodManager::class.java).hideSoftInputFromWindow(app.window.decorView.windowToken, 0); app.finish() }; tools.waitForIdleSync() }

    private val view: View by lazy { find(app.window.decorView) ?: error("Ansicht fehlt") }
    private fun find(v: View): View? = if (v.javaClass.simpleName == "TerminalView") v else (v as? ViewGroup)?.let { g -> (0 until g.childCount).firstNotNullOfOrNull { find(g.getChildAt(it)) } }
    private fun rest(ms: Long) { SystemClock.sleep(ms); tools.waitForIdleSync() }
    private fun until(what: String, ms: Long = 5000, ok: () -> Boolean) { val end = SystemClock.uptimeMillis() + ms; while (!ok()) { assertTrue("$what: ${app.port.log.takeLast(12)}", SystemClock.uptimeMillis() < end); SystemClock.sleep(20) } }
    /** Danach ist auch gemeldet, was sich geändert hat */
    private fun show(text: String) { app.state.data(text.encodeToByteArray()); rest(1100) }
    private val sent get() = app.port.typed
    private fun lines(n: Int) = (1..n).joinToString("\r\n") { "Zeile $it" }

    /** Zeilen, die gerade zu lesen sind, so wie TalkBack sie bekommt */
    private fun visible(): List<String> = device.findObject(By.desc("Terminal")).children.mapNotNull { it.text }
    /** Mitte der Zeile auf dem Schirm, die [text] enthält */
    private fun at(text: String): Point = (device.wait(Until.findObject(By.clazz("android.widget.TextView").textContains(text)), 4000) ?: error("„$text“ steht nicht da: ${visible()}")).visibleCenter
    private val left: Int get() { val at = IntArray(2); view.getLocationOnScreen(at); return at[0] + (6 * view.resources.displayMetrics.density).toInt() }
    /** Breite einer Zelle auf dem Schirm */
    private val cell: Float get() = ((view.width - 12 * view.resources.displayMetrics.density) / app.port.size.first).toInt().toFloat()
    private fun press(desc: String) { val o = device.findObject(By.desc(desc)); assertNotNull("Taste $desc fehlt", o); o.click(); rest(80) }

    @Test fun scrollingWithFingerAndBackToTheEnd() {
        start(); show(lines(500))
        assertTrue(visible().any { it == "Zeile 500" })
        val x = device.displayWidth / 2
        device.swipe(x, device.displayHeight / 3, x, device.displayHeight / 3 * 2, 8)
        rest(1500)
        val up = visible()
        assertFalse(up.any { it == "Zeile 500" })
        // Neues schiebt nicht weg, was man gerade liest
        show("\r\nnoch eine\r\nund noch eine")
        assertEquals(up, visible())
        press("Ans Ende")
        assertTrue(device.wait(Until.gone(By.desc("Ans Ende")), 4000))
        rest(300)
        assertTrue(visible().any { it == "und noch eine" })
    }
    /** Was schon einmal zu sehen war, steht auch nach dem Wegrollen und nach einem Ausflug in eine andere App wieder da */
    @Test fun rowsComeBack() {
        start(); show(lines(500) + "\u001b[?25l")
        val before = seen()
        // Am Ende steht oben keine halbe Zeile
        val spare = view.height % device.findObject(By.desc("Terminal")).children.last().visibleBounds.height()
        assertTrue("Oben ist eine Zeile angeschnitten", (0 until spare * view.width).all { before[it] == before[0] })
        val x = device.displayWidth / 2
        device.swipe(x, device.displayHeight / 3, x, device.displayHeight / 3 * 2, 8); rest(1500)
        assertFalse(before.contentEquals(seen()))
        press("Ans Ende"); assertTrue(device.wait(Until.gone(By.desc("Ans Ende")), 4000)); rest(500)
        assertTrue("Nach dem Rollen fehlt etwas", before.contentEquals(seen()))
        device.pressHome(); rest(1500)
        assertFalse(view.isShown && view.windowVisibility == View.VISIBLE)
        // Ohne neuen Intent, sonst spielte die Probe-App ihre Szene neu
        app.getSystemService(android.app.ActivityManager::class.java).appTasks.first().moveToFront()
        assertTrue(device.wait(Until.hasObject(By.desc("Terminal")), 5000)); rest(1500)
        assertTrue("Nach der Rückkehr fehlt etwas", before.contentEquals(seen()))
    }
    /** Das Terminal, wie es wirklich auf dem Schirm steht. [look] zeichnet dagegen an der Grafikkarte vorbei. */
    private fun seen(): IntArray {
        val at = IntArray(2); view.getLocationOnScreen(at)
        val shot = tools.uiAutomation.takeScreenshot().copy(android.graphics.Bitmap.Config.ARGB_8888, false)
        return IntArray(view.width * view.height).also { shot.getPixels(it, 0, view.width, at[0], at[1], view.width, view.height) }
    }
    /** Schwung läuft nach dem Loslassen weiter, ein Tipper hält ihn an und öffnet dabei nichts */
    @Test fun flingAndStop() {
        start(); show(lines(3000))
        val x = device.displayWidth / 2
        device.swipe(x, device.displayHeight / 3, x, device.displayHeight / 3 * 2, 4)
        val a = look()
        SystemClock.sleep(200)
        val b = look()
        assertTrue("Steht schon", a != b)
        device.click(x, device.displayHeight / 2)
        SystemClock.sleep(150)
        val c = look()
        SystemClock.sleep(400)
        assertEquals("Läuft weiter", c, look())
        assertFalse("Tastatur ist aufgegangen", keyboardOpen())
    }
    /** Ein Fingerabdruck dessen, was die Ansicht gerade zeigt */
    private fun look(): Int { var n = 0; tools.runOnMainSync { val b = android.graphics.Bitmap.createBitmap(view.width, view.height, android.graphics.Bitmap.Config.ARGB_8888); view.draw(android.graphics.Canvas(b)); val p = IntArray(b.width * 200); b.getPixels(p, 0, b.width, 0, b.height / 2, b.width, 200); n = p.contentHashCode() }; return n }
    private fun keyboardOpen(): Boolean { var open = false; tools.runOnMainSync { open = app.window.decorView.rootWindowInsets.isVisible(android.view.WindowInsets.Type.ime()) }; return open }

    @Test fun keyboardResizesOnce() {
        start("leer")
        val before = app.port.size
        app.port.log.clear()
        device.click(device.displayWidth / 2, device.displayHeight / 2)
        until("Tastatur") { keyboardOpen() }
        rest(1200)
        val sizes = app.port.log.filter { it.startsWith("GRÖSSE") }
        assertEquals("$sizes", 1, sizes.size)
        assertEquals(before.first, app.port.size.first)
        assertTrue(app.port.size.second < before.second)
        press("Tastatur ausblenden")
        rest(1200)
        assertFalse(keyboardOpen())
        assertEquals(before, app.port.size)
        assertEquals(2, app.port.log.count { it.startsWith("GRÖSSE") })
    }
    @Test fun rotationFitsAgain() {
        start("claude")
        val upright = app.port.size
        device.setOrientationLeft(); rest(1500)
        assertTrue("${app.port.size}", app.port.size.first > upright.first * 3 / 2)
        assertTrue(visible().isNotEmpty())
        device.setOrientationNatural(); rest(1500)
        assertEquals(upright, app.port.size)
    }

    @Test fun keyBar() {
        start("leer")
        press("Escape"); press("Tabulator"); press("Umschalt und Tabulator"); press("Pfeil hoch")
        assertEquals("$e\t$e[Z$e[A", sent)
        app.port.log.clear()
        press("Steuerung, gilt für die nächste Taste")
        press("Pfeil links"); press("Pfeil links")
        assertEquals("$e[1;5D$e[D", sent)
        // Weiter rechts geht es mit Schieben
        val bar = device.findObject(By.desc("Pfeil hoch")).visibleCenter
        device.swipe(bar.x, bar.y, bar.x - device.displayWidth / 2, bar.y, 20); rest(600)
        app.port.log.clear()
        press("Pfeil rechts"); press("Schrägstrich")
        assertEquals("$e[C/", sent)
    }
    @Test fun heldArrowRepeats() {
        start("leer")
        val at = device.findObject(By.desc("Pfeil hoch")).visibleCenter
        val down = SystemClock.uptimeMillis()
        touch(down, MotionEvent.ACTION_DOWN, at.x, at.y); SystemClock.sleep(1000); touch(down, MotionEvent.ACTION_UP, at.x, at.y)
        rest(100)
        val n = sent.windowed(3, 3).count { it == "$e[A" }
        assertTrue("$n mal", n in 5..14)
        // Nach dem Loslassen kommt nichts mehr
        rest(300)
        assertEquals(n * 3, sent.length)
    }
    private fun touch(down: Long, action: Int, x: Int, y: Int, source: Int = InputDevice.SOURCE_TOUCHSCREEN) {
        val ev = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, x.toFloat(), y.toFloat(), 0).apply { this.source = source }
        tools.uiAutomation.injectInputEvent(ev, true); ev.recycle()
    }
    @Test fun answeringWithoutKeyboard() {
        start("frage") { putExtra("wartet", true) }
        press("Antwort 2"); press("Antwort Enter")
        assertEquals("2\r", sent)
        assertFalse(keyboardOpen())
        tools.runOnMainSync { app.awaiting = false }
        rest(300)
        assertFalse(device.hasObject(By.desc("Antwort 1")))
    }

    @Test fun selectCopyAndPaste() {
        start(); show("Störung an Stütze vier\r\nzweite Zeile")
        val p = at("Störung")
        // Langes Drücken auf „an“ (Spalte 8) wählt das Wort
        device.swipe((left + cell * 9).toInt(), p.y, (left + cell * 9).toInt(), p.y, 120)
        assertTrue(device.wait(Until.hasObject(By.text("Kopieren")), 3000))
        // Der hintere Griff hängt rechts unter dem Wort, bis ans Ende von „Stütze“ ziehen
        val r = 9 * view.resources.displayMetrics.density
        val line = cell / 0.5859375f * 1.35f
        device.swipe((left + cell * 10 + r).toInt(), (p.y + line / 2 + r).toInt(), (left + cell * 17 + r).toInt(), (p.y + line / 2 + r).toInt(), 30)
        rest(500)
        device.findObject(By.text("Kopieren")).click(); rest(300)
        var clip = ""
        tools.runOnMainSync { clip = app.getSystemService(ClipboardManager::class.java).primaryClip!!.getItemAt(0).text.toString() }
        assertEquals("an Stütze", clip)
        show("$e[?2004h")
        val bar = device.findObject(By.desc("Pfeil hoch")).visibleCenter
        device.swipe(bar.x, bar.y, bar.x - device.displayWidth * 2 / 3, bar.y, 20); rest(600)
        press("Einfügen")
        until("Einfügen") { sent == "EINFÜGEN an Stütze" }
    }
    @Test fun linksOpen() {
        start(); show("siehe https://example.com/a und $e]8;;https://b.example/$e\\hier$e]8;;$e\\\r\nnichts")
        val p = at("siehe")
        device.click((left + cell * 12).toInt(), p.y); rest(300)
        device.click((left + cell * 35).toInt(), p.y); rest(300)
        assertEquals(listOf("https://example.com/a", "https://b.example/"), app.links.toList())
        assertFalse(keyboardOpen())
    }
    @Test fun fullscreenProgramsScrollThemselves() {
        start("vollbild")
        val x = device.displayWidth / 2
        device.swipe(x, device.displayHeight / 2, x, device.displayHeight / 2 - 400, 30); rest(1200)
        assertTrue(sent, sent.isNotEmpty() && sent.replace("$e[B", "").isEmpty())
        // Kennt das Programm die Maus, bekommt es das Rad
        show("$e[?1002h$e[?1006h"); app.port.log.clear()
        device.swipe(x, device.displayHeight / 2, x, device.displayHeight / 2 + 400, 30); rest(1200)
        assertTrue(sent, Regex("($e\\[<64;\\d+;\\d+M)+").matches(sent))
        app.port.log.clear()
        device.click(x, device.displayHeight / 2); rest(200)
        assertTrue(sent, Regex("$e\\[<0;\\d+;\\d+M$e\\[<0;\\d+;\\d+m").matches(sent))
    }
    @Test fun mouse() {
        start(); show("eins zwei drei\r\n" + "Ende")
        val p = at("eins")
        val down = SystemClock.uptimeMillis()
        fun m(action: Int, col: Int) { val ev = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, 1, arrayOf(MotionEvent.PointerProperties().apply { id = 0; toolType = MotionEvent.TOOL_TYPE_MOUSE }), arrayOf(MotionEvent.PointerCoords().apply { x = left + cell * (col + 0.5f); y = p.y.toFloat(); pressure = 1f }), 0, if (action == MotionEvent.ACTION_UP) 0 else MotionEvent.BUTTON_PRIMARY, 1f, 1f, 0, 0, InputDevice.SOURCE_MOUSE, 0); tools.uiAutomation.injectInputEvent(ev, true); ev.recycle() }
        m(MotionEvent.ACTION_DOWN, 5); for (c in 6..8) m(MotionEvent.ACTION_MOVE, c); m(MotionEvent.ACTION_UP, 8); rest(200)
        tools.uiAutomation.executeShellCommand("input keycombination 113 31").close(); rest(800)
        var clip = ""
        tools.runOnMainSync { clip = app.getSystemService(ClipboardManager::class.java).primaryClip?.getItemAt(0)?.text.toString() }
        assertEquals("zwei", clip)
        assertEquals("Mit Auswahl kopiert Strg+C und unterbricht nicht", "", sent)
    }
    @Test fun pinchChangesTheFont() {
        start("claude")
        val cols = app.port.size.first
        device.findObject(By.desc("Terminal")).pinchOpen(0.6f); rest(800)
        assertTrue("${app.font}", app.font > 15f)
        assertTrue("$cols → ${app.port.size}", app.port.size.first < cols)
        assertEquals("Nur einmal neu eingepasst", 2, app.port.log.count { it.startsWith("GRÖSSE") })
    }
    @Test fun someoneElsesSize() {
        start("claude") { putExtra("fremd", true); putExtra("spalten", 120); putExtra("zeilen", 40) }
        // Zwei Finger holen das verkleinerte Bild heran, die eigene Schriftgröße bleibt
        val small = look()
        device.findObject(By.desc("Terminal")).pinchOpen(0.6f); rest(500)
        assertTrue(small != look())
        assertEquals(13f, app.font)
        device.findObject(By.text("Hier übernehmen")).click(); rest(500)
        assertTrue("ÜBERNEHMEN" in app.port.log)
        assertFalse(device.hasObject(By.textStartsWith("Größe bestimmt")))
    }
    @Test fun onlyWatching() {
        start("claude") { putExtra("ansehen", true) }
        assertFalse(device.hasObject(By.desc("Escape")))
        device.click(device.displayWidth / 2, device.displayHeight / 2); rest(600)
        assertFalse(keyboardOpen())
        device.pressKeyCode(android.view.KeyEvent.KEYCODE_A); rest(200)
        assertEquals("", sent)
        assertFalse("Wer nur zusieht, bestimmt auch keine Größe", app.port.log.any { it.startsWith("GRÖSSE") })
    }
    @Test fun searching() {
        start(); show((1..400).joinToString("\r\n") { if (it % 100 == 7) "Störung $it" else "Zeile $it" })
        tools.runOnMainSync { app.state.searching = true }
        assertTrue(device.wait(Until.hasObject(By.desc("In diesem Terminal suchen")), 3000))
        rest(600)
        device.executeShellCommand("input text ung"); rest(1500)
        assertTrue(device.hasObject(By.text("4 von 4")))
        assertTrue(visible().any { it == "Störung 307" })
        press("Früherer Treffer"); rest(1100)
        assertTrue(device.wait(Until.hasObject(By.text("3 von 4")), 4000))
        assertTrue(visible().any { it == "Störung 207" })
        press("Suche schließen"); rest(400)
        assertFalse(device.hasObject(By.desc("Suche schließen")))
        assertEquals("", sent)
    }
    /** Der Zustand überlebt die Ansicht: weggeschaltet, weitergelaufen, wieder da */
    @Test fun outputWhileHidden() {
        start("leer")
        device.pressHome(); SystemClock.sleep(1000)
        app.state.data("\r\nwährenddessen".encodeToByteArray())
        tools.targetContext.startActivity(Intent(tools.targetContext, ProbeActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT).setAction(Intent.ACTION_MAIN))
        assertTrue(device.wait(Until.hasObject(By.desc("Terminal")), 5000)); rest(500)
    }
}
