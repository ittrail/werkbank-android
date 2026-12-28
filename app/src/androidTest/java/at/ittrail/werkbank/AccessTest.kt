package at.ittrail.werkbank

import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.accessibility.enableAccessibilityChecks
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.tryPerformAccessibilityChecks
import at.ittrail.werkbank.state.Line
import at.ittrail.werkbank.state.Nav
import at.ittrail.werkbank.state.Place
import at.ittrail.werkbank.state.Saving
import at.ittrail.werkbank.state.Section
import at.ittrail.werkbank.state.Sheet
import at.ittrail.werkbank.state.Spot
import at.ittrail.werkbank.state.Theme
import at.ittrail.werkbank.state.phrase
import at.ittrail.werkbank.text.t
import at.ittrail.werkbank.ui.screens.tooOldForPlans
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/** Jede Ansicht einmal durch das Accessibility Test Framework: Namen, Größe der Flächen, Kontrast. In beiden Themen. */
class AccessTest {
  @get:Rule val ui = createEmptyComposeRule()
  private val found = ArrayList<String>()

  private fun Stage.look(name: String, go: (Nav) -> Unit) {
    main { it.sheet = null; go(it) }; ui.waitForIdle(); Thread.sleep(500); ui.waitForIdle()
    val roots = ui.onAllNodes(isRoot()); for (i in 0 until roots.fetchSemanticsNodes().size) try { roots[i].tryPerformAccessibilityChecks() } catch (e: AssertionError) { found += "$name: ${e.message}" } catch (e: com.google.android.apps.common.testing.accessibility.framework.integrations.espresso.AccessibilityViewCheckException) { found += "$name: ${e.message}" }
  }
  private fun all(theme: Theme) = Stage().use { s ->
    ui.enableAccessibilityChecks(); s.device.runOnMainSync { s.store.prefs.theme = theme }
    val c = s.client; val x = c.needsYou().first { it.ptyId != null }; val asleep = c.sessions().first { it.live == null && it.attention == null && c.rights(it.id).work }; val p = x.projectId; val m = c.projects().firstNotNullOf { q -> c.meetings(q.id).firstOrNull() }; val peer = c.peers().first().id
    s.look("Tafel") { it.reset() }; s.look("Projekte") { it.tab(Place.Projects) }; s.look("Suchen") { it.tab(Place.Search) }
    val word = "Meldung"; val hit = runBlocking { c.searchAnswers(word) }.first(); ui.onNode(hasSetTextAction()).performTextInput(word); ui.waitUntil("Keine Treffer", 10_000) { ui.onAllNodesWithText(s.store.res.t("palette.answers")).fetchSemanticsNodes().isNotEmpty() }; s.look("Treffer") { }; s.look("Frühere Stelle") { it.open(Place.OfSession(hit.sessionId), spot = Spot(hit.before.toLong(), hit.at, word)) }
    val plan = c.projects().filter { c.rights(it.id).plan }.flatMap { c.plans(it.id) }.first { it.runs.size > 1 }; s.main { it.open(Place.OfProject(plan.projectId, Section.Plans)) }; ui.onNode(hasContentDescription(plan.title, true).and(hasClickAction()).and(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button))).performClick(); s.look("Zeitplan offen") { }
    s.look("Terminal") { it.open(Place.OfSession(x.id)) }; s.look("Verlauf") { it.open(Place.OfSession(asleep.id)) }; s.look("Projekt") { it.open(Place.OfProject(p)) }
    val work = c.sessions().first { it.id.endsWith("demo-1") }; val h = s.store.histories[work.id]; fun wait(ok: () -> Boolean) = ui.waitUntil("Der Subagent fehlt", 10_000, ok)
    s.main { it.open(Place.OfSession(work.id)) }; if (work.ptyId != null) ui.onNode(hasText(s.store.res.t("session.history")).and(hasClickAction())).performClick(); wait { h.doing.isNotEmpty() }; s.look("Dateien und Subagents") { }
    val runs = checkNotNull(h.now).agents.single().id; s.main { h.unfold(runs) }; wait { h.doing.any { it is Line.Brief } }; s.main { h.brief(runs, h.doing.first { it is Line.Brief }.key) }; wait { h.doing.any { it is Line.Task } }; s.look("Subagent offen") { }
    for (k in Section.entries) s.look("Projekt ${k.name}") { it.drop(Place.OfProject(p)); it.open(Place.OfProject(p, k)) }
    for (a in c.projects().flatMap { c.assets(it.id) }.distinctBy { it.kind }) s.look("Asset ${a.kind}") { it.open(Place.OfAsset(a.id)) }
    val file = c.projects().flatMap { c.assets(it.id) }.first(); s.main { s.store.savings.add(Saving(file.name)); s.store.say(phrase("android.saved", "name" to file.name)) }; Thread.sleep(900); s.look("Datei wird gespeichert") { it.open(Place.OfAsset(file.id)) }; s.main { s.store.savings.clear(); s.store.toasts.clear() }
    s.look("Besprechung") { it.open(Place.OfMeeting(m.id)) }; s.look("Verbindungen") { it.open(Place.Connections) }; s.look("Verbrauch") { it.open(Place.Usage) }; s.look("Einstellungen") { it.open(Place.Settings) }; s.look("Lizenzen") { it.open(Place.Licences) }; s.look("Koppeln") { it.open(Place.Join) }
    for (sheet in listOf(Sheet.NewAgent(p), Sheet.Give(p, "Skizze.png"), Sheet.Attach(asleep.id), Sheet.EditProject(p), Sheet.NewProject, Sheet.EditLink(p), Sheet.EditContact(p), Sheet.EditSite(p), Sheet.EditPlan(p), Sheet.EditPlan(plan.projectId, plan.id), Sheet.EditPeer(peer), Sheet.CutPeer(peer), Sheet.ProxyCode(peer), Sheet.Hidden, Sheet.Keys)) s.look("Blatt ${sheet::class.simpleName}") { it.reset(); it.sheet = sheet }
    s.scene("ziffern"); s.look("Ziffern") { it.open(Place.Join) }; s.scene("zustaende"); s.look("Zustände") { it.open(Place.Connections) }
    s.scene("alt"); s.look("Zu alt für Zeitpläne") { it.open(Place.OfProject(s.client.projects().first { x -> s.client.rights(x.id).tooOldForPlans }.id, Section.Plans)) }
    s.scene("limit"); val stopped = s.client.sessions().filter { it.limit != null }; for (y in stopped) s.look("Limit ${y.state}") { it.open(Place.OfSession(y.id)) }; s.main { it.open(Place.OfSession(stopped.first { y -> y.ptyId != null }.id)) }; ui.onNode(hasText(s.store.res.t("app.terminal")).and(hasClickAction())).performClick(); s.look("Limit im Terminal") { }
    s.device.runOnMainSync { s.store.prefs.theme = Theme.Auto }; assertTrue(found.joinToString("\n\n"), found.isEmpty())
  }
  @Test fun tag() = all(Theme.Day)
  @Test fun nacht() = all(Theme.Night)
}
