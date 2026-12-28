package at.ittrail.werkbank

import android.graphics.Rect
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.view.InputDevice
import android.view.KeyCharacterMap
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.accessibility.AccessibilityNodeInfo
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.UiObject2
import androidx.test.uiautomator.Until
import at.ittrail.werkbank.kern.AttentionReason
import at.ittrail.werkbank.kern.LiveStatus
import at.ittrail.werkbank.kern.Session
import at.ittrail.werkbank.state.Nav
import at.ittrail.werkbank.state.Place
import at.ittrail.werkbank.state.Section
import at.ittrail.werkbank.state.Sheet
import at.ittrail.werkbank.text.t
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import at.ittrail.werkbank.terminal.R as Words

/** Das Terminal mit echten Berührungen des Systems: am Handy, am Tablet allein und mit einer zweiten Sitzung daneben. Eine Geste, die sich davorlegt, fiele den Klicks von Compose nicht auf. */
class TouchTest {
  private val device = InstrumentationRegistry.getInstrumentation(); private val ui = UiDevice.getInstance(device)
  private fun shell(s: String) = ParcelFileDescriptor.AutoCloseInputStream(device.uiAutomation.executeShellCommand(s)).use { String(it.readBytes()) }
  @After fun aufraeumen() { shell("wm density reset"); shell("settings put system font_scale 1.0"); shell("settings put secure show_ime_with_hard_keyboard 0") }

  private fun on(wide: Boolean = false, go: (Stage) -> Unit) {
    shell("settings put secure show_ime_with_hard_keyboard 1"); Stage().use { if (wide) assumeTrue("nur auf breiten Schirmen", ui.displayWidth / device.targetContext.resources.displayMetrics.density >= 900); it.settle(); go(it) }
  }
  private fun <T> Stage.nav(read: (Nav) -> T): T { var x: T? = null; main { x = read(it) }; @Suppress("UNCHECKED_CAST") return x as T }
  private fun say(key: String) = device.targetContext.getString(Words.string.terminal_say_answer, key)
  /** Was so heißt, von links nach rechts */
  private fun all(text: String, count: Int): List<UiObject2> {
    val by = By.desc(text); val end = SystemClock.uptimeMillis() + 10_000
    while (true) { val x = ui.findObjects(by).ifEmpty { ui.findObjects(By.text(text)) }; if (x.size == count) return x.sortedBy { it.visibleCenter.x }; check(SystemClock.uptimeMillis() < end) { "„$text“ ist ${x.size}-mal zu sehen, nicht $count-mal" }; Thread.sleep(100) }
  }
  private fun press(key: Int, ctrl: Boolean = false, shift: Boolean = false) {
    val meta = (if (ctrl) KeyEvent.META_CTRL_ON or KeyEvent.META_CTRL_LEFT_ON else 0) or (if (shift) KeyEvent.META_SHIFT_ON or KeyEvent.META_SHIFT_LEFT_ON else 0); val at = SystemClock.uptimeMillis()
    for (a in listOf(KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP)) device.sendKeySync(KeyEvent(at, SystemClock.uptimeMillis(), a, key, 0, meta, KeyCharacterMap.VIRTUAL_KEYBOARD, 0, 0, InputDevice.SOURCE_KEYBOARD)); device.waitForIdleSync()
  }

  private fun Stage.asks(x: Session) = client.session(x.id)?.attention?.reason == AttentionReason.WAITING
  private fun Stage.first() = client.needsYou().first { it.ptyId != null && it.attention?.reason == AttentionReason.WAITING }
  private fun Stage.other(x: Session) = client.sessions().first { it.id != x.id && it.ptyId != null && it.live?.status == LiveStatus.IDLE && it.attention == null && client.rights(it.id).work }
  /** Auf dieses Wort hin fragt die Sitzung der Demo um eine Freigabe */
  private fun Stage.ask(x: Session) { val pty = checkNotNull(x.ptyId); if (!asks(x)) { main { store.terminals[pty].send("Hol dir die Erlaubnis dafür") }; until("Sie fragt nicht", 30_000) { asks(x) } }; until("Die vorige Antwort hält noch auf", 20_000) { store.terminals[pty].screen.answering == null } }
  /** Eine Antwort zählt erst, wenn die Frage lange genug dasteht */
  private fun Stage.ripe(x: Session) = until("Die Tasten bleiben matt") { store.terminals[checkNotNull(x.ptyId)].screen.ready }
  private fun Stage.keys(key: String, count: Int): List<UiObject2> {
    all(say(key), count); nav { n -> (if (count == 1) listOf(n.panes[n.active]) else n.panes.toList()).mapNotNull { (it.top.place as? Place.OfSession)?.id } }.forEach { ripe(checkNotNull(client.session(it))) }; return all(say(key), count)
  }
  /** Links die eine, rechts die andere, beide warten auf eine Freigabe */
  private fun Stage.pair(): Pair<Session, Session> {
    val x = first(); val y = other(x); ask(y); main { it.open(Place.OfSession(x.id)); it.open(Place.OfSession(y.id), side = true) }; settle(); all(say("1"), 2); return x to y
  }
  private fun Stage.answered(x: Session, still: Session, how: String) { until("$how: Die Antwort kommt nicht an") { !asks(x) }; Thread.sleep(600); assertTrue("$how: Die Antwort ging in die falsche Hälfte", asks(still)) }

  /** Was von jedem Terminal zu sehen ist, von links nach rechts */
  private fun Stage.terminals(): List<Rect> {
    val out = ArrayList<Rect>()
    fun walk(v: View) { if (v.javaClass.simpleName == "TerminalView") out += Rect().also { if (!v.getGlobalVisibleRect(it)) it.setEmpty() }; if (v is ViewGroup) for (i in 0 until v.childCount) walk(v.getChildAt(i)) }
    window { walk(it.window.decorView) }; return out.sortedBy { it.left }
  }
  private fun Rect.touch() = ui.click(centerX(), centerY())
  /** Ihre Höhe in Zeilen */
  private fun Stage.rows(): List<Float> { var line = 1f; window { val r = it.resources; line = store.prefs.fontSize * 1.25f * r.displayMetrics.density * r.configuration.fontScale }; return terminals().map { it.height() / line } }
  private fun Stage.low(): Boolean { var x = false; window { x = it.resources.configuration.screenHeightDp < 480 }; return x }
  private fun keyboard() = "mInputShown=true" in shell("dumpsys input_method")

  @Test fun jede_taste_unter_dem_terminal_wirkt() = on { s ->
    val x = s.first(); val pty = checkNotNull(x.ptyId)
    for (key in listOf("1", "2", "3", "Enter")) { s.ask(x); s.main { it.open(Place.OfSession(x.id)) }; s.settle(); s.keys(key, 1)[0].click(); until("„$key“ bewirkt nichts") { !s.asks(x) } }
    val take = device.targetContext.getString(Words.string.terminal_take_size)
    if (s.store.terminals[pty].screen.sizedElsewhere) { all(take, 1)[0].click(); until("„$take“ bewirkt nichts") { !s.store.terminals[pty].screen.sizedElsewhere } }
  }

  @Test fun gedreht_bleibt_das_terminal_angeschlossen() = on { s ->
    val x = s.first(); s.main { it.open(Place.OfSession(x.id)) }; s.settle(); all(say("1"), 1); val way = ui.displayRotation
    for (turn in listOf(1, 0, 1)) { shell("wm user-rotation lock ${(way + turn) % 4}"); until("Der Schirm dreht nicht") { ui.displayRotation == (way + turn) % 4 }; s.settle() }
    assertEquals(1, s.rows().size); s.keys("1", 1)[0].click(); until("Nach dem Drehen kommt keine Taste mehr an") { !s.asks(x) }
    // Und es kommt auch noch etwas zurück
    s.ask(x); s.keys("3", 1)[0].click(); until("Nach dem Drehen steht das Terminal still") { !s.asks(x) }
  }

  /** Ordnete sich der Kopf mit der Tastatur um, entstünde das Feld neu, und sie ginge ohne Ende auf und zu */
  @Test fun in_der_suche_bleibt_die_tastatur_auch_bei_groesster_schrift() = on { s ->
    shell("settings put system font_scale 2.0"); Thread.sleep(2000); s.settle(); s.main { it.tab(Place.Search) }; s.settle(); until("Die Tastatur kommt nicht") { keyboard() }; Thread.sleep(1500)
    shell("input text Meldung"); until("Das Getippte kommt nicht an") { ui.hasObject(By.text("Meldung")) }; repeat(10) { assertTrue("Die Tastatur geht zu", keyboard()); Thread.sleep(150) }
  }

  @Test fun mit_offener_tastatur_bleiben_zeilen_vom_terminal() = on { s ->
    val x = s.first(); s.main { it.open(Place.OfSession(x.id)) }; s.settle(); val few = ArrayList<String>(); val way = ui.displayRotation
    for (font in listOf("1.0", "2.0")) for (turn in listOf(0, 1)) {
      // Dreht es, während die neue Schrift noch ankommt, übergeht Android das Drehen, auch bei anderen Apps
      shell("settings put system font_scale $font"); Thread.sleep(3000); shell("wm user-rotation lock ${(way + turn) % 4}"); until("Der Schirm dreht nicht") { ui.displayRotation == (way + turn) % 4 }; Thread.sleep(1500); s.settle(); all(say("1"), 1)
      // Wer antwortet, soll die Frage dabei lesen können: sie und ihre drei Möglichkeiten, in jeder Lage
      val free = s.rows().single(); println("Ohne Tastatur bei Schrift $font, gedreht $turn: $free"); if (free < 4f) few += "ohne Tastatur bei Schrift $font, gedreht $turn: $free"
      s.terminals().single().touch(); until("Die Tastatur kommt nicht") { keyboard() }; Thread.sleep(800); s.settle(); val rows = s.rows().single(); println("Zeilen bei Schrift $font, gedreht $turn: $rows"); // Quer am Handy lassen Tastatur und Tastenleiste bei doppelter Schrift nicht mehr als zwei übrig
      if (rows < (if (s.low() && font == "2.0") 2f else 3f)) few += "Schrift $font, gedreht $turn: $rows"
      ui.pressBack(); until("Die Tastatur geht nicht") { !keyboard() }
    }
    assertTrue("Zu wenig zu sehen: $few", few.isEmpty())
  }

  @Test fun zwei_freigaben_nebeneinander_jede_antwort_in_ihrer_haelfte() = on(true) { s ->
    val (x, y) = s.pair()
    for (key in listOf("1", "2", "3", "Enter")) {
      s.ask(x); s.ask(y); s.keys(key, 2)[1].click(); s.answered(y, x, "„$key“ rechts")
      s.ask(y); s.keys(key, 2)[0].click(); s.answered(x, y, "„$key“ links")
    }
  }

  @Test fun getippt_wird_in_der_gewaehlten_haelfte() = on(true) { s ->
    val (x, y) = s.pair(); assertEquals(2, s.terminals().size)
    // Links hineintippen holt die Tastatur; Strg+Tab nimmt sie nach rechts mit und wieder zurück
    s.terminals()[0].touch(); until("Die linke Hälfte ist nicht gewählt") { s.nav { it.active } == 0 }; Thread.sleep(500)
    press(KeyEvent.KEYCODE_TAB, ctrl = true); until("Strg+Tab wechselt nicht") { s.nav { it.active } == 1 }; Thread.sleep(500); s.ripe(y); press(KeyEvent.KEYCODE_1); s.answered(y, x, "getippt nach Strg+Tab")
    s.ask(y); press(KeyEvent.KEYCODE_TAB, ctrl = true); until("Strg+Tab wechselt nicht zurück") { s.nav { it.active } == 0 }; Thread.sleep(500); s.ripe(x); press(KeyEvent.KEYCODE_1); s.answered(x, y, "getippt nach zweimal Strg+Tab")
    // Ein Finger auf eine Taste rechts, während links geschrieben wird: Danach wird rechts geschrieben
    s.ask(x); s.terminals()[0].touch(); Thread.sleep(800); s.keys("1", 2)[1].click(); s.answered(y, x, "Taste rechts"); s.ask(y); s.ripe(y); press(KeyEvent.KEYCODE_1); s.answered(y, x, "getippt nach einer Taste rechts")
    // Rechts steht kein Terminal mehr: Getipptes landet dann nirgends, vor allem nicht links
    s.main { it.open(Place.OfProject(y.projectId, Section.Contacts)) }; s.settle(); Thread.sleep(500); press(KeyEvent.KEYCODE_1); Thread.sleep(800); assertTrue("Getipptes ging in die andere Hälfte", s.asks(x))
  }

  @Test fun teilen_zeigt_dieselbe_sitzung_nur_einmal() = on(true) { s ->
    val x = s.first(); s.main { it.open(Place.OfSession(x.id)) }; s.settle(); press(KeyEvent.KEYCODE_E, ctrl = true, shift = true); until("Sie rückt nicht nach rechts") { s.nav { it.panes.size } == 2 }; s.settle()
    s.main { it.active = 0; it.open(Place.OfSession(x.id)); it.open(Place.OfSession(x.id), side = true) }; s.settle()
    assertEquals(1, s.nav { n -> n.panes.sumOf { p -> p.stack.count { it.place == Place.OfSession(x.id) } } }); assertEquals(1, s.rows().size); s.keys("1", 1)[0].click(); until("Die Taste bewirkt nichts") { !s.asks(x) }
  }

  @Test fun geteilt_gedreht_und_schmal_bleibt_jedes_terminal_lesbar() = on(true) { s ->
    val (x, y) = s.pair(); val way = ui.displayRotation
    // Hochkant passt nur eine Hälfte; die andere bleibt offen und kommt beim Zurückdrehen unversehrt wieder
    shell("wm user-rotation lock ${(way + 1) % 4}"); until("Der Schirm dreht nicht") { ui.displayRotation != way }; s.settle(); s.keys("1", 1)[0].click(); s.answered(y, x, "hochkant")
    all(s.store.res.t("android.otherHalf"), 1)[0].click(); until("Die andere Hälfte kommt nicht") { s.nav { it.active } == 0 }; s.settle(); assertEquals(1, s.terminals().size)
    shell("wm user-rotation lock $way"); until("Der Schirm dreht nicht zurück") { ui.displayRotation == way }; s.settle(); s.ask(y); s.keys("1", 2)[0].click(); s.answered(x, y, "zurückgedreht"); s.ask(x)
    shell("settings put system font_scale 2.0"); Thread.sleep(2000)
    for (ratio in listOf(.28f, .72f)) { s.main { it.ratio = ratio }; s.settle(); Thread.sleep(500); val rows = s.rows(); println("Zeilen bei doppelter Schrift, links $ratio: $rows"); assertEquals(2, rows.size); assertFalse("Zu wenig zu sehen: $rows", rows.any { it < 3f }) }
  }

  /** Ein Faltgerät geht auf oder zu: Was offen ist, bleibt offen, auch der aufgeschlagene Reiter */
  @Test fun auf_und_zugeklappt_bleibt_das_terminal_aufgeschlagen() = on { s ->
    val x = s.first(); val y = s.other(x); s.main { it.open(Place.OfSession(y.id)) }; s.settle(); assertEquals(0, s.terminals().size); all(s.store.res.t("app.terminal"), 1)[0].click(); until("Das Terminal geht nicht auf") { s.terminals().size == 1 }
    val m = device.targetContext.resources.displayMetrics; val wide = m.widthPixels / m.density >= 700; val other = (m.widthPixels * 160f / (if (wide) 420 else 760)).toInt()
    for (d in listOf("$other", "reset")) { shell("wm density $d"); until("Die Aufteilung wechselt nicht") { var now = false; s.window { now = it.resources.configuration.screenWidthDp >= 700 }; now == (wide == (d == "reset")) }; Thread.sleep(1500); s.settle(); assertEquals("Nach „$d“", 1, s.terminals().size) }
  }

  /** Darf niemand mehr tippen, geht die Tastatur zu */
  @Test fun ohne_terminal_am_pc_geht_die_tastatur_zu() = on { s ->
    val x = s.first(); s.main { it.open(Place.OfSession(x.id)) }; s.settle(); all(say("1"), 1); s.terminals().single().touch(); until("Die Tastatur kommt nicht") { keyboard() }
    val term = s.store.terminals[checkNotNull(x.ptyId)]; term.away(); until("Die Tastatur bleibt") { !keyboard() }; term.resumed(); all(say("1"), 1)
  }

  /** Wie nach dem Ende durch das System: Beide Hälften stehen wieder so da, wie man sie verlassen hat */
  @Test fun neues_fenster_laesst_beide_terminals_offen() = on(true) { s ->
    val (x, y) = s.client.sessions().filter { it.ptyId != null && it.live?.here == true && (it.live?.status == LiveStatus.IDLE || it.live?.status == LiveStatus.BUSY) && it.attention == null && s.client.rights(it.id).work }.take(2)
    s.main { it.open(Place.OfSession(x.id)); it.open(Place.OfSession(y.id), side = true) }; s.settle(); assertEquals(0, s.terminals().size)
    all(s.store.res.t("app.terminal"), 2).forEach { it.click(); Thread.sleep(300) }; until("Die Terminals gehen nicht auf") { s.terminals().size == 2 }
    s.rebuild(); s.settle(); until("Nach dem neuen Fenster fehlt ein Terminal") { s.terminals().size == 2 }; assertEquals(2, s.nav { it.panes.size })
  }

  /** Rückte ein Formular nach dem Erscheinen, träfe daneben, wer sofort hintippt */
  @Test fun formular_steht_still_und_laesst_sich_sofort_treffen() = on { s ->
    val peer = s.client.peers().first(); s.main { it.open(Place.Connections); it.sheet = Sheet.EditPeer(peer.id) }
    fun box() = ui.wait(Until.findObject(By.clazz("android.widget.EditText")), 5000)?.visibleBounds
    val at = checkNotNull(box()); Thread.sleep(700); assertEquals(at, box()); at.touch(); until("Die Tastatur kommt nicht") { keyboard() }
  }

  /** TalkBack drückt Knöpfe, ohne den Schirm zu berühren */
  @Test fun ohne_beruehrung_geoeffnet_bleibt_es_in_der_haelfte() = on(true) { s ->
    val (x, y) = s.pair(); s.main { it.active = 0 }; s.settle(); val title = s.client.project(y.projectId)?.name.orEmpty()
    fun find(n: AccessibilityNodeInfo?): AccessibilityNodeInfo? { if (n == null) return null; val r = Rect().also(n::getBoundsInScreen); if (n.isClickable && r.left > ui.displayWidth / 2 && r.width() > 60 && AccessibilityNodeInfo.AccessibilityAction.ACTION_CLICK in n.actionList && says(n, title)) return n; for (i in 0 until n.childCount) find(n.getChild(i))?.let { return it }; return null }
    val head = find(device.uiAutomation.rootInActiveWindow); assertNotNull("Der Kopf rechts ist nicht zu finden", head); assertTrue(checkNotNull(head).performAction(AccessibilityNodeInfo.ACTION_CLICK))
    until("Das Projekt geht nicht rechts auf") { s.nav { n -> n.panes[1].top.place } == Place.OfProject(y.projectId) }; assertEquals(Place.OfSession(x.id), s.nav { n -> n.panes[0].top.place })
  }
  private fun says(n: AccessibilityNodeInfo, text: String): Boolean = text.isNotEmpty() && (n.text?.contains(text) == true || n.contentDescription?.contains(text) == true || (0 until n.childCount).any { i -> n.getChild(i)?.let { says(it, text) } == true })
}
