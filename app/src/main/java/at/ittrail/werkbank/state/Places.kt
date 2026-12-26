package at.ittrail.werkbank.state

import android.net.Uri
import android.os.Parcelable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.runtime.snapshots.SnapshotStateMap
import androidx.compose.runtime.toMutableStateList
import kotlinx.parcelize.Parcelize

/** Alles, was sich öffnen lässt. Es wird gesichert, damit nach dem Aufräumen des Systems dieselbe Ansicht dasteht. */
sealed interface Place : Parcelable {
  @Parcelize data object Board : Place
  @Parcelize data object Projects : Place
  @Parcelize data object Search : Place
  @Parcelize data class OfSession(val id: String) : Place
  @Parcelize data class OfProject(val id: String, val section: Section? = null) : Place
  @Parcelize data class OfAsset(val id: String) : Place
  @Parcelize data class OfMeeting(val id: String) : Place
  @Parcelize data class Web(val projectId: String, val url: String, val title: String, val siteId: String? = null) : Place
  @Parcelize data class Shell(val projectId: String, val pty: String, val title: String) : Place
  @Parcelize data object Connections : Place
  @Parcelize data object Join : Place
  @Parcelize data object Settings : Place
  @Parcelize data object Usage : Place
  @Parcelize data object Licences : Place
}
enum class Section(val key: String, val icon: String) {
  Agents("common.agents", "agents"), Assets("common.assets", "assets"), Apps("common.apps", "apps"), Sites("common.sitebin", "sitebin"), Links("common.links", "links"), Contacts("common.contacts", "contacts"), Meetings("common.meetings", "meetings"), Plans("common.plans", "plans")
}

/** Was von unten hereinkommt und wieder geht: Fragen und Formulare. */
sealed interface Sheet : Parcelable {
  @Parcelize data class NewAgent(val projectId: String? = null, val cwd: String? = null, val prompt: String = "") : Sheet
  /** asset: Der Pfad steht erst fest, wenn der Agent gewählt ist. samePc: verweist auf Dateien, die nur auf dem PC des Projekts liegen */
  @Parcelize data class Give(val projectId: String, val what: String, val text: String = "", val asset: String? = null, val samePc: Boolean = false) : Sheet
  @Parcelize data class Attach(val sessionId: String) : Sheet
  @Parcelize data class TakeOver(val sessionId: String, val prompt: String? = null) : Sheet
  @Parcelize data class Move(val sessionId: String) : Sheet
  @Parcelize data class EditProject(val id: String) : Sheet
  @Parcelize data object NewProject : Sheet
  @Parcelize data class EditSite(val projectId: String, val id: String? = null) : Sheet
  @Parcelize data class EditLink(val projectId: String, val id: String? = null) : Sheet
  @Parcelize data class EditContact(val projectId: String, val id: String? = null) : Sheet
  @Parcelize data class EditPlan(val projectId: String, val id: String? = null) : Sheet
  @Parcelize data class EditPeer(val id: String) : Sheet
  @Parcelize data class CutPeer(val id: String) : Sheet
  @Parcelize data class ProxyCode(val peerId: String) : Sheet
  @Parcelize data class RenameMeeting(val id: String) : Sheet
  @Parcelize data class BinMeeting(val id: String) : Sheet
  /** Von einer anderen App geteilt */
  @Parcelize data class Shared(val files: List<Uri>, val text: String) : Sheet
  @Parcelize data object Hidden : Sheet
  @Parcelize data object Keys : Sheet
}

/** Frühere Stelle in einem Verlauf, an die ein Treffer führt: `AnswerHit.before` und `at`, dazu die Suche. n unterscheidet zwei Tipps auf denselben Treffer. */
@Parcelize data class Spot(val before: Long, val at: Long, val q: String, val n: Int = 0) : Parcelable

@Parcelize data class Entry(val key: Int, val place: Place) : Parcelable
@Parcelize private data class Saved(val panes: List<List<Entry>>, val ids: List<Int>, val active: Int, val ratio: Float, val sheet: Sheet?, val next: Int, val bar: Boolean, val spots: Map<String, Spot>) : Parcelable

/** id: Daran findet Compose nach einem Neustart wieder, was darin aufgeschlagen war. Am Objekt selbst ginge das nicht, es ist dann ein anderes. */
@Stable
class Pane(entries: List<Entry>, val id: Int) {
  val stack: SnapshotStateList<Entry> = entries.toMutableStateList()
  val top: Entry get() = stack.last()
  /** Unter diesem Namen merkt sich Compose, wo jemand in einer Ansicht war */
  fun keep(e: Entry) = "$id:${e.key}"
}

/**
 * Was offen ist. Am Handy zählt nur der Stapel des aktiven Bereichs, am Tablet stehen bis zu zwei Bereiche nebeneinander, jeder mit eigenem
 * Stapel. Falten und Drehen ändert nur, was davon zu sehen ist, nie was offen ist.
 */
@Stable
class Nav private constructor(private val now: Now, private val own: Pane?) {
  @Stable
  private class Now(saved: Saved?) {
    var next = saved?.next ?: 1
    val panes = saved?.run { panes.mapIndexed { i, p -> Pane(p, ids[i]) } }?.toMutableStateList() ?: mutableStateListOf(Pane(listOf(Entry(0, Place.Board)), 0))
    val spots = mutableStateMapOf<String, Spot>().apply { saved?.spots?.let(::putAll) }
    var active by mutableIntStateOf(saved?.active ?: 0); var ratio by mutableFloatStateOf(saved?.ratio ?: .5f); var sheet by mutableStateOf(saved?.sheet); var bar by mutableStateOf(saved?.bar ?: true); var palette by mutableStateOf(false)
  }
  val panes: SnapshotStateList<Pane> get() = now.panes
  /** Welche Sitzungen gerade an einer früheren Stelle aufgeschlagen sind. Ohne Eintrag steht der Verlauf am Ende. */
  val spots: SnapshotStateMap<String, Spot> get() = now.spots
  var active by now::active
  /** Anteil des linken Bereichs */
  var ratio by now::ratio
  var sheet: Sheet? get() = now.sheet; set(x) { if (x != null) mine(); now.sheet = x }
  /** Leiste am Tablet ausgeklappt */
  var bar by now::bar
  /** Springen am Tablet, liegt über allem */
  var palette by now::palette
  constructor() : this(Now(null), null)

  /** Dasselbe aus Sicht einer Hälfte: Was darin geöffnet wird, öffnet sich auch dort. Ein Finger macht die Hälfte schon vorher aktiv, TalkBack aber drückt Knöpfe ohne Berührung. */
  fun at(pane: Pane) = Nav(now, pane)
  private fun mine() { val i = panes.indexOf(own ?: return); if (i >= 0) active = i }

  val pane: Pane get() = panes[active.coerceIn(panes.indices)]
  val top: Place get() = pane.top.place
  private fun entry(p: Place) = Entry(now.next++, p)

  fun open(place: Place, side: Boolean = false, spot: Spot? = null) {
    mine(); palette = false
    // Wer eine Sitzung sonst irgendwo antippt, will ihr Ende sehen und nicht, was er zuletzt gesucht hat
    if (place is Place.OfSession) { if (spot != null) spots[place.id] = spot.copy(n = now.next++) else spots.remove(place.id) }
    // Schon zu sehen: dorthin. Zweimal nebeneinander stünde dieselbe Sitzung nie richtig da, denn ein Terminal hat nur eine Größe und eine Schreibstelle.
    panes.indexOfFirst { it.top.place == place }.let { if (it >= 0) { active = it; if (side) beside(); return } }
    if (side && panes.size < 2) { panes.add(Pane(listOf(entry(place)), now.next++)); active = 1; alone(place); return }
    if (side) active = 1 - active.coerceIn(0, 1)
    val s = pane.stack
    // Dieselbe Ansicht steht schon tiefer im Stapel: dorthin zurück, statt im Kreis zu wachsen
    val i = s.indexOfLast { it.place == place }
    if (i >= 0) s.removeRange(i + 1, s.size) else s.add(entry(place))
    alone(place)
  }
  /** Rückt die oberste Ansicht in die rechte Hälfte; links steht wieder, was darunter lag. */
  fun beside() { mine(); if (panes.size < 2 && canBack) { val e = pane.stack.removeAt(pane.stack.lastIndex); panes.add(Pane(listOf(e), now.next++)); active = 1 } }
  /** Nimmt sie aus der anderen Hälfte: Dort käme sie beim Zurückgehen sonst ein zweites Mal zum Vorschein. */
  private fun alone(place: Place) { if (place != Place.Board) for (p in panes) if (p !== pane) { p.stack.removeAll { it.place == place }; if (p.stack.isEmpty()) p.stack.add(Entry(0, Place.Board)) } }
  /** Eintrag der Fußleiste */
  fun tab(place: Place) { mine(); pane.stack.run { clear(); add(Entry(0, Place.Board)); if (place != Place.Board) add(entry(place)) }; alone(place) }
  /** Ersetzt die oberste Ansicht: Eine Aufnahme heißt nach dem Umbenennen anders */
  fun swap(from: Place, to: Place) { for (p in panes) for (i in p.stack.indices) if (p.stack[i].place == from) p.stack[i] = entry(to) }
  /** Nimmt eine Ansicht heraus, deren Gegenstand es nicht mehr gibt */
  fun drop(place: Place) { for (p in panes) { p.stack.removeAll { it.place == place }; if (p.stack.isEmpty()) p.stack.add(Entry(0, Place.Board)) } }
  /** Alles von einem getrennten PC */
  fun forget(peer: String) { val key = "@${peer.take(10)}~"; for (p in panes) { p.stack.removeAll { e -> of(e.place).startsWith(key) }; if (p.stack.isEmpty()) p.stack.add(Entry(0, Place.Board)) } }
  private fun of(p: Place): String = when (p) { is Place.OfSession -> p.id; is Place.OfProject -> p.id; is Place.OfAsset -> p.id; is Place.OfMeeting -> p.id; is Place.Web -> p.projectId; is Place.Shell -> p.projectId; else -> "" }
  val canBack: Boolean get() = pane.stack.size > 1
  fun back() { mine(); if (canBack) pane.stack.removeAt(pane.stack.lastIndex) else if (panes.size > 1) closePane(active) }
  fun closePane(i: Int) { if (panes.size > 1) { panes.removeAt(i); active = 0 } else pane.stack.run { clear(); add(Entry(0, Place.Board)) } }
  fun reset() { panes.clear(); panes.add(Pane(listOf(Entry(0, Place.Board)), 0)); active = 0; sheet = null; palette = false; spots.clear() }

  companion object {
    val Keep = Saver<Nav, Parcelable>({ n -> Saved(n.panes.map { it.stack.toList() }, n.panes.map { it.id }, n.active, n.ratio, n.sheet, n.now.next, n.bar, n.spots.toMap()) }, { Nav(Now(it as Saved), null) })
  }
}
