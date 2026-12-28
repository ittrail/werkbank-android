package at.ittrail.werkbank

import android.app.Activity
import android.app.Instrumentation
import android.content.Intent
import android.content.IntentFilter
import android.content.res.Configuration
import android.graphics.Bitmap
import android.net.Uri
import android.os.SystemClock
import android.provider.MediaStore
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.webkit.WebView
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ComposeTimeoutException
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasAnySibling
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.unit.dp
import androidx.core.content.IntentCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.children
import androidx.test.espresso.Espresso
import androidx.test.uiautomator.UiDevice
import at.ittrail.werkbank.kern.AgentRun
import at.ittrail.werkbank.kern.Asset
import at.ittrail.werkbank.kern.AttentionReason
import at.ittrail.werkbank.kern.Author
import at.ittrail.werkbank.kern.LiveStatus
import at.ittrail.werkbank.kern.PeerStatus
import at.ittrail.werkbank.kern.Repeat
import at.ittrail.werkbank.kern.Session
import at.ittrail.werkbank.kern.TermKind
import at.ittrail.werkbank.state.HistoryOf
import at.ittrail.werkbank.state.Line
import at.ittrail.werkbank.state.Place
import at.ittrail.werkbank.state.Section
import at.ittrail.werkbank.state.Sheet
import at.ittrail.werkbank.state.Spot
import at.ittrail.werkbank.state.phrase
import at.ittrail.werkbank.state.put
import at.ittrail.werkbank.text.dateTime
import at.ittrail.werkbank.text.dayName
import at.ittrail.werkbank.text.t
import at.ittrail.werkbank.ui.WerkbankTheme
import at.ittrail.werkbank.ui.parts.Text
import at.ittrail.werkbank.ui.parts.topList
import at.ittrail.werkbank.ui.screens.tooOldForPlans
import java.io.File
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.AssumptionViolatedException
import org.junit.Rule
import org.junit.Test

/** Die wichtigsten Wege, bedient wie von einem Menschen, gegen die Demo aus dem Kern */
class FlowsTest {
  @get:Rule val ui = createEmptyComposeRule()

  /** Der Prüfer nimmt nur Wege ohne Rückgabe */
  private fun on(scene: String = "voll", go: (Stage) -> Unit) = Stage(scene).use { s -> try { go(s) } catch (e: AssumptionViolatedException) { throw e } catch (e: Throwable) { s.photo(); throw e } }

  private fun Stage.words(key: String, vararg p: Pair<String, Any>) = store.res.t(key, *p)
  private fun said(text: String, part: Boolean = true) = SemanticsMatcher("sagt „$text“") { n -> hasText(text, part).matches(n) || hasContentDescription(text, part).matches(n) }
  private fun waitFor(m: SemanticsMatcher, ms: Long = 10_000) { ui.waitUntil("${m.description} kommt nicht", ms) { ui.onAllNodes(m).fetchSemanticsNodes().isNotEmpty() } }
  private fun waitGone(m: SemanticsMatcher, ms: Long = 10_000) = ui.waitUntil("${m.description} geht nicht weg", ms) { ui.onAllNodes(m).fetchSemanticsNodes().isEmpty() }
  /** Liegt ein Blatt darüber, gilt der Finger dem Blatt */
  private fun tap(text: String, part: Boolean = false) { val m = said(text, part).and(hasClickAction()).and(isEnabled()); waitFor(m); val top = m.and(hasAnyAncestor(isDialog())); ui.onAllNodes(if (ui.onAllNodes(top).fetchSemanticsNodes().isEmpty()) m else top)[0].performClick() }

  /** Auf welchem PC eine Sitzung läuft, steht in ihrem Kopf, auch wenn sie schläft. Und wer in den Projekten ist, sieht am Reiter der Tafel, dass jemand wartet. */
  @Test fun kopf_nennt_den_pc_und_der_reiter_wer_wartet() = on { s ->
    val far = s.client.peers().filter { it.status == PeerStatus.CONNECTED }; assertTrue(far.size > 1)
    for (x in listOf(s.client.sessions().first { it.live != null }, s.client.sessions().first { it.live == null && it.attention == null && s.client.rights(it.id).online })) { s.main { it.open(Place.OfSession(x.id)) }; waitFor(said(checkNotNull(s.client.project(x.projectId)).name + ", ").and(said(", " + s.client.rights(x.id).pc))) }
    var wide = false; s.window { wide = it.resources.configuration.screenWidthDp >= 700 }; assumeTrue(!wide); s.main { it.tab(Place.Projects) }; waitFor(said(s.words("sidebar.needsTip", "n" to s.client.needsYou().size)).and(said(s.words("common.board"))))
  }

  @Test fun marke_filtert_und_gibt_wieder_frei() = on { s ->
    val p = s.client.projects().first { x -> s.client.sessionsOf(x.id).any { it.live != null } }
    tap("${p.name}: ", true); waitFor(said(s.words("home.only", "project" to p.name))); tap(s.words("home.showAll")); waitGone(said(s.words("home.only", "project" to p.name)))
  }

  @Test fun rueckfrage_im_terminal_beantworten() = on { s ->
    val x = s.client.needsYou().first { it.ptyId != null && it.attention?.reason == AttentionReason.WAITING }
    tap(x.title, true); s.answer(x, "1")
    until("Die Sitzung wartet noch") { s.client.session(x.id)?.attention == null }
  }

  /** Eine Antwort zählt erst, wenn die Frage lange genug dasteht */
  private fun Stage.ripe(x: Session) = later("Die Tasten bleiben matt") { store.terminals[checkNotNull(x.ptyId)].screen.ready }
  private fun Stage.answer(x: Session, key: String) { val yes = device.targetContext.getString(at.ittrail.werkbank.terminal.R.string.terminal_say_answer, key); waitFor(said(yes)); ripe(x); tap(yes) }

  /** Nur mit einer angesteckten Tastatur schreibt man im Terminal los, ohne vorher darauf zu tippen. `pruefung/tests.sh` lässt sie am PC dran. */
  private fun Stage.typing() = assumeTrue("nur mit angesteckter Tastatur", device.targetContext.resources.configuration.keyboard != android.content.res.Configuration.KEYBOARD_NOKEYS)

  /** Auf dieses Wort hin fragt die Demo gleich nach der ersten Freigabe noch einmal, und jede Antwort braucht dort einen Augenblick. Ein zweiter Tipp träfe eine Frage, die noch niemand gesehen hat. */
  @Test fun zweite_freigabe_gibt_es_erst_wenn_die_frage_dasteht() = on { s ->
    s.typing()
    val x = s.client.sessions().first { it.ptyId != null && it.live?.status == LiveStatus.IDLE && it.attention == null && s.client.rights(it.id).work }; val term = s.store.terminals[checkNotNull(x.ptyId)]
    s.main { it.open(Place.OfSession(x.id)) }; tap(s.words("app.terminal")); later("Das Terminal ist nicht da") { term.shown && term.had }; s.main { term.send("Hol dir zwei Erlaubnisse") }; until("Sie fragt nicht") { s.client.session(x.id)?.attention?.reason == AttentionReason.WAITING }
    val yes = said(s.device.targetContext.getString(at.ittrail.werkbank.terminal.R.string.terminal_say_answer, "1")); val under = said(s.device.targetContext.getString(at.ittrail.werkbank.terminal.R.string.terminal_answering)); val lost = said(s.device.targetContext.getString(at.ittrail.werkbank.terminal.R.string.terminal_refused)); waitFor(yes.and(isEnabled())); s.ripe(x)
    // Der ungeduldige Finger tippt weiter auf dieselbe Stelle, und eine angeschlossene Tastatur schickt Ziffer und Enter
    val spot = ui.onNode(yes).fetchSemanticsNode().boundsInWindow.center; val start = SystemClock.uptimeMillis(); ui.onNode(yes).performClick(); ui.onNode(yes).assertIsNotEnabled()
    var n = 0; while (SystemClock.uptimeMillis() - start < 900 || n == 0) { n++; UiDevice.getInstance(s.device).click(spot.x.toInt(), spot.y.toInt()); s.window { w -> for (k in intArrayOf(KeyEvent.KEYCODE_1, KeyEvent.KEYCODE_ENTER)) for (a in intArrayOf(KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP)) w.dispatchKeyEvent(KeyEvent(a, k)) } }
    waitFor(lost); waitFor(yes.and(isEnabled()), 20_000); assertEquals("Die zweite Frage hat niemand beantwortet", AttentionReason.WAITING, s.client.session(x.id)?.attention?.reason)
    Thread.sleep(1500); assertEquals(AttentionReason.WAITING, s.client.session(x.id)?.attention?.reason)
    // Der Satz zu den verworfenen Tasten steht, bis wieder etwas hinausgeht
    ui.onNode(lost).assertIsDisplayed(); s.ripe(x); ui.onNode(yes).performClick(); waitFor(under); ui.onAllNodes(lost).assertCountEquals(0); until("Die zweite Antwort kommt nicht an") { s.client.session(x.id)?.attention == null }; waitGone(under)
  }

  /** Wer nach einer Freigabe gleich weitertippt, erfährt sofort, dass es nicht hinausging */
  @Test fun verworfenes_steht_sofort_da_und_bleibt_bis_wieder_etwas_hinausgeht() = on { s ->
    s.typing()
    val x = s.client.needsYou().first { it.ptyId != null && it.attention?.reason == AttentionReason.WAITING }; val lost = s.device.targetContext.getString(at.ittrail.werkbank.terminal.R.string.terminal_refused)
    fun type(key: Int) = s.window { w -> for (a in intArrayOf(KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP)) w.dispatchKeyEvent(KeyEvent(a, key)) }
    // Angesagt wird nur, was sich an einer Stelle ändert, die schon da war
    fun spoken() = ui.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.LiveRegion).and(said("").or(said(lost)))).fetchSemanticsNodes().map { it.id }
    tap(x.title, true); s.answer(x, "1"); val before = spoken(); type(KeyEvent.KEYCODE_H); waitFor(said(lost), 700); assertEquals("Der Satz steht an einer neuen Stelle", 1, before.intersect(spoken().toSet()).size); repeat(12) { type(KeyEvent.KEYCODE_A); Thread.sleep(200) }
    ui.onNode(said(lost)).assertIsDisplayed(); Thread.sleep(3_200); ui.onNode(said(lost)).assertIsDisplayed(); type(KeyEvent.KEYCODE_H); waitGone(said(lost))
  }

  /** Nimmt der PC eine Freigabe weg und gibt sie wieder, ist das Terminal nicht zu Ende. Auch neu aufgeschlagen muss es wieder da sein. */
  @Test fun terminal_kommt_nach_dem_ende_wieder() = on { s ->
    val x = s.client.sessions().first { it.ptyId != null && it.live?.status == LiveStatus.IDLE && it.attention == null && s.client.rights(it.id).work }; val term = s.store.terminals[checkNotNull(x.ptyId)]
    s.main { it.open(Place.OfSession(x.id)) }; tap(s.words("app.terminal")); later("Das Terminal ist nicht da") { term.shown && term.had }; term.ended(0); waitGone(said(s.words("app.terminal"), false).and(hasClickAction()))
    s.main { it.back() }; ui.waitForIdle(); s.main { it.open(Place.OfSession(x.id)) }; tap(s.words("app.terminal")); later("Neu aufgeschlagen bleibt es beendet") { term.shown && term.ended == null }
    term.ended(0); until("Das Ende kommt nicht an") { term.ended == 0 }; term.reset(); until("Es beginnt von vorn und bleibt beendet") { term.ended == null }
  }

  /** Hat der PC die Verbindung aufgehoben, erscheint nichts „von selbst“ wieder */
  @Test fun von_drueben_getrennt_verspricht_kein_wiederkommen() = on("zustaende") { s ->
    val gone = s.client.peers().first { it.status == PeerStatus.REMOVED }; val away = s.client.peers().first { it.status == PeerStatus.OFFLINE }; val said = s.words("remote.removedText", "name" to gone.name); fun at(p: String) = "@${p.take(10)}~C:\\fort"
    for (x in listOf(Place.OfProject(at(gone.id)), Place.OfSession(at(gone.id)), Place.OfAsset(at(gone.id)), Place.OfMeeting(at(gone.id)))) { s.main { it.open(x) }; waitFor(said(said)); assertTrue(ui.onAllNodes(said(s.words("app.connect")).and(hasClickAction())).fetchSemanticsNodes().isNotEmpty()); s.main { it.back() }; waitGone(said(said)) }
    s.main { it.open(Place.OfProject(at(away.id))) }; waitFor(said(s.words("project.farAwayText", "name" to away.name)))
  }

  /** Am PC gerade nicht zu haben: Der letzte Bildschirm bleibt mit einem Satz stehen, geantwortet wird nichts, und von selbst geht es weiter */
  @Test fun terminal_das_gerade_fort_ist_sagt_es_und_nimmt_nichts_an() = on { s ->
    val x = s.client.needsYou().first { it.ptyId != null && it.attention?.reason == AttentionReason.WAITING }; val term = s.store.terminals[checkNotNull(x.ptyId)]; val yes = said(s.device.targetContext.getString(at.ittrail.werkbank.terminal.R.string.terminal_say_answer, "1"))
    s.main { it.open(Place.OfSession(x.id)) }; waitFor(yes); term.away(); waitFor(said(s.words("remote.errRefused"))); waitGone(yes); assertTrue(term.shown)
    term.resumed(); waitFor(yes); waitGone(said(s.words("remote.errRefused"))); ui.onNode(yes).assertIsNotEnabled(); term.caughtUp(); waitFor(yes.and(isEnabled())); assertNotNull(s.client.session(x.id)?.attention)
  }

  @Test fun offene_frage_wird_nur_im_terminal_beantwortet() = on { s ->
    val x = s.client.needsYou().first { it.ptyId != null && it.attention?.reason == AttentionReason.WAITING }; s.main { it.open(Place.OfSession(x.id)) }; waitFor(said(s.words("app.terminal")))
    // Etwas beilegen, während das Terminal offen ist: Es darf nicht als Antwort dort landen
    s.main { s.store.put(x, "\"C:\\Bilder\\1.png\"") }; waitFor(said(s.words("app.giftWaits"))); assertTrue(s.store.drafts[x.id].contains("1.png")); Thread.sleep(1000); assertNotNull(s.client.session(x.id)?.attention)
    tap(s.words("session.history")); waitFor(hasSetTextAction().and(hasText("1.png", true))); waitFor(said(s.words("app.sendAfter"))); ui.onNode(hasContentDescription(s.words("session.send")).and(hasClickAction())).assertIsNotEnabled(); assertNotNull(s.client.session(x.id)?.attention)
    // Beantwortet geht es. Die Meldung liegt noch über dem Knopf dorthin.
    tap(s.words("common.closeMessage")); tap(s.words("app.toTerminal")); s.answer(x, "1"); until("Die Sitzung wartet noch") { s.client.session(x.id)?.attention == null }
    tap(s.words("session.history")); waitFor(hasContentDescription(s.words("session.send")).and(isEnabled())); s.store.drafts[x.id] = ""
  }

  /** Eine Meldung liegt über Tasten, am Handy auch über denen, die eine Frage beantworten. Wer sie antippt, trifft nichts darunter. */
  @Test fun meldung_faengt_den_tipp_ab() = on { s ->
    val x = s.client.needsYou().first { it.ptyId != null && it.attention?.reason == AttentionReason.WAITING }; s.main { it.open(Place.OfSession(x.id)) }; tap(s.words("session.history")); val below = said(s.words("app.toTerminal")).and(hasClickAction()); waitFor(below)
    val at = ui.onNode(below).fetchSemanticsNode().boundsInRoot.center; s.main { s.store.say(phrase("app.giftWaits")) }; val note = said(s.words("app.giftWaits")); waitFor(note); Thread.sleep(400)
    val pad = 12 * s.app.resources.displayMetrics.density; val covers = ui.onNode(note).fetchSemanticsNode().boundsInRoot.let { at.y in it.top - pad..it.bottom + pad }; assumeTrue("Hier liegt die Meldung nicht über dem Knopf", covers)
    ui.onNode(below).performClick(); Thread.sleep(800); assertTrue("Der Tipp fiel durch die Meldung", ui.onAllNodes(below).fetchSemanticsNodes().isNotEmpty())
    tap(s.words("common.closeMessage")); tap(s.words("app.toTerminal")); waitGone(below)
  }

  @Test fun schlafende_sitzung_mit_einer_nachricht_wecken() = on { s ->
    val x = s.client.sessions().first { it.live == null && it.attention == null && s.client.rights(it.id).work }
    s.main { it.open(Place.OfSession(x.id)) }; waitFor(hasSetTextAction()); ui.onNode(hasSetTextAction()).performTextInput("Bau es bitte noch einmal")
    tap(s.words("session.send")); until("Sie ist nicht aufgewacht") { s.client.session(x.id)?.live != null }; waitFor(said("Bau es bitte noch einmal")); assertEquals("", s.store.drafts[x.id])
  }

  @Test fun entwurf_und_ansicht_ueberstehen_das_neue_fenster() = on { s ->
    val x = s.client.sessions().first { it.live == null && it.attention == null && s.client.rights(it.id).work }
    s.main { it.open(Place.OfSession(x.id)) }; waitFor(hasSetTextAction()); ui.onNode(hasSetTextAction()).performTextInput("Halb fertig"); ui.waitForIdle()
    s.rebuild(); s.main { assertEquals(Place.OfSession(x.id), it.top) }; waitFor(hasText("Halb fertig").and(hasSetTextAction())); s.store.drafts[x.id] = ""
  }

  @Test fun nur_ansehen_heisst_kein_schreibfeld_sondern_ein_satz() = on("ansehen") { s ->
    val x = s.client.sessions().first { !s.client.rights(it.id).work && it.live == null }; val why = checkNotNull(s.client.rights(x.id).why)
    s.main { it.open(Place.OfSession(x.id)) }; waitFor(said(s.words(why.key, *why.params.toList().toTypedArray()))); ui.onAllNodes(hasSetTextAction()).assertCountEquals(0)
  }

  @Test fun link_einfuegen_zugangscode_nachreichen_ziffern_vergleichen() = on("leer") { s ->
    val link = "https://proxy.example.org/koppeln#" + "a".repeat(40)
    s.main { it.open(Place.Join) }; tap(s.words("remote.paste")); waitFor(hasSetTextAction()); ui.onNode(hasSetTextAction()).performTextInput(link)
    tap(s.words("remote.joinGo")); waitFor(said(s.words("remote.relayCodeNeeded", "host" to "proxy.example.org"))); ui.onNode(hasSetTextAction()).performTextInput("kurz"); tap(s.words("remote.joinGo"))
    waitFor(said(s.words("remote.errProxyCode"))); ui.onNode(hasSetTextAction()).performTextReplacement("falsch-123"); tap(s.words("remote.joinGo"))
    waitFor(said(s.words("remote.relayCodeWrong", "host" to "proxy.example.org"))); ui.onNode(hasSetTextAction()).performTextInput("erfunden-7"); tap(s.words("remote.joinGo"))
    waitFor(said("3 1 8 4 0 2")); tap(s.words("remote.codeSame")); until("Es kam kein PC dazu") { s.client.peers().any { it.status == PeerStatus.CONNECTED } }
    ui.waitUntil(10_000) { var on = false; s.main { on = it.top == Place.Board }; on }
  }

  /** Kamera, einfügen, Einladung: Die Geste geht dieselben Schritte wieder zurück und verlässt das Verbinden erst am Anfang */
  @Test fun verbinden_geht_schritt_fuer_schritt_zurueck() = on("leer") { s ->
    fun top(): Place { var p: Place = Place.Board; s.main { p = it.top }; return p }
    // Der Weg der Geste. Die Taste nähme im Emulator manchmal noch die Tastatur an sich, die gerade zugeht; sie kommt in pruefung/echt.mjs dran.
    fun back() { ui.waitForIdle(); s.window { it.onBackPressedDispatcher.onBackPressed() } }
    s.store.copy("https://proxy.example.org/koppeln#" + "b".repeat(40), true); s.main { it.open(Place.Join) }; tap(s.words("remote.paste")); waitFor(hasSetTextAction().and(isFocused()))
    tap(s.words("android.paste")); waitFor(said(s.words("remote.joinGo"))); back(); waitFor(hasSetTextAction()); assertEquals(Place.Join, top()); assertNull(s.client.pairing())
    back(); waitFor(said(s.words("remote.paste")).and(hasClickAction())); assertEquals(Place.Join, top()); back(); ui.waitUntil(5_000) { top() != Place.Join }
  }

  @Test fun fremder_code_wird_benannt_und_nicht_geoeffnet() = on("leer") { s ->
    s.main { it.open(Place.Join) }; tap(s.words("remote.paste")); waitFor(hasSetTextAction()); ui.onNode(hasSetTextAction()).performTextInput("https://example.org/speisekarte")
    ui.waitForIdle(); Thread.sleep(1200); ui.onAllNodesWithText(s.words("remote.joinGo")).assertCountEquals(0); assertNull(s.client.pairing())
  }

  @Test fun link_aus_einer_nachricht_verbindet_erst_auf_knopfdruck() = on("leer") { s ->
    // Von außen zugestellt wird der Link in pruefung/echt.mjs. Hier käme das Testgerüst mit der eigenen Aufgabe des Fensters durcheinander.
    var own: Intent? = null
    s.window { own = it.intent; s.device.callActivityOnNewIntent(it, Intent(Intent.ACTION_VIEW, Uri.parse("werkbank://koppeln/proxy.example.org#" + "a".repeat(40)), it, MainActivity::class.java)) }
    ui.waitUntil(10_000) { var on = false; s.main { on = it.top == Place.Join }; on }; assertNull(s.store.client?.pairing())
    s.window { it.intent = own } // Daran erkennt das Testgerüst sein Fenster beim Schließen
  }

  /** Sonst käme „Braucht dich“ unsichtbar über dem Rand dazu, weil eine Liste ihre oberste Zeile festhält. Der Inhalt kommt wie in den Ansichten fertig hinein. */
  @Test fun was_oben_dazukommt_ist_zu_sehen() = on { s ->
    val more = mutableStateOf(false)
    s.window { w -> w.setContent { WerkbankTheme(false) { val m = more.value; LazyColumn(Modifier.fillMaxSize().safeDrawingPadding(), topList(m)) { if (m) item("neu") { Text("Neu ganz oben") }; items(80, { it }) { Text("Zeile $it") } } } } }
    waitFor(said("Zeile 0")); s.main { more.value = true }; waitFor(said("Neu ganz oben")); ui.onNode(said("Neu ganz oben")).assertIsDisplayed()
  }

  @Test fun asset_an_einen_agent_geben() = on { s ->
    val p = s.client.projects().first { x -> s.client.assets(x.id).isNotEmpty() && s.client.rights(x.id).work && s.client.sessionsOf(x.id).any { it.live?.here != false } }; val a = s.client.assets(p.id).first()
    s.main { it.open(Place.OfProject(p.id, Section.Assets)) }; tap(a.name, true); tap(s.words("media.giveAgent"))
    val x = s.client.sessionsOf(p.id).first { it.live?.here != false }; tap(x.title, true); until("Der Pfad fehlt in der Eingabe") { x.id in s.store.inTerminal || a.name.substringBeforeLast('.').take(6) in s.store.drafts[x.id] }; s.store.drafts[x.id] = ""
  }

  @Test fun neuer_agent_startet() = on { s ->
    val p = s.client.projects().first { s.client.rights(it.id).work }; val before = s.client.sessionsOf(p.id).size
    s.main { it.sheet = Sheet.NewAgent(p.id) }; waitFor(hasSetTextAction()); ui.onAllNodes(hasSetTextAction())[0].performTextInput("Sag hallo"); tap(s.words("dialogs.start"))
    until("Es kam keine Sitzung dazu") { s.client.sessionsOf(p.id).size > before }; ui.waitUntil(10_000) { var on = false; s.main { on = it.top is Place.OfSession }; on }
  }

  /** Wer eine Eingabezeile verlässt, lässt am PC etwas laufen. Es muss wiederzufinden und zu beenden sein. */
  @Test fun verlassene_eingabezeile_steht_beim_projekt() = on { s ->
    fun open(id: String) = s.client.terms(id).filter { it.kind == TermKind.SHELL }
    val p = s.client.projects().first { s.client.rights(it.id).work && open(it.id).isEmpty() }; fun top(): Place { var x: Place? = null; s.main { x = it.top }; return x!! }
    s.main { it.open(Place.OfProject(p.id)) }; tap(s.words("common.moreAbout", "name" to p.name)); tap(s.words("android.openShell")); ui.waitUntil(10_000) { top() is Place.Shell }; val at = top() as Place.Shell
    s.main { it.back() }; val row = "${open(p.id).single().name}, ${s.words("app.shell")}"; tap(row); ui.waitUntil(10_000) { (top() as? Place.Shell)?.pty == at.pty }
    tap(s.words("app.shellClose")); until("Sie läuft weiter") { open(p.id).isEmpty() }; waitGone(said(row)); assertEquals(Place.OfProject(p.id), top())
  }

  /** Zweimal schnell getippt, ein Agent */
  @Test fun als_neuer_agent_startet_genau_einer() = on { s ->
    val x = s.client.sessions().first { it.live == null && it.attention == null && s.client.rights(it.id).work }; val before = s.client.sessions().size
    s.main { it.open(Place.OfSession(x.id)) }; waitFor(hasSetTextAction()); ui.onNode(hasSetTextAction()).performTextInput("Fang neu an"); val m = said(s.words("session.asNewAgent"), false).and(hasClickAction()); waitFor(m)
    ui.onNode(m).performTouchInput { down(center); up(); advanceEventTime(90); down(center); up() }
    ui.waitUntil(10_000) { var on = false; s.main { n -> on = n.top.let { it is Place.OfSession && it.id != x.id } }; on }; Thread.sleep(1500); assertEquals(before + 1, s.client.sessions().size); assertEquals("", s.store.drafts[x.id])
  }

  /** Wie `until`, treibt dabei aber die Uhr von Compose weiter, sonst zeichnete sich inzwischen nichts neu */
  private fun later(why: String, ok: () -> Boolean) = ui.waitUntil(why, 15_000, ok)
  private fun page(v: View): WebView? = v as? WebView ?: (v as? ViewGroup)?.children?.firstNotNullOfOrNull(::page)
  private fun Stage.js(code: String): String { val said = LinkedBlockingQueue<String>(); window { w -> page(w.window.decorView)?.evaluateJavascript(code, said::add) ?: said.add("keine Seite") }; return said.poll(10, TimeUnit.SECONDS) ?: "keine Antwort" }
  private fun Stage.openApp() {
    val (p, a) = client.projects().filter { client.rights(it.id).work }.firstNotNullOf { x -> client.apps(x.id).firstOrNull()?.let { x.id to it } }
    main { it.open(Place.Web(p, a.url, a.title)) }; var last = ""
    try { later("") { last = js("document.readyState + (document.body ? document.body.innerText.length > 0 : false)"); last == "\"completetrue\"" } } catch (_: ComposeTimeoutException) { error("Die Seite kommt nicht: $last") }; js("window.halb = 'ausgefüllt'")
  }
  /** Eine Datei auszusuchen öffnet eine andere App. Die Seite muss danach noch da sein, sonst ginge die Datei an eine, die es nicht mehr gibt. */
  @Test fun web_app_bleibt_stehen_waehrend_man_woanders_ist() = on { s ->
    s.openApp(); val at = s.js("location.href"); s.away(); ui.waitForIdle(); Thread.sleep(800); assertEquals("\"ausgefüllt\"", s.js("window.halb")); assertEquals(at, s.js("location.href"))
    val file = File(s.device.targetContext.cacheDir, "wahl.txt").apply { writeText("Inhalt") }
    val picked = s.device.addMonitor(IntentFilter(Intent.ACTION_OPEN_DOCUMENT).apply { addDataType("*/*") }, Instrumentation.ActivityResult(Activity.RESULT_OK, Intent().setData(Uri.fromFile(file))), true)
    s.js("document.body.innerHTML = '<input type=file style=\"position:fixed;inset:0;width:100%;height:100%\">'"); var spot = Offset.Zero; s.window { w -> val v = checkNotNull(page(w.window.decorView)); val xy = IntArray(2); v.getLocationOnScreen(xy); spot = Offset(xy[0] + v.width / 2f, xy[1] + v.height / 2f) }
    UiDevice.getInstance(s.device).click(spot.x.toInt(), spot.y.toInt()); later("Es kommt keine Dateiauswahl") { picked.hits > 0 }; later("Die Datei kommt nicht an") { s.js("document.querySelector('input').files.length") == "1" }; s.device.removeMonitor(picked); file.delete()
  }
  /** Quer baut sich am Handy alles neu auf, weil dort Platz für die Leiste ist */
  @Test fun quer_gehalten_bleibt_die_web_app_quer_und_offen() = on { s ->
    assumeTrue(s.device.targetContext.resources.configuration.smallestScreenWidthDp < 600)
    fun now(): Int { var x = 0; s.window { x = it.resources.configuration.orientation }; return x }
    s.openApp(); tap(s.words("browser.toLandscape")); later("Es dreht sich nicht") { now() == Configuration.ORIENTATION_LANDSCAPE }; Thread.sleep(2000); assertEquals(Configuration.ORIENTATION_LANDSCAPE, now()); assertEquals("\"ausgefüllt\"", s.js("window.halb"))
    tap(s.words("browser.toPortrait")); later("Es bleibt quer") { now() == Configuration.ORIENTATION_PORTRAIT }; assertEquals("\"ausgefüllt\"", s.js("window.halb"))
    tap(s.words("browser.toLandscape")); later("Es dreht sich nicht") { now() == Configuration.ORIENTATION_LANDSCAPE }; s.main { it.back() }; later("Wer die Seite verlässt, bleibt quer") { now() == Configuration.ORIENTATION_PORTRAIT }
  }

  /** Solange die App gesperrt ist, kann mehreres ankommen. Nichts davon verdrängt das andere. */
  @Test fun geteiltes_kommt_der_reihe_nach() = on { s ->
    val x = s.client.sessions().first { it.live == null && s.client.rights(it.id).work }; var own: Intent? = null
    s.window { w -> own = w.intent; for (n in listOf("Erstens", "Zweitens")) s.device.callActivityOnNewIntent(w, Intent(Intent.ACTION_SEND).setClass(w, MainActivity::class.java).setType("text/plain").putExtra(Intent.EXTRA_TEXT, n)) }
    waitFor(said("Erstens")); tap(x.title, true); waitFor(said("Zweitens")); tap(x.title, true); until("Etwas fehlt") { s.store.drafts[x.id].let { "Erstens" in it && "Zweitens" in it } }
    s.window { it.intent = own }; s.store.drafts[x.id] = ""
  }

  @Test fun zweimal_getippt_liegt_ein_asset_einmal_bei() = on { s ->
    val x = s.client.sessions().first { it.live == null && s.client.rights(it.id).work && s.client.assets(it.projectId).isNotEmpty() }; val a = s.client.assets(x.projectId).maxBy { it.at }; val name = a.name.substringBeforeLast('.')
    s.main { it.open(Place.OfSession(x.id)); it.sheet = Sheet.Attach(x.id) }; val m = said(a.name).and(hasClickAction()).and(hasAnyAncestor(isDialog())); waitFor(m); ui.onAllNodes(m)[0].performTouchInput { down(center); up(); advanceEventTime(90); down(center); up() }
    until("Der Pfad fehlt") { name in s.store.drafts[x.id] }; Thread.sleep(1200); assertEquals(s.store.drafts[x.id], 1, s.store.drafts[x.id].split(name).size - 1); s.store.drafts[x.id] = ""
  }

  /** Ein Foto liegt nur unverschlüsselt am Gerät, bis es am PC ist */
  @Test fun foto_bleibt_nach_dem_hochladen_nicht_liegen() = on { s ->
    val x = s.client.sessions().first { it.live == null && s.client.rights(it.id).work }; val dir = File(s.device.targetContext.cacheDir, "unterwegs"); dir.listFiles()?.forEach { it.delete() }; var shot: Uri? = null
    val camera = object : Instrumentation.ActivityMonitor() { override fun onStartActivity(i: Intent): Instrumentation.ActivityResult? {
      if (i.action != MediaStore.ACTION_IMAGE_CAPTURE) return null
      shot = IntentCompat.getParcelableExtra(i, MediaStore.EXTRA_OUTPUT, Uri::class.java)?.also { u -> s.device.targetContext.contentResolver.openOutputStream(u)!!.use { o -> Bitmap.createBitmap(40, 30, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.JPEG, 90, o) } }
      return Instrumentation.ActivityResult(Activity.RESULT_OK, null)
    } }
    s.device.addMonitor(camera); s.main { it.open(Place.OfSession(x.id)); it.sheet = Sheet.Attach(x.id) }; tap(s.words("app.takePhoto")); until("Das Foto kommt nicht an") { s.words("app.photoName") in s.store.drafts[x.id] }; s.device.removeMonitor(camera)
    assertNotNull(shot); until("Es liegt noch da: ${dir.list()?.toList()}") { dir.list().isNullOrEmpty() }; s.store.drafts[x.id] = ""
  }

  @Test fun suchen_findet_titel_und_verlauf() = on { s ->
    val x = s.client.sessions().first { it.title.length > 8 }
    s.main { it.tab(Place.Search) }; waitFor(hasSetTextAction()); ui.onNode(hasSetTextAction()).performTextInput(x.title.take(12)); tap(x.title, true); ui.waitForIdle(); s.main { assertTrue(it.top is Place.OfSession) }
  }

  /** Die Liste, in der das steht: Am Tablet rollen die Seitenleiste und die andere Hälfte auch */
  private fun listWith(what: SemanticsMatcher): SemanticsMatcher { val list = hasScrollToIndexAction().and(hasAnyDescendant(what)); waitFor(list); val which = ui.onAllNodes(list).fetchSemanticsNodes().minBy { it.size.width * it.size.height }.id; return SemanticsMatcher("die Liste mit ${what.description}") { it.id == which } }
  private fun Stage.look(word: String) { main { it.tab(Place.Search) }; waitFor(hasSetTextAction()); ui.onNode(hasSetTextAction()).performTextReplacement(word) }
  @Test fun antwort_finden_an_der_stelle_lesen_und_ans_ende_gehen() = on("viele") { s ->
    val word = "Blitzableiter"; val hit = runBlocking { s.client.searchAnswers(word) }.single(); s.look(word); val list = listWith(said(s.words("palette.answers"), false)); val row = said(word).and(said(checkNotNull(s.client.session(hit.sessionId)).title)).and(hasClickAction())
    ui.onNode(list).performScrollToNode(row); ui.onNode(row).performClick(); val note = said(s.words("session.spot"), false); waitFor(note); s.main { assertEquals(Place.OfSession(hit.sessionId), it.top) }
    // Das Gesuchte ist im Bild, und geschrieben wird hier nicht: Man sähe es nicht
    val found = hasText(word, true); waitFor(found); later("Die Stelle ist nicht im Bild") { runCatching { ui.onNode(found).assertIsDisplayed() }.isSuccess }; ui.onAllNodes(said(s.words("session.send"))).assertCountEquals(0)
    val h = s.store.histories[hit.sessionId, hit.before.toLong()]; assertEquals("Der Verlauf endet nicht mit der Stelle", hit.at, h.turns.last { it.by == Author.CLAUDE }.at)
    // Nach oben geht es von hier aus weiter
    val pages = h.turns.size; val here = listWith(found); later("Älteres kommt nicht dazu") { ui.onNode(here).performTouchInput { swipeDown() }; h.turns.size > pages }
    tap(s.words("session.spotEnd")); waitGone(note); waitGone(found); val end = s.store.histories[hit.sessionId]; later("Das Ende fehlt") { end.loaded }; assertTrue(end.turns.last().at > hit.at); s.main { assertTrue(it.spots.isEmpty()) }
  }
  @Test fun aeltere_antworten_gehen_mit_dem_naechsten_zeichen() = on { s ->
    val head = said(s.words("palette.answers"), false); s.look("Meldung"); waitFor(head); ui.onNode(hasSetTextAction()).performTextReplacement("Meldungq"); waitGone(head); waitFor(said(s.words("android.nothingFound")))
    // Viele Treffer drängen die Antworten nicht aus dem Bild
    ui.onNode(hasSetTextAction()).performTextReplacement("er"); val list = listWith(said(s.words("palette.places"), false)); val rest = said(s.words("palette.showAll", "n" to "").substringBefore("  ").trim().substringBefore(' ')).and(hasClickAction()).and(hasAnyAncestor(list)); later("Die Antworten fehlen") { runCatching { ui.onNode(list).performScrollToNode(head) }.isSuccess }; ui.onNode(list).performScrollToNode(rest); ui.onNode(rest).performClick(); waitGone(rest)
  }
  @Test fun stelle_die_es_nicht_mehr_gibt_wird_gesagt() = on { s ->
    val h = runBlocking { s.client.searchAnswers("Meldung") }.first(); s.main { it.open(Place.OfSession(h.sessionId), spot = Spot(h.before.toLong(), 1, "Meldung")) }; waitFor(said(s.words("session.spotGone"))); tap(s.words("session.spotEnd")); waitGone(said(s.words("session.spotGone")))
  }

  @Test fun am_limit_steht_wie_lange_und_ob_es_danach_weitergeht() = on("limit") { s ->
    val x = s.client.sessions().first { it.limit != null && it.limit?.again == null }; s.main { it.open(Place.OfProject(x.projectId)) }; waitFor(said(x.title).and(said(s.words("common.statusLimit", "when" to "").trim())))
    s.main { it.open(Place.OfSession(x.id)) }; waitFor(said(s.words("plan.limitFive"))); tap(s.words("plan.goOnOffer")); later("Sie macht nicht von selbst weiter") { s.client.session(x.id)?.limit?.again != null }
    val on = s.words("plan.goesOn", "when" to "").substringBefore("  "); waitFor(said(on)); tap(on, true); later("Das lässt sich nicht zurücknehmen") { s.client.session(x.id)?.limit?.again == null }; waitFor(said(s.words("plan.goOnOffer")))
  }

  private val switch = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Switch)
  @Test fun zeitplan_anlegen_abschalten_aendern_loeschen_und_zurueckholen() = on { s ->
    val p = s.client.projects().first { s.client.rights(it.id).plan && s.client.plans(it.id).isEmpty() }; val sheet = hasAnyAncestor(isDialog()); fun mine() = s.client.plans(p.id).singleOrNull()
    s.main { it.open(Place.OfProject(p.id, Section.Plans)) }; waitFor(said(s.words("plan.emptyText"))); tap(s.words("plan.add"))
    // Ohne Auftrag geht es nicht, und das steht im Blatt
    tap(s.words("common.save")); waitFor(said(s.words("plan.noPrompt")).and(sheet)); ui.onNode(hasSetTextAction().and(said(s.words("plan.prompt"), false)).and(sheet)).performTextInput("Lies die Fehlerberichte der Nacht"); waitGone(said(s.words("plan.noPrompt")))
    // Am quer stehenden Tablet schiebt die aufgehende Tastatur das Blatt noch hoch: Ein Tipp dorthin, wo die Zeile gerade war, träfe daneben und schlösse es
    fun press(m: SemanticsMatcher) { val it = m.and(sheet); waitFor(it); var was: Rect? = null; var since = 0L; ui.waitUntil("${m.description} steht nicht still", 10_000) { val at = ui.onNode(it).performScrollTo().fetchSemanticsNode().boundsInWindow; if (at != was) { was = at; since = System.nanoTime() }; System.nanoTime() - since > 500_000_000 }; ui.onNode(it).performClick() }
    press(said(s.words("plan.weekly"), false)); press(said(s.store.res.dayName(3), false)); press(said(s.words("plan.time") + ": "))
    val nine = SemanticsMatcher("neun Uhr") { n -> n.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty().any { it.takeWhile(Char::isDigit) == "9" } }; waitFor(nine); ui.onAllNodes(nine)[0].performClick(); ui.waitForIdle(); ui.onNode(said(s.words("usage.ok"), false).and(hasClickAction())).performClick(); waitGone(nine)
    tap(s.words("common.save")); later("Der Zeitplan ist nicht da") { mine() != null }; checkNotNull(mine()).let { assertEquals(Repeat.WEEKLY, it.repeat); assertEquals(listOf(1, 3), it.days); assertEquals("09:00", it.time); assertTrue(it.on); assertNotNull(it.next) }
    val row = said("Lies die Fehlerberichte").and(hasClickAction()); waitGone(sheet); waitFor(row.and(said(s.store.res.dayName(3)))); val turn = row.and(switch); ui.onNode(turn).performClick(); later("Er läuft weiter") { mine()?.on == false }; waitFor(row.and(said(s.words("plan.off"))))
    ui.onNode(row.and(!switch)).performClick(); tap(s.words("plan.edit")); val name = hasSetTextAction().and(said(s.words("plan.title"), false)).and(sheet); waitFor(name); ui.onNode(name).performTextReplacement("Nachtschicht"); tap(s.words("common.save")); later("Der Name bleibt") { mine()?.title == "Nachtschicht" }; assertEquals(false, mine()?.on); waitGone(sheet)
    tap(s.words("plan.remove")); later("Er ist noch da") { mine() == null }; tap(s.words("common.undo")); later("Er kommt nicht zurück") { mine()?.title == "Nachtschicht" }; waitFor(said("Nachtschicht").and(switch))
  }
  /** Ein echter Tipp des Systems neben das Blatt: Das Formular bleibt, mit dem, was darin steht */
  @Test fun tipp_neben_ein_formular_nimmt_getipptes_nicht_mit() = on { s ->
    val p = s.client.projects().first { s.client.rights(it.id).plan }; val sheet = hasAnyAncestor(isDialog()); val field = hasSetTextAction().and(said(s.words("plan.prompt"), false)).and(sheet)
    s.main { it.open(Place.OfProject(p.id, Section.Plans)) }; tap(s.words("plan.add")); waitFor(field); ui.onNode(field).performTextInput("Bleib da"); ui.waitForIdle()
    val at = ui.onNode(said(s.words("plan.newTitle", "project" to p.name), false).and(sheet)).fetchSemanticsNode().boundsInWindow; val auto = androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().uiAutomation
    for ((x, y) in listOf(12 to 600, (at.left / 2).toInt() to (at.top - 120).toInt().coerceAtLeast(70))) { android.os.ParcelFileDescriptor.AutoCloseInputStream(auto.executeShellCommand("input tap $x $y")).use { check(it.readBytes().isEmpty()) }; Thread.sleep(700) }
    waitFor(field.and(hasText("Bleib da", true)))
  }
  @Test fun ein_lauf_fuehrt_zu_seiner_sitzung() = on { s ->
    val x = s.client.projects().filter { s.client.rights(it.id).plan }.flatMap { s.client.plans(it.id) }.first { it.runs.firstOrNull()?.sessionId?.let(s.client::session) != null }
    s.main { it.open(Place.OfProject(x.projectId, Section.Plans)) }; val row = said(x.title).and(hasClickAction()).and(!switch); waitFor(row); ui.onNode(row.and(SemanticsMatcher.keyIsDefined(SemanticsActions.Expand))).performClick(); waitFor(row.and(SemanticsMatcher.keyIsDefined(SemanticsActions.Collapse))); tap(s.words("plan.openSession"), true); ui.waitForIdle(); s.main { assertEquals(Place.OfSession(checkNotNull(x.runs[0].sessionId)), it.top) }
  }
  /** Eine ältere Werkbank kennt sie nicht, und wer nur zusehen darf, legt keine an */
  @Test fun ohne_das_recht_steht_kein_knopf_fuer_zeitplaene() = on("alt") { s ->
    val add = said(s.words("plan.add")).and(hasClickAction()); val old = s.client.projects().first { s.client.rights(it.id).tooOldForPlans }; s.main { it.open(Place.OfProject(old.id, Section.Plans)) }; waitFor(said(s.words("plan.needsUpdate", "name" to s.client.rights(old.id).pc))); ui.onAllNodes(add).assertCountEquals(0)
    s.scene("ansehen"); val p = s.client.projects().first(); s.main { it.open(Place.OfProject(p.id, Section.Plans)) }; ui.waitForIdle(); waitGone(said(s.words("plan.needsUpdateText"))); ui.onAllNodes(add).assertCountEquals(0); ui.onAllNodes(switch.and(!said(s.words("sidebar.onlyRunning")))).assertCountEquals(0) // Der Schalter der Leiste zählt am Tablet nicht
  }

  @Test fun trennen_fragt_nach_und_raeumt_auf() = on { s ->
    val p = s.client.peers().first { it.status == PeerStatus.CONNECTED }
    s.main { it.open(Place.Connections); it.sheet = Sheet.CutPeer(p.id) }; tap(s.words("remote.cutGo")); until("Er ist noch da") { s.client.peers().none { it.id == p.id } }; assertTrue(s.client.projects().none { it.peer == p.id })
  }

  @Test fun geteiltes_kommt_in_die_eingabe_eines_agents() = on { s ->
    val x = s.client.sessions().first { it.live == null && s.client.rights(it.id).work }
    s.main { it.sheet = Sheet.Shared(emptyList(), "https://example.org/Plan") }; tap(x.title, true); until("Der Text fehlt") { "example.org/Plan" in s.store.drafts[x.id] }; s.store.drafts[x.id] = ""
  }

  @Test fun zurueck_geht_schritt_fuer_schritt() = on { s ->
    val x = s.client.sessions().first(); s.main { it.open(Place.OfSession(x.id)); it.open(Place.OfProject(x.projectId)) }; ui.waitForIdle()
    Espresso.pressBack(); ui.waitForIdle(); s.main { assertEquals(Place.OfSession(x.id), it.top) }; Espresso.pressBack(); ui.waitForIdle(); s.main { assertEquals(Place.Board, it.top) }
  }

  /** Getipptes kann ein Passwort sein: Es steht nirgends, und hinaus geht es nur, wenn der Mensch es will */
  @Test fun getipptes_das_nicht_ankam_geht_nur_auf_wunsch_noch_einmal() = on { s ->
    val x = s.client.sessions().first { it.ptyId != null && it.live?.here == true && it.attention == null && s.client.rights(it.id).work }; val gone = s.words("app.unsent"); val pc = s.client.rights(x.id).pc; val torn = s.words("remote.errLost", "name" to pc); val pty = checkNotNull(x.ptyId); val (one, two, three) = listOf(Lost(pty, pc, false), Lost(pty, pc, true), Lost(pty, pc, false))
    s.main { it.open(Place.OfSession(x.id)) }; s.store.unsent(one); s.store.unsent(two); waitFor(said(gone)); assertEquals(0, one.sent)
    tap(s.words("app.sendAgain")); waitFor(said(torn)); waitGone(said(gone)); assertEquals(1, one.sent); tap(s.words("common.closeMessage")); waitGone(said(torn)); assertEquals(0, two.sent)
    // Wer schon woanders ist, liest es in der Meldungszeile und kommt von dort zum Terminal
    s.main { it.reset() }; ui.waitForIdle(); s.store.unsent(three); waitFor(said(gone)); tap(s.words("app.toTerminal")); waitFor(said(s.words("app.sendAgain"))); s.main { assertEquals(Place.OfSession(x.id), it.top) }
    ui.onAllNodes(said("geheim")).assertCountEquals(0); assertEquals(0, three.sent)
    // Wartet sie inzwischen auf eine Antwort, gäbe sie ein Enter darin. Dann wartet auch der Knopf.
    val y = s.client.needsYou().first { it.ptyId != null && it.attention?.reason == AttentionReason.WAITING }; s.main { it.open(Place.OfSession(y.id)) }; s.store.unsent(Lost(checkNotNull(y.ptyId), pc, false)); waitFor(said(s.words("app.sendAfter"))); ui.onAllNodes(said(s.words("app.sendAgain"))).assertCountEquals(0)
  }
  /** Auf dieses Wort hin fragt die Demo genau dann um eine Freigabe, wenn der Auftrag ankommt. Hier weiß bis dahin niemand davon. */
  @Test fun freigabe_geht_auf_waehrend_der_auftrag_unterwegs_ist() = on { s ->
    val x = s.client.sessions().first { it.ptyId != null && it.live?.status == LiveStatus.IDLE && it.attention == null && s.client.rights(it.id).work }; val text = "Hol dir die Erlaubnis sofort"
    s.main { it.open(Place.OfSession(x.id)) }; waitFor(hasSetTextAction()); ui.onNode(hasSetTextAction()).performTextInput(text); tap(s.words("session.send"))
    // Nicht bestätigt, und die App sagt, dass der Auftrag nicht hinausging. Er steht wieder da, wo er herkam.
    waitFor(said(s.words("app.unsent"))); waitFor(said(s.words("remote.errAsks", "name" to s.client.rights(x.id).pc))); waitFor(hasSetTextAction().and(hasText(text))); until("Sie fragt nicht") { s.client.session(x.id)?.attention?.reason == AttentionReason.WAITING }
    waitFor(said(s.words("app.sendAfter"))); ui.onNode(hasContentDescription(s.words("session.send")).and(hasClickAction())).assertIsNotEnabled(); ui.onAllNodes(said(s.words("app.sendAgain"))).assertCountEquals(0)
    Thread.sleep(1500); assertEquals(AttentionReason.WAITING, s.client.session(x.id)?.attention?.reason)
    tap(s.words("app.toTerminal")); s.answer(x, "3"); until("Die Antwort kommt nicht an") { s.client.session(x.id)?.attention == null }
    // Vom Schreiben ist die Tastatur noch offen, und so lange gibt es am niedrigen Schirm keine Reiter
    s.window { WindowCompat.getInsetsController(it.window, it.window.decorView).hide(WindowInsetsCompat.Type.ime()) }; tap(s.words("session.history")); waitFor(hasContentDescription(s.words("session.send")).and(isEnabled())); tap(s.words("session.send")); until("Er geht nicht hinaus") { s.store.drafts[x.id].isEmpty() && s.store.lost.isEmpty() }
  }
  /** Über jeder Nachricht von Claude steht, wann sie kam, und dahinter, wie viele Arbeitsschritte davor lagen */
  @Test fun nachrichten_von_claude_sagen_wann() = on { s ->
    val x = s.client.sessions().first { it.ptyId != null && it.live?.status == LiveStatus.IDLE && it.attention == null && s.client.rights(it.id).work }
    s.main { it.open(Place.OfSession(x.id)) }; val last = runBlocking { s.client.history(x.id, null).turns.last { it.by == Author.CLAUDE } }
    // Unten steht das Ende der Antwort. Ihr Kopf kann darüber aus dem Bild sein, denn dazwischen stehen ihre Subagents.
    ui.onNode(listWith(hasText("Die Tests laufen durch", true))).performScrollToNode(said("${s.store.res.dateTime(last.at)}, ${s.words("session.steps", "n" to last.tools.toInt())}", false))
  }

  /** Die Sitzung, an deren letzter Antwort Subagents und Dateien hängen. Einer arbeitet noch. */
  private fun Stage.thread(): HistoryOf {
    val x = client.sessions().first { it.id.endsWith("demo-1") }; main { it.open(Place.OfSession(x.id)) }; if (x.ptyId != null) tap(words("session.history"))
    val h = store.histories[x.id]; later("Der Verlauf fehlt") { h.loaded && h.doing.isNotEmpty() }; return h
  }
  private fun head(a: AgentRun) = hasContentDescription("${a.title}, ", true).and(hasClickAction())
  private val shut = SemanticsMatcher.keyIsDefined(SemanticsActions.Expand)
  private val open = SemanticsMatcher.keyIsDefined(SemanticsActions.Collapse)
  /** Subagents stehen zugeklappt über dem Text ihrer Antwort, der laufende ganz unten. Aufgeklappt steht darunter, was sie getan haben, und darüber bewegt sich nichts. */
  @Test fun subagents_auf_und_zuklappen() = on { s ->
    val h = s.thread(); val (done, stopped) = h.turns.last().agents; val runs = checkNotNull(h.now).agents.single(); val list = listWith(head(runs)); waitFor(said(s.words("session.working")))
    for ((a, word) in listOf(runs to "session.agentRuns", stopped to "session.agentStopped", done to "session.agentDone")) ui.onNode(list).performScrollToNode(head(a).and(said(s.words(word))).and(shut))
    // Passt der ganze Verlauf ins Bild, ist darüber noch Platz, und er rückt hinauf
    val roomy = ui.onAllNodes(hasText(h.turns.first().text)).fetchSemanticsNodes().isNotEmpty(); val top = ui.onNode(head(done)).fetchSemanticsNode().boundsInRoot.top; val brief = said(s.words("session.agentBrief"), false).and(hasClickAction())
    ui.onNode(head(done)).performClick(); waitFor(head(done).and(open)); waitFor(brief); ui.waitForIdle(); if (!roomy) assertEquals("Die Zeile rutscht weg", top, ui.onNode(head(done)).fetchSemanticsNode().boundsInRoot.top, 4f)
    // Der Auftrag steht erst da, wenn ihn jemand will
    val told = runBlocking { s.client.agentHistory(h.id, done.id, null) }.turns; val task = said(told.first().text.substringAfterLast(". ")); ui.onAllNodes(task).assertCountEquals(0); ui.onNode(brief).performSemanticsAction(SemanticsActions.Expand); waitFor(task)
    // Auch er hat jemanden beauftragt
    val inner = told.last().agents.single(); ui.onNode(list).performScrollToNode(head(inner).and(shut)); ui.onNode(head(inner)).performSemanticsAction(SemanticsActions.OnClick); later("Der innere Subagent bleibt leer") { h.lines.any { it is Line.Lead && it.depth == 2 } }
    ui.onNode(list).performScrollToNode(said(s.words("session.agentHistory", "name" to inner.title)))
    ui.onNode(list).performScrollToNode(head(done)); ui.onNode(head(done)).performSemanticsAction(SemanticsActions.Collapse); waitFor(head(done).and(shut)); assertTrue("Zugeklappt bleibt etwas stehen", h.lines.none { it.depth > 0 })
    ui.onNode(list).performScrollToNode(head(runs)); ui.onNode(head(runs)).performSemanticsAction(SemanticsActions.Expand); later("Vom laufenden kommt nichts") { h.doing.any { it is Line.Works } }; ui.onNode(list).performScrollToNode(said(s.words("session.agentWorks")))
  }
  /** Was du mitgeschickt und was Claude gebaut hat, steht unter der Nachricht und öffnet sich wie auf der Seite Assets */
  @Test fun dateien_stehen_unter_ihrer_nachricht() = on { s ->
    val h = s.thread(); later("Die Dateien fehlen") { h.lines.count { it is Line.Files } == 2 }; val (his, yours) = h.lines.filterIsInstance<Line.Files>().map { it.files }; val list = listWith(head(checkNotNull(h.now).agents.single()))
    fun row(a: Asset) = hasContentDescription("${a.name}, ", true).and(hasClickAction())
    assertEquals(h.turns.last().assets, his.map { it.id }); for (a in his.asReversed()) ui.onNode(list).performScrollToNode(row(a))
    // Das Bild ist zu sehen, also steht nicht noch einmal da, dass eines dabei war
    val photo = yours.single(); ui.onNode(list).performScrollToNode(row(photo)); ui.onAllNodes(said(s.words("session.images", "n" to 1))).assertCountEquals(0)
    ui.onNode(row(photo)).performClick(); s.main { assertEquals(Place.OfAsset(photo.id), it.top) }
  }
  /** Zwei Knöpfe führen von einer deiner Nachrichten zur nächsten: Jede steht dann oben, und hinter der letzten kommt das Ende */
  @Test fun von_nachricht_zu_nachricht_springen() = on("viele") { s ->
    val x = s.client.sessions().first { it.id.endsWith("demo-1") }; s.main { it.open(Place.OfSession(x.id)) }; if (x.ptyId != null) tap(s.words("session.history")); val h = s.store.histories[x.id]; later("Der Verlauf fehlt") { h.lines.isNotEmpty() }
    val up = hasContentDescription(s.words("session.promptBack")); val down = hasContentDescription(s.words("session.promptOn")); waitFor(up.and(isEnabled())); assertTrue(ui.onAllNodes(down.and(isEnabled())).fetchSemanticsNodes().isEmpty())
    val top = with(ui.density) { ui.onAllNodes(hasScrollToIndexAction()).fetchSemanticsNodes().maxWith(compareBy({ it.boundsInRoot.right }, { it.size.width * it.size.height })).boundsInRoot.top + 16.dp.toPx() }; val slack = with(ui.density) { 60.dp.toPx() }
    fun shown(): String? { ui.waitForIdle(); return h.turns.filter { it.by == Author.YOU }.map { it.text }.firstOrNull { text -> ui.onAllNodes(hasText(text)).fetchSemanticsNodes().any { it.boundsInRoot.top in top - 4..top + slack } } }
    val seen = ArrayList<String>(); repeat(4) { ui.onNode(up).performClick(); try { later("") { shown().let { t -> t != null && t !in seen } } } catch (_: ComposeTimeoutException) { error("Sprung ${it + 1} zurück führt zu keiner Nachricht von dir: oben ist $top, da sind ${h.turns.filter { x -> x.by == Author.YOU }.flatMap { x -> ui.onAllNodes(hasText(x.text)).fetchSemanticsNodes().map { n -> "${x.text.takeLast(12)} bei ${n.boundsInRoot.top}" } }}, bisher $seen") }; seen += shown()!! }
    ui.onNode(down).performClick(); later("Der Sprung vor führt nicht zur nächsten") { shown() == seen[2] }
    var n = 0; while (ui.onAllNodes(down.and(isEnabled())).fetchSemanticsNodes().isNotEmpty() && n++ < 12) { ui.onNode(down).performClick(); ui.waitForIdle(); Thread.sleep(400) }; assertTrue("Das Ende kommt nicht", n in 1..8)
  }
  /** Wer etwas abschickt, will es sehen, auch wenn er weit oben gelesen hat */
  @Test fun abgeschicktes_ist_zu_sehen_auch_wenn_man_oben_liest() = on { s ->
    val x = s.client.sessions().filter { it.ptyId != null && it.live?.status == LiveStatus.IDLE && it.attention == null && s.client.rights(it.id).work }.maxBy { runBlocking { s.client.history(it.id, null).turns.sumOf { t -> t.text.length } } }; val text = "Schreib die Zusammenfassung neu"; val end = said(s.words("app.toEnd")).and(hasClickAction())
    s.main { it.open(Place.OfSession(x.id)) }; waitFor(hasSetTextAction()); val h = s.store.histories[x.id]; later("Der Verlauf fehlt") { h.lines.isNotEmpty() }; ui.onNode(hasSetTextAction()).performTextInput(text)
    // Am Tablet rollen auch die Seitenleiste und die andere Hälfte. Der Verlauf ist die Liste über dem Schreibfeld.
    val field = ui.onNode(hasSetTextAction()).fetchSemanticsNode().boundsInWindow; val list = ui.onAllNodes(hasScrollToIndexAction()).fetchSemanticsNodes().filter { it.boundsInWindow.let { b -> b.left <= field.center.x && b.right >= field.center.x } }.maxBy { it.size.width * it.size.height }.id
    later("Der Verlauf rollt nicht") { ui.onNode(SemanticsMatcher("der Verlauf") { it.id == list }).performTouchInput { swipeDown() }; ui.onAllNodes(end).fetchSemanticsNodes().isNotEmpty() }
    tap(s.words("session.send")); waitFor(said(text)); waitGone(end); ui.onNode(said(text, false)).assertIsDisplayed()
  }

  /** Eine Shell, die Eingefügtes nicht festhält, führt fertige Zeilen sofort aus. Vorher fragt die App, und ohne ein Ja geht nichts hinaus. Gegen eine echte Werkbank prüft es pruefung/echt.mjs. */
  @Test fun mehrere_zeilen_in_eine_shell_fragen_vorher() = on { s ->
    val x = Pasting(s); val two = said(s.words("app.pasteRunsTitle", "n" to 2)); val go = said(s.words("app.pasteRunsGo"), false); val rest = said(s.words("app.pasteRunsRest"))
    x.insert("echo eins\necho zwei"); waitFor(two); ui.onNode(said("echo eins\necho zwei")).assertIsDisplayed(); ui.onNode(rest).assertIsDisplayed(); assertTrue(x.out.isEmpty())
    tap(s.words("common.cancel")); waitGone(two); assertTrue("Ohne Ja geht nichts hinaus", x.out.isEmpty())
    // Wer mit Strg+V einfügt und gleich Enter drückt, bricht ab
    s.device.setInTouchMode(false); x.insert("echo eins\necho zwei"); waitFor(two); ui.onNode(said(s.words("common.cancel"), false)).assertIsFocused().performKeyInput { pressKey(Key.Enter) }; waitGone(two); assertTrue("Enter fügt ein", x.out.isEmpty()); s.device.setInTouchMode(true)
    x.insert("echo eins\r\necho zwei\r\n"); waitFor(two); ui.onNode(said(s.words("app.pasteRunsAll"))).assertIsDisplayed(); ui.onAllNodes(rest).assertCountEquals(0); ui.onNode(go).performClick(); waitGone(two); assertEquals(listOf("echo eins\necho zwei\n"), x.out)
    x.insert("echo eine\n"); waitFor(said(s.words("app.pasteRunsTitle", "n" to 1))); ui.onNode(said(s.words("app.pasteRunsOne"))).assertIsDisplayed(); Espresso.pressBack(); waitGone(go); assertEquals(1, x.out.size)
    // Ohne Umbruch läuft nichts los
    x.insert("echo fertig"); ui.waitForIdle(); ui.onAllNodes(go).assertCountEquals(0); assertEquals("echo fertig", x.out.last())
  }
  @Test fun nachricht_die_nicht_hinausging_steht_wieder_im_schreibfeld() = on { s ->
    val x = s.client.sessions().first { it.ptyId != null && it.live?.status == LiveStatus.IDLE && it.attention == null && s.client.rights(it.id).work }; val pc = s.client.rights(x.id).pc; val pty = checkNotNull(x.ptyId); val text = "Schreib die Zusammenfassung neu"
    s.main { it.open(Place.OfSession(x.id)) }; waitFor(hasSetTextAction()); ui.onNode(hasSetTextAction()).performTextInput(text); tap(s.words("session.send")); until("Das Feld wird nicht leer") { s.store.drafts[x.id].isEmpty() }
    s.store.unsent(Lost(pty, pc, false, "$text\n")); waitFor(said(s.words("app.unsent"))); waitFor(hasSetTextAction().and(hasText(text))); assertEquals(0, s.store.histories[x.id].pending.size)
    // Der Text steht im Feld. Ein zweiter Knopf dafür schickte ihn doppelt hinaus.
    ui.onAllNodes(said(s.words("app.sendAgain"))).assertCountEquals(0); tap(s.words("session.send")); waitGone(said(s.words("app.unsent")))
    // Steht er schon in der Eingabezeile am PC und nur das Enter fehlt, gehört er nicht noch einmal ins Feld. Getipptes aus dem Terminal auch nicht.
    until("Das Feld wird nicht leer") { s.store.drafts[x.id].isEmpty() }; s.store.unsent(Lost(pty, pc, true, "\n")); s.store.unsent(Lost(pty, pc, false)); waitFor(said(s.words("remote.errLost", "name" to pc))); ui.waitForIdle(); assertEquals("", s.store.drafts[x.id])
  }
  @Test fun was_der_pc_nicht_annimmt_wird_gemeldet() = on("ansehen") { s ->
    val x = s.client.sessions().first { it.ptyId != null && !s.client.rights(it.id).work }; s.main { it.open(Place.OfSession(x.id)); s.store.terminals[checkNotNull(x.ptyId)].send("geheim") }
    waitFor(said(s.words("app.unsent"))); ui.onAllNodes(said(s.words("app.sendAgain"))).assertCountEquals(0); ui.onAllNodes(said("geheim")).assertCountEquals(0)
  }

  /** Ab Werk erlaubt, auch wenn die Übersicht verdeckt ist. Der Schalter sperrt sie sofort und bleibt über einen Neuaufbau */
  @Test fun bildschirmfotos_lassen_sich_sperren() = on { s ->
    fun shut(): Boolean { var x = false; s.window { x = it.window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE != 0 }; return x }
    val prefs = s.store.prefs; val was = prefs.hideInRecents to prefs.screenshots
    try {
      s.main { prefs.hideInRecents = true; prefs.screenshots = true; it.open(Place.Settings) }; later("Bildschirmfotos sind ab Werk gesperrt") { !shut() }
      val row = said(s.words("android.screenshots")).and(hasClickAction()); ui.onNode(row).performScrollTo().performClick()
      later("Der Schalter sperrt nicht") { !prefs.screenshots && shut() }; s.rebuild(); later("Nach dem Neuaufbau ist es wieder offen") { shut() }
      s.main { prefs.screenshots = true }; later("Eingeschaltet bleibt es gesperrt") { !shut() }; s.away(); later("Nach der Rückkehr bleibt es gesperrt") { !shut() }
    } finally { s.main { prefs.hideInRecents = was.first; prefs.screenshots = was.second } }
  }

  /** Datenschutz und Hilfe gehen in den Browser, auf die Seite in der Sprache der App, auch ohne gekoppelten PC */
  @Test fun datenschutz_und_hilfe_oeffnen_den_browser() = on("leer") { s ->
    val gone = LinkedBlockingQueue<String>(); val watch = object : Instrumentation.ActivityMonitor() { override fun onStartActivity(i: Intent) = i.takeIf { it.action == Intent.ACTION_VIEW }?.let { gone += it.dataString.orEmpty(); Instrumentation.ActivityResult(Activity.RESULT_CANCELED, null) } }
    fun both() { assertEquals("https://werkbank.ittrail.at/datenschutz/", gone.poll(5, TimeUnit.SECONDS)); assertEquals("https://werkbank.ittrail.at/hilfe/", gone.poll(5, TimeUnit.SECONDS)) }
    s.device.addMonitor(watch); s.main { it.open(Place.Settings) }; ui.waitForIdle()
    for (key in listOf("android.privacy", "android.help")) ui.onNode(hasText(s.words("android.open")).and(hasContentDescription(s.words(key), true))).performScrollTo().performClick()
    both()
    // Der erste Bildschirm kommt erst ohne die Beispieldaten
    tap(s.words("app.demoLeave")); waitFor(said(s.words("app.welcome"))); for (key in listOf("android.privacy", "android.help")) ui.onNode(said(s.words(key), false).and(hasClickAction())).performScrollTo().performClick()
    both(); s.device.removeMonitor(watch); s.main { s.store.demo(true) }
  }

  /** Welche Abhängigkeit eine Lizenz braucht, prüft der Bau (buildSrc/Licences.kt). Hier zählt, dass jede mit Wortlaut auf der Seite steht, aus App, Terminal, Schriften und Kern. */
  @Test fun lizenzseite_zeigt_alle_lizenzen() = on { s ->
    val files = s.device.targetContext.assets; val all = files.open("lizenzen/liste.tsv").bufferedReader().use { it.readLines() }.filter { it.isNotBlank() }.map { it.split('\t') }
    for (x in listOf("AndroidX", "Guava", "libzueci", "xterm.js", "Noto Sans Symbols", "Cascadia Mono", "D-DIN", "rustls", "tokio", "uniffi")) assertTrue("$x fehlt", all.any { it[0].startsWith(x) })
    s.main { it.open(Place.Licences) }; val first = said("${all[0][0]}, ${all[0][1]}", false); waitFor(first); val page = ui.onNode(SemanticsMatcher("Liste der Lizenzen") { it.config.getOrNull(SemanticsProperties.CollectionInfo)?.rowCount == all.size + 1 })
    for ((name, licence, file) in all) { page.performScrollToNode(said("$name, $licence", false)); assertTrue("$name ohne Wortlaut", files.open("lizenzen/$file").use { it.readBytes().size } > 400) }
    page.performScrollToNode(said("xterm.js, MIT", false)); tap("xterm.js, MIT"); waitFor(said("Permission is hereby granted, free of charge"))
  }

  /** Oben auf der Tafel steht das Konto, das seinem Limit am nächsten ist. Von dort geht es zu den Zahlen, und jede Aufteilung führt weiter. */
  @Test fun limit_auf_der_tafel_fuehrt_zum_verbrauch() = on { s ->
    val top = s.client.accounts().first(); assertTrue("Das knappste Konto steht nicht vorn", top.limits.any { it.used >= 80 }); tap("${top.name}, ", true)
    // Am Tablet rollt auch die Seitenleiste
    val list = hasScrollToIndexAction().and(hasAnyDescendant(said(s.words("usage.limits"), false))); waitFor(list); val which = ui.onNode(list).fetchSemanticsNode().id; val here = SemanticsMatcher("die Seite Verbrauch") { it.id == which }; val page = ui.onNode(here)
    fun pick(key: String) { val m = said(s.words(key), false).and(hasClickAction()).and(hasAnyAncestor(here)); page.performScrollToNode(hasAnyDescendant(m).or(m)); ui.onNode(m).performScrollTo().performClick().assertIsSelected() }
    pick("usage.tage30"); waitFor(said(s.words("usage.stepTag"), false).and(isSelected())); later("Die Balken fehlen") { runCatching { page.performScrollToNode(said(s.words("usage.chart"))) }.isSuccess }
    pick("usage.models"); page.performScrollToNode(said("Opus 5.6")); pick("usage.bars"); page.performScrollToNode(said(s.words("usage.noConvert")))
    pick("usage.projects"); val p = s.client.projects().first(); val row = said(p.name).and(hasClickAction()).and(hasAnyAncestor(here)); page.performScrollToNode(row); ui.onNode(row).performClick(); ui.waitForIdle(); s.main { assertEquals(Place.OfProject(p.id), it.top) }
  }
  @Test fun verbrauch_ohne_pc_sagt_was_fehlt() = on("leer") { s -> s.main { it.open(Place.Usage) }; waitFor(said(s.words("usage.noPc"))) }

  @Test fun pc_verbinden_steht_auf_der_tafel_beim_namen() = on { s -> ui.onNodeWithText(s.words("app.connect")).assertIsDisplayed(); assertNotNull(s.client) }
}
