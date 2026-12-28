package at.ittrail.werkbank

import android.graphics.Bitmap
import android.net.Uri
import android.view.KeyEvent
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import at.ittrail.werkbank.kern.AssetKind
import at.ittrail.werkbank.kern.LiveStatus
import at.ittrail.werkbank.kern.Repeat
import at.ittrail.werkbank.state.Line
import at.ittrail.werkbank.state.Nav
import at.ittrail.werkbank.state.Place
import at.ittrail.werkbank.state.Saving
import at.ittrail.werkbank.state.Section
import at.ittrail.werkbank.state.Sheet
import at.ittrail.werkbank.state.Spot
import at.ittrail.werkbank.state.phrase
import at.ittrail.werkbank.text.t
import at.ittrail.werkbank.ui.screens.tooOldForPlans
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assume.assumeTrue
import org.junit.Test

/**
 * Geht durch alle Ansichten der Demo und legt von jeder ein Bild ab. Größe, Thema, Sprache und Schrift stellt `pruefung/bilder.sh` vorher am Gerät ein;
 * ohne dessen Angabe `bilder` läuft hier nichts. `nur` wählt Bilder über einen regulären Ausdruck.
 */
class PicturesTest {
  private val args = InstrumentationRegistry.getArguments()
  private val deep = args.getString("tief") != null
  private val only = args.getString("nur")?.toRegex()
  private val ui = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())
  private val dir by lazy { File(InstrumentationRegistry.getInstrumentation().targetContext.getExternalFilesDir(null), "bilder/${args.getString("bilder")}").apply { mkdirs() } }
  private lateinit var stage: Stage
  private var n = 0
  private val missed = ArrayList<String>()

  private fun words(key: String, vararg p: Pair<String, Any>) = stage.store.res.t(key, *p)
  /** wait: Bilder, Karten und Filme brauchen einen Moment */
  private fun shot(name: String, wait: Long = 500, go: (Nav) -> Unit = {}) {
    n++; if (!wants(name)) return
    try { stage.main { it.sheet = null; it.palette = false; go(it) }; snap(name, wait) } catch (e: IllegalStateException) { missed += "$name: ${e.message}" }
  }
  private fun snap(name: String, wait: Long = 500) {
    stage.settle(); Thread.sleep(wait); stage.settle()
    val b = picture(); keep(name, b)
    // Bei großer Schrift steht das meiste unter dem Rand: weiterschieben, bis sich nichts mehr tut
    if (deep) { var last = b; for (k in 1..6) { down(); stage.settle(); Thread.sleep(300); val x = picture(); if (x.sameAs(last)) break; keep("$name-$k", x); last = x } }
  }
  private fun picture(): Bitmap = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot().copy(Bitmap.Config.ARGB_8888, false)
  private fun keep(name: String, b: Bitmap) = File(dir, "%02d-%s.png".format(n, name)).outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
  private fun tap(text: String) { val x = ui.wait(Until.findObject(By.text(text)), 3000) ?: ui.findObject(By.desc(text)) ?: error("„$text“ ist nicht zu sehen"); x.click() }
  private fun tapPart(text: String) = (ui.wait(Until.findObject(By.descStartsWith(text)), 3000) ?: ui.findObject(By.textStartsWith(text)) ?: error("„$text…“ ist nicht zu sehen")).click()
  /** Schiebt weiter, bis es zu sehen ist: Bei großer Schrift steht im Formular vieles unter dem Rand. */
  private fun reach(text: String) { for (k in 1..8) { if (ui.hasObject(By.descStartsWith(text)) || ui.hasObject(By.textStartsWith(text))) return; ui.swipe(ui.displayWidth / 2, ui.displayHeight * 3 / 5, ui.displayWidth / 2, ui.displayHeight * 2 / 5, 24); stage.settle() } }
  private fun wants(name: String) = only == null || only.containsMatchIn(name)
  /** Nicht zu schnell und nicht zu langsam: Auf einem ausgelasteten Emulator wird das eine zum Tippen, das andere zum Halten */
  private fun down() = ui.swipe(ui.displayWidth / 2, ui.displayHeight * 3 / 4, ui.displayWidth / 2, ui.displayHeight / 6, 24)

  private fun up() = ui.swipe(ui.displayWidth / 2, ui.displayHeight * 2 / 5, ui.displayWidth / 2, ui.displayHeight * 3 / 5, 24)

  @Test fun tour() {
    assumeTrue(args.getString("bilder") != null)
    Stage().use { s ->
      stage = s; val c = s.client
      // Erst hier: Der Startbildschirm am Handy bleibt hochkant, und mit dem Beginn der Prüfung hielte Android das fest
      args.getString("dreh")?.let { device("wm user-rotation lock $it"); s.settle(); check(ui.displayRotation == it.toInt()) { "nicht gedreht" } }
      val needs = c.needsYou().first { it.ptyId != null }; val asleep = c.sessions().first { it.live == null && it.attention == null && c.rights(it.id).work }; val busy = c.sessions().first { it.live != null && it.attention == null }
      val away = c.sessions().firstOrNull { it.live != null && it.live?.here == false && c.rights(it.id).work }; val p = needs.projectId; val meeting = c.projects().firstNotNullOf { x -> c.meetings(x.id).firstOrNull { it.videos.isNotEmpty() } }
      val assets = c.projects().flatMap { c.assets(it.id) }.filter { c.rights(it.id).online }
      shot("tafel") { it.reset() }
      if (wants("tafel-unten")) { stage.main { it.reset() }; down(); snap("tafel-unten") }
      shot("projekte") { it.tab(Place.Projects) }
      shot("suchen") { it.tab(Place.Search) }
      shot("sitzung-wartet", 900) { it.open(Place.OfSession(needs.id)) }
      val quiet = c.sessions().first { it.ptyId != null && it.attention == null && it.live?.status == LiveStatus.IDLE && c.rights(it.id).work }
      for ((name, x, maybe) in listOf(Triple("nicht-gesendet", quiet, false), Triple("vielleicht-gesendet", quiet, true), Triple("nicht-gesendet-frage", needs, false))) { if (!wants(name)) continue; stage.main { it.open(Place.OfSession(x.id)) }; stage.settle(); shot(name, 900) { s.store.unsent(Lost(checkNotNull(x.ptyId), c.rights(x.id).pc, maybe)) }; s.main { s.store.lost.clear() } }
      if (wants("sitzung-wartet-verlauf")) { stage.main { it.open(Place.OfSession(needs.id)) }; try { tap(words("session.history")); snap("sitzung-wartet-verlauf") } catch (e: IllegalStateException) { missed += "Reiter Verlauf: ${e.message}" } }
      shot("sitzung-arbeitet", 900) { it.open(Place.OfSession(busy.id)) }
      // Unten Dateien und wer noch arbeitet, dann ein Subagent samt Auftrag aufgeklappt
      if (wants("subagents")) try {
        val x = c.sessions().first { it.id.endsWith("demo-1") }; stage.main { it.reset(); it.open(Place.OfSession(x.id)) }; stage.settle(); if (x.ptyId != null) tap(words("session.history")); val h = s.store.histories[x.id]; until("Der Verlauf fehlt") { h.doing.isNotEmpty() }; snap("subagents", 900)
        val a = h.turns.last().agents.first().title; for (k in 1..12) { if (ui.hasObject(By.descStartsWith(a))) break; up(); stage.settle() }; tapPart(a); until("Der Subagent bleibt leer") { h.lines.any { it is Line.Brief } }; stage.settle(); tapPart(words("session.agentBrief")); snap("subagents-auftrag", 900)
      } catch (e: IllegalStateException) { missed += "subagents: ${e.message}" }
      shot("sitzung-schlaeft", 900) { it.open(Place.OfSession(asleep.id)) }
      if (away != null) shot("sitzung-anderswo", 900) { it.open(Place.OfSession(away.id)) }
      shot("anhaengen") { it.open(Place.OfSession(asleep.id)); it.sheet = Sheet.Attach(asleep.id) }
      if (away != null) shot("hierher") { it.open(Place.OfSession(away.id)); it.sheet = Sheet.TakeOver(away.id) }
      shot("verschieben") { it.sheet = Sheet.Move(asleep.id) }
      shot("projekt") { it.open(Place.OfProject(p)) }
      if (wants("projekt-unten")) { stage.main { it.open(Place.OfProject(p)) }; down(); snap("projekt-unten") }
      for (x in Section.entries) shot("projekt-${x.name.lowercase()}", 700) { it.drop(Place.OfProject(p)); it.open(Place.OfProject(p, x)) }
      for (k in AssetKind.entries) assets.firstOrNull { it.kind == k }?.let { a -> shot("asset-${k.name.lowercase()}", 1500) { it.open(Place.OfAsset(a.id)) } }
      c.sites(p).firstOrNull()?.let { x -> shot("web", 2500) { it.open(Place.Web(p, x.url, x.name, x.id)) } }
      c.projects().firstNotNullOfOrNull { x -> c.apps(x.id).firstOrNull()?.let { x.id to it } }?.let { (id, a) -> shot("app", 2500) { it.open(Place.Web(id, a.url, a.url)) } }
      shot("besprechung", 1500) { it.open(Place.OfMeeting(meeting.id)) }
      if (wants("besprechung-unten")) { stage.main { it.open(Place.OfMeeting(meeting.id)) }; Thread.sleep(700); down(); snap("besprechung-unten") }
      shot("verbindungen") { it.open(Place.Connections) }
      shot("verbrauch", 900) { it.open(Place.Usage) }
      if (wants("verbrauch-unten")) { stage.main { it.open(Place.Usage) }; Thread.sleep(700); down(); snap("verbrauch-unten"); down(); snap("verbrauch-ganz-unten") }
      shot("koppeln", 1200) { it.open(Place.Join) }
      shot("einstellungen") { it.drop(Place.Join); it.open(Place.Settings) }
      if (wants("einstellungen-unten")) { stage.main { it.open(Place.Settings) }; down(); down(); snap("einstellungen-unten") }
      val picked = assets.first { it.kind == AssetKind.PDF }
      for ((name, dots, at) in listOf(Triple("menue-sitzung", words("session.more"), Place.OfSession(asleep.id)), Triple("menue-projekt", words("common.moreAbout", "name" to checkNotNull(c.project(p)).name), Place.OfProject(p)), picked.let { a -> Triple("menue-datei", words("common.moreAbout", "name" to a.name), Place.OfAsset(a.id)) })) if (wants(name)) {
        n++; try { stage.main { it.sheet = null; it.reset(); it.open(at) }; stage.settle(); tap(dots); snap(name, 700); ui.pressBack() } catch (e: IllegalStateException) { missed += "$name: ${e.message}" }
      }
      val word = if (words("app.connect") == "PC verbinden") "Meldung" else "alarm"
      if (InstrumentationRegistry.getInstrumentation().targetContext.resources.configuration.screenWidthDp >= 700) {
        shot("zwei-sitzung-projekt", 900) { it.reset(); it.open(Place.OfSession(busy.id)); it.open(Place.OfProject(p), side = true) }
        shot("zwei-terminal-asset", 1500) { it.reset(); it.open(Place.OfSession(needs.id)); it.open(Place.OfAsset(assets.first { a -> a.kind == AssetKind.PDF }.id), side = true) }
        // Auf dieses Wort hin fragt auch die zweite Sitzung um eine Freigabe
        if (wants("zwei-freigaben")) { val y = c.sessions().first { it.ptyId != null && it.live?.status == LiveStatus.IDLE && it.attention == null && c.rights(it.id).work }; stage.main { stage.store.terminals[checkNotNull(y.ptyId)].send("Hol dir die Erlaubnis dafür") }; until("Die zweite Sitzung fragt nicht", 30_000) { c.session(y.id)?.attention != null }; shot("zwei-freigaben", 1500) { it.reset(); it.open(Place.OfSession(needs.id)); it.open(Place.OfSession(y.id), side = true) } }
        if (wants("zwei-stelle-zeitplaene")) { val h = runBlocking { c.searchAnswers(word) }.first { it.sessionId != busy.id }; val timed = c.projects().first { c.rights(it.id).plan && c.plans(it.id).isNotEmpty() }
          shot("zwei-stelle-zeitplaene", 1500) { it.reset(); it.open(Place.OfSession(h.sessionId), spot = Spot(h.before.toLong(), h.at, word)); it.open(Place.OfProject(timed.id, Section.Plans), side = true) } }
        shot("zwei-ohne-leiste", 900) { it.bar = false }; stage.main { it.bar = true; it.reset() }
        shot("palette") { it.palette = true }; stage.main { it.palette = false }
      }
      // Eine Datei ist noch unterwegs, die vorige ist gespeichert
      if (wants("datei-speichern")) { stage.main { stage.store.savings.add(Saving(picked.name)); stage.store.say(phrase("android.saved", "name" to assets.first { a -> a.kind == AssetKind.IMAGE }.name)) }; shot("datei-speichern", 1500) { it.reset(); it.open(Place.OfAsset(picked.id)) }; stage.main { stage.store.savings.clear(); stage.store.toasts.clear() } }
      shot("lizenzen") { it.open(Place.Licences) }
      val plans = c.projects().filter { c.rights(it.id).plan }.flatMap { c.plans(it.id) }
      for ((k, x) in plans.withIndex()) { shot("zeitplaene-$k") { it.reset(); it.open(Place.OfProject(x.projectId, Section.Plans)) }; if (wants("zeitplan-offen-$k")) { stage.main { it.reset(); it.open(Place.OfProject(x.projectId, Section.Plans)) }; stage.settle(); tapPart(x.title); snap("zeitplan-offen-$k") } }
      for ((name, at) in listOf("uhr" to "plan.time", "kalender" to "plan.date")) if (wants("zeitplan-$name")) { stage.main { it.reset() }; stage.settle(); stage.main { it.sheet = Sheet.EditPlan(p) }; stage.settle(); if (name == "kalender") { reach(words("plan.once")); tapPart(words("plan.once")) }; reach(words(at) + ":"); tapPart(words(at) + ":"); snap("zeitplan-$name", 900); if (name == "kalender" && s.app.resources.configuration.screenHeightDp < 480) { ui.findObject(By.clazz("android.widget.EditText")).click(); snap("zeitplan-$name-tippen", 1500) } }
      if (wants("antworten")) { stage.main { it.reset(); it.tab(Place.Search) }; stage.settle(); Thread.sleep(1500); device("input text $word"); if (deep) ui.pressBack(); snap("antworten", 1200) }
      if (wants("stelle")) runBlocking { c.searchAnswers(word) }.let { l -> for ((k, h) in listOf(l.first(), l.last()).withIndex()) shot("stelle-$k", 1500) { it.reset(); it.open(Place.OfSession(h.sessionId), spot = Spot(h.before.toLong(), h.at, word)) }; shot("stelle-weg", 1500) { it.reset(); it.open(Place.OfSession(l[0].sessionId), spot = Spot(l[0].before.toLong(), 1, word)) } }
      val peer = c.peers().first()
      for ((name, x) in listOf(
        "neuer-agent" to Sheet.NewAgent(p), "neuer-agent-offen" to Sheet.NewAgent(), "weitergeben" to Sheet.Give(p, c.assets(p).first().name), "projekt-aendern" to Sheet.EditProject(p), "projekt-neu" to Sheet.NewProject,
        "zeitplan-neu" to Sheet.EditPlan(p), "zeitplan-aendern" to plans.first { it.repeat == Repeat.WEEKLY }.let { Sheet.EditPlan(it.projectId, it.id) }, "sitebin-aendern" to Sheet.EditSite(p, c.sites(p).firstOrNull()?.id), "link-neu" to Sheet.EditLink(p), "kontakt-aendern" to Sheet.EditContact(p, c.contacts(p).firstOrNull()?.id), "pc-aendern" to Sheet.EditPeer(peer.id),
        "pc-trennen" to Sheet.CutPeer(peer.id), "zugangscode" to Sheet.ProxyCode(peer.id), "aufnahme-umbenennen" to Sheet.RenameMeeting(meeting.id), "aufnahme-loeschen" to Sheet.BinMeeting(meeting.id),
        "geteilt" to Sheet.Shared(listOf(Uri.parse("content://at.ittrail.werkbank.test/Baustelle.jpg")), ""), "ausgeblendet" to Sheet.Hidden, "tasten" to Sheet.Keys,
      )) shot("blatt-$name", 700) { it.reset(); it.sheet = x }
      // Rund zwei Sekunden braucht die Demo für eine Antwort, der Satz dazu kommt nach knapp einer: Das Bild entsteht dazwischen
      if (wants("antwort-unterwegs")) { n++; stage.main { it.reset(); it.open(Place.OfSession(needs.id)) }; stage.settle(); Thread.sleep(900); tap(s.app.getString(at.ittrail.werkbank.terminal.R.string.terminal_say_answer, "1")); Thread.sleep(1100); keep("antwort-unterwegs", picture()) }
      if (wants("verworfen")) { n++; stage.main { it.reset(); it.open(Place.OfSession(c.needsYou().first { it.ptyId != null && it.live?.status == LiveStatus.WAITING }.id)) }; stage.settle(); Thread.sleep(900); tap(s.app.getString(at.ittrail.werkbank.terminal.R.string.terminal_say_answer, "1")); s.window { w -> for (a in intArrayOf(KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP)) w.dispatchKeyEvent(KeyEvent(a, KeyEvent.KEYCODE_H)) }; Thread.sleep(500); keep("verworfen", picture()) }
      if (wants("treffer")) { stage.main { it.reset(); it.tab(Place.Search) }; stage.settle(); Thread.sleep(1500); device("input text " + if (words("app.connect") == "PC verbinden") "Windmesser" else "gauge"); snap("suchen-treffer", 1200) }

      if (listOf("limit", "alt", "viele").any { x -> only?.containsMatchIn(x) != false }) {
        s.scene("limit"); val at = s.client.sessions().filter { it.limit != null }.sortedBy { it.limit?.again == null }
        shot("limit-tafel"); shot("limit-projekt") { it.open(Place.OfProject(at[0].projectId)) }; for ((k, x) in at.withIndex()) shot("limit-sitzung-$k", 900) { it.reset(); it.open(Place.OfSession(x.id)) }
        if (wants("limit-terminal")) { stage.main { it.reset(); it.open(Place.OfSession(at.first { it.ptyId != null }.id)) }; stage.settle(); tap(words("app.terminal")); snap("limit-terminal", 900) }
        s.scene("alt"); s.client.projects().first { s.client.rights(it.id).tooOldForPlans }.let { x -> shot("alt-zeitplaene") { it.open(Place.OfProject(x.id, Section.Plans)) } }
        s.scene("viele"); if (wants("viele-stelle")) { val q = if (word == "alarm") "lightning rod" else "Blitzableiter"; val h = runBlocking { s.client.searchAnswers(q) }.first(); shot("viele-stelle", 1500) { it.open(Place.OfSession(h.sessionId), spot = Spot(h.before.toLong(), h.at, q)) } }
      }
      if (listOf("ziffern", "warten", "offline", "ansehen", "zustaende", "leer").any { x -> only?.containsMatchIn(x) != false }) {
        s.scene("ziffern"); shot("ziffern", 900) { it.open(Place.Join) }
        s.scene("warten"); shot("warten", 900) { it.open(Place.Join) }
        s.scene("offline"); shot("offline-tafel"); shot("offline-sitzung") { it.open(Place.OfSession(s.client.sessions().first().id)) }; shot("offline-projekt") { it.open(Place.OfProject(s.client.projects().first().id)) }
        s.scene("ansehen"); shot("ansehen-sitzung", 900) { it.open(Place.OfSession(s.client.sessions().first().id)) }; shot("ansehen-projekt") { it.open(Place.OfProject(s.client.projects().first().id)) }
        s.scene("zustaende"); shot("zustaende-verbindungen") { it.open(Place.Connections) }; shot("zustaende-tafel") { it.reset() }
        s.scene("leer"); shot("leer-tafel"); shot("leer-projekte") { it.tab(Place.Projects) }; shot("leer-suchen") { it.tab(Place.Search) }
      }
      // Zuletzt, denn danach steht in dem Fenster nichts anderes mehr
      for ((name, text) in listOf("einfuegen" to "cd C:\\Projekte\\Preisliste\nnpm ci\nnpm run build -- --mode=production --out-dir=C:\\Freigabe\\Preisliste\\Fruehjahr\ngit add -A\ngit commit -m \"Preisliste neu\"\ngit push\nRemove-Item -Recurse alt\n", "einfuegen-eine" to "npm run build\n", "einfuegen-rest" to "npm ci\nnpm run build"))
        shot(name, 900) { Pasting(s).insert(text) }
      check(missed.isEmpty()) { missed.joinToString("\n") }
    }
  }
  private fun device(command: String) { InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand(command).close(); Thread.sleep(1500) }
}
