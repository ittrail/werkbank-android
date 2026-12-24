package at.ittrail.werkbank

import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.accessibility.enableAccessibilityChecks
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.tryPerformAccessibilityChecks
import at.ittrail.werkbank.state.Nav
import at.ittrail.werkbank.state.Place
import at.ittrail.werkbank.state.Saving
import at.ittrail.werkbank.state.Section
import at.ittrail.werkbank.state.Sheet
import at.ittrail.werkbank.state.Theme
import at.ittrail.werkbank.state.phrase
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
    s.look("Terminal") { it.open(Place.OfSession(x.id)) }; s.look("Verlauf") { it.open(Place.OfSession(asleep.id)) }; s.look("Projekt") { it.open(Place.OfProject(p)) }
    for (k in Section.entries) s.look("Projekt ${k.name}") { it.drop(Place.OfProject(p)); it.open(Place.OfProject(p, k)) }
    for (a in c.projects().flatMap { c.assets(it.id) }.distinctBy { it.kind }) s.look("Asset ${a.kind}") { it.open(Place.OfAsset(a.id)) }
    val file = c.projects().flatMap { c.assets(it.id) }.first(); s.main { s.store.savings.add(Saving(file.name)); s.store.say(phrase("android.saved", "name" to file.name)) }; Thread.sleep(900); s.look("Datei wird gespeichert") { it.open(Place.OfAsset(file.id)) }; s.main { s.store.savings.clear(); s.store.toasts.clear() }
    s.look("Besprechung") { it.open(Place.OfMeeting(m.id)) }; s.look("Verbindungen") { it.open(Place.Connections) }; s.look("Einstellungen") { it.open(Place.Settings) }; s.look("Lizenzen") { it.open(Place.Licences) }; s.look("Koppeln") { it.open(Place.Join) }
    for (sheet in listOf(Sheet.NewAgent(p), Sheet.Give(p, "Skizze.png"), Sheet.Attach(asleep.id), Sheet.EditProject(p), Sheet.NewProject, Sheet.EditLink(p), Sheet.EditContact(p), Sheet.EditSite(p), Sheet.EditPeer(peer), Sheet.CutPeer(peer), Sheet.ProxyCode(peer), Sheet.Hidden, Sheet.Keys)) s.look("Blatt ${sheet::class.simpleName}") { it.reset(); it.sheet = sheet }
    s.scene("ziffern"); s.look("Ziffern") { it.open(Place.Join) }; s.scene("zustaende"); s.look("Zustände") { it.open(Place.Connections) }
    s.device.runOnMainSync { s.store.prefs.theme = Theme.Auto }; assertTrue(found.joinToString("\n\n"), found.isEmpty())
  }
  @Test fun tag() = all(Theme.Day)
  @Test fun nacht() = all(Theme.Night)
}
