package at.ittrail.werkbank.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import at.ittrail.werkbank.kern.AnswerHit
import at.ittrail.werkbank.kern.Found
import at.ittrail.werkbank.kern.Part
import at.ittrail.werkbank.kern.PeerStatus
import at.ittrail.werkbank.kern.Project
import at.ittrail.werkbank.kern.SearchHit
import at.ittrail.werkbank.kern.Session
import at.ittrail.werkbank.state.LocalNav
import at.ittrail.werkbank.state.LocalStore
import at.ittrail.werkbank.state.Place
import at.ittrail.werkbank.state.Spot
import at.ittrail.werkbank.state.live
import at.ittrail.werkbank.state.tried
import at.ittrail.werkbank.text.LocalNow
import at.ittrail.werkbank.text.age
import at.ittrail.werkbank.text.marks
import at.ittrail.werkbank.text.spokenAge
import at.ittrail.werkbank.text.t
import at.ittrail.werkbank.text.terms
import at.ittrail.werkbank.ui.Entry
import at.ittrail.werkbank.ui.LocalColors
import at.ittrail.werkbank.ui.SessionRow
import at.ittrail.werkbank.ui.Type
import at.ittrail.werkbank.ui.parts.Beside
import at.ittrail.werkbank.ui.parts.Ellipsis
import at.ittrail.werkbank.ui.parts.Empty
import at.ittrail.werkbank.ui.parts.Icon
import at.ittrail.werkbank.ui.parts.IconButton
import at.ittrail.werkbank.ui.parts.Page
import at.ittrail.werkbank.ui.parts.Text
import at.ittrail.werkbank.ui.parts.TextButton
import at.ittrail.werkbank.ui.parts.Token
import at.ittrail.werkbank.ui.parts.glued
import at.ittrail.werkbank.ui.parts.marked
import at.ittrail.werkbank.ui.parts.rememberText
import at.ittrail.werkbank.ui.parts.sunk
import at.ittrail.werkbank.ui.parts.titleLines
import at.ittrail.werkbank.ui.parts.wraps
import kotlinx.coroutines.delay

/** Suchen: Projekte und Sitzungen nach Titel, darunter alles, was man je geschrieben hat. Vor dem Tippen stehen die zuletzt geöffneten da. */
@Composable
fun SearchScreen() {
  var q by rememberSaveable { mutableStateOf("") }
  Page(null, typed = true, head = { SearchField(q, { q = it }, Modifier.weight(1f).padding(vertical = 6.dp)) }, actions = { HeadLink() }) { Results(q, Modifier.imePadding()) }
}

@Composable
fun SearchField(q: String, set: (String) -> Unit, modifier: Modifier = Modifier) {
  val c = LocalColors.current; val focus = remember { FocusRequester() }; val label = t("app.searchField")
  // Am schmalen Handy braucht der Hinweis zwei Zeilen. Das Feld bleibt beim Tippen so hoch, sonst spränge die Liste mit dem ersten Buchstaben.
  val density = LocalDensity.current; var high by remember(density) { mutableStateOf(0.dp) }
  LaunchedEffect(Unit) { withFrameNanos { }; focus.requestFocus() }
  BasicTextField(rememberText(q, set), modifier.focusRequester(focus).semantics { contentDescription = label }, lineLimits = TextFieldLineLimits.SingleLine, textStyle = Type.body.copy(color = c.onLacquer), cursorBrush = SolidColor(c.onLacquer), keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
    decorator = { inner ->
      Row(Modifier.fillMaxWidth().sunk(c.lacquerLow, 8.dp).heightIn(min = 46.dp).padding(start = 13.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
        Icon("search", size = 18.dp, tint = c.onLacquer2); Box(Modifier.weight(1f).padding(end = if (q.isEmpty()) 12.dp else 0.dp).padding(vertical = 8.dp).heightIn(min = if (wraps) 0.dp else high), Alignment.CenterStart) { if (q.isEmpty()) Ellipsis(label, Modifier.onSizeChanged { with(density) { high = it.height.toDp() } }, color = c.onLacquer2, lines = titleLines); inner() }
        if (q.isNotEmpty()) IconButton("close", t("app.clear"), { set("") }, tint = c.onLacquer2, size = 16.dp)
      }
    })
}

@Composable
fun Results(q: String, modifier: Modifier = Modifier) {
  val store = LocalStore.current; val nav = LocalNav.current; val client = store.client ?: return; val needle = q.trim()
  val projects = live(Part.SESSIONS) { projects() }; val byId = remember(projects) { projects.associateBy { it.id } }
  val recent = live(Part.SESSIONS, store.prefs.recent) { store.prefs.recent.mapNotNull { session(it) } }; val latest = live(Part.SESSIONS) { sessions().take(8) }
  val found = live(Part.SESSIONS, needle) { if (needle.isEmpty()) Found(emptyList(), emptyList()) else jump(needle, 12u) }
  val hits by produceState<List<SearchHit>?>(if (needle.length < 3) emptyList() else null, client, needle) { value = if (needle.length < 3) emptyList() else null; if (needle.length >= 3) { delay(220); value = tried { client.search(needle) }.getOrElse { emptyList() } } }
  // Die alten Antworten gehen mit dem nächsten Zeichen; schlägt die Suche fehl, bleibt das Übrige stehen
  val said by produceState<List<AnswerHit>?>(if (needle.length < 2) emptyList() else null, client, needle) { value = if (needle.length < 2) emptyList() else null; if (needle.length >= 2) { delay(120); value = tried { client.searchAnswers(needle) }.getOrElse { emptyList() } } }
  // Solange ein PC seine Verläufe noch einliest, kann etwas fehlen
  val reading = live(Part.PEERS) { peers().filter { it.indexing < 1 && it.status == PeerStatus.CONNECTED } }
  val texts = remember(hits, found) { hits.orEmpty().take(60).mapNotNull { h -> client.session(h.sessionId)?.let { h to it } } }
  val answers = remember(said) { said.orEmpty().mapNotNull { h -> client.session(h.sessionId)?.let { h to it } } }
  // Bis die Antworten da sind, steht oben schon nur so viel, wie daneben bleibt: Sonst rückte unter dem Finger alles zusammen
  var all by rememberSaveable(needle) { mutableStateOf(false) }; val names = found.projects.size + found.sessions.size; val n = names + texts.size; val most = if (all || said?.isEmpty() == true) n else 6
  LazyColumn(modifier.fillMaxSize()) {
    if (needle.isEmpty()) {
      if (recent.isNotEmpty()) { item("recent") { SectionHead(t("app.lastOpened")) }; items(recent, { it.id }) { SessionRow(it, byId[it.projectId]) } }
      else if (latest.isNotEmpty()) { item("latest") { SectionHead(t("android.latest")) }; items(latest, { it.id }) { SessionRow(it, byId[it.projectId]) } }
      return@LazyColumn
    }
    if (names > 0) { item("places") { SectionHead(t("palette.places")) }; items(found.projects.take(most), { "p" + it.id }) { Hit(it) }; items(found.sessions.take(maxOf(0, most - found.projects.size)), { "s" + it.id }) { SessionRow(it, byId[it.projectId]) } }
    val mine = texts.take(maxOf(0, most - names)); if (mine.isNotEmpty()) { item("texts") { SectionHead(t("app.written")) }; items(mine.size, { "t$it" }) { i -> val (h, s) = mine[i]; TextHit(h.text, h.at, s, byId[s.projectId], needle) { nav.open(Place.OfSession(s.id)) } } }
    if (n > most) item("all") { TextButton(t("palette.showAll", "n" to n), { all = true }, Modifier.padding(start = 6.dp)) }
    if (answers.isNotEmpty()) { item("answers") { SectionHead(t("palette.answers")) }; items(answers.size, { "a$it" }) { i -> val (h, s) = answers[i]; TextHit(h.text, h.at, s, byId[s.projectId], needle) { nav.open(Place.OfSession(s.id), spot = Spot(h.before.toLong(), h.at, needle)) } } }
    items(reading, { "r" + it.id }) { Text(t("app.indexing", "name" to it.name, "percent" to (it.indexing * 100).toInt()), Modifier.padding(16.dp), LocalColors.current.ink2, style = Type.second) }
    if (hits == null || said == null) item("busy") { Text(t("android.searching"), Modifier.padding(16.dp), LocalColors.current.ink2, style = Type.second) }
    else if (n == 0 && answers.isEmpty()) item("none") { Empty(t("android.nothingFound"), t("android.nothingFoundText")) }
  }
}
@Composable
private fun Hit(p: Project) {
  val nav = LocalNav.current
  Entry(p.name, { nav.open(Place.OfProject(p.id)) }) { Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = 16.dp, vertical = 8.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) { Token(p, 36.dp); Text(p.name, style = Type.strong) } }
}
@Composable
private fun TextHit(text: String, at: Long, s: Session, p: Project?, q: String, open: () -> Unit) {
  val res = LocalResources.current; val now = LocalNow.current; val c = LocalColors.current; val line = remember(text, q) { excerpt(text, q) }
  Entry(listOf(line.text, s.title, res.spokenAge(at, now)).filter { it.isNotEmpty() }.joinToString(), open) {
    Row(Modifier.fillMaxWidth().heightIn(min = 60.dp).padding(horizontal = 16.dp, vertical = 9.dp), Arrangement.spacedBy(13.dp)) {
      Token(p, 36.dp); Column(Modifier.weight(1f)) { Text(line, style = Type.body, maxLines = 3, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis); Beside(act = { Text(res.age(at, now), color = c.ink2, style = Type.small) }) { Ellipsis(s.title, it, Type.small, c.ink2) } }
    }
  }
}
/** Die Stelle rund um den Treffer, was gesucht ist hervorgehoben */
fun excerpt(text: String, q: String): AnnotatedString {
  val flat = text.replace(Regex("\\s+"), " ").trim(); val terms = terms(q, listOf(flat)); val first = marks(flat, terms).firstOrNull()?.first ?: 0
  val from = if (first > 70) flat.lastIndexOf(' ', first - 40).coerceAtLeast(0) else 0; val part = glued((if (from > 0) "… " else "") + flat.substring(from).trimStart().take(240))
  return AnnotatedString(part).marked(marks(part, terms))
}
