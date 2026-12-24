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
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import at.ittrail.werkbank.kern.Found
import at.ittrail.werkbank.kern.Part
import at.ittrail.werkbank.kern.PeerStatus
import at.ittrail.werkbank.kern.Project
import at.ittrail.werkbank.kern.SearchHit
import at.ittrail.werkbank.kern.Session
import at.ittrail.werkbank.state.LocalNav
import at.ittrail.werkbank.state.LocalStore
import at.ittrail.werkbank.state.Place
import at.ittrail.werkbank.state.live
import at.ittrail.werkbank.state.tried
import at.ittrail.werkbank.text.LocalNow
import at.ittrail.werkbank.text.age
import at.ittrail.werkbank.text.t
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
import at.ittrail.werkbank.ui.parts.Token
import at.ittrail.werkbank.ui.parts.rememberText
import at.ittrail.werkbank.ui.parts.slashes
import at.ittrail.werkbank.ui.parts.sunk
import at.ittrail.werkbank.ui.parts.titleLines
import at.ittrail.werkbank.ui.parts.wraps
import kotlinx.coroutines.delay

/** Suchen: Projekte und Sitzungen nach Titel, darunter alles, was man je geschrieben hat. Vor dem Tippen stehen die zuletzt geöffneten da. */
@Composable
fun SearchScreen() {
  var q by rememberSaveable { mutableStateOf("") }
  Page(null, head = { SearchField(q, { q = it }, Modifier.weight(1f).padding(vertical = 6.dp)) }, actions = { HeadLink() }) { Results(q, Modifier.imePadding()) }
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
  val store = LocalStore.current; val client = store.client ?: return; val needle = q.trim()
  val projects = live(Part.SESSIONS) { projects() }; val byId = remember(projects) { projects.associateBy { it.id } }
  val recent = live(Part.SESSIONS, store.prefs.recent) { store.prefs.recent.mapNotNull { session(it) } }; val latest = live(Part.SESSIONS) { sessions().take(8) }
  val found = live(Part.SESSIONS, needle) { if (needle.isEmpty()) Found(emptyList(), emptyList()) else jump(needle, 12u) }
  val hits by produceState<List<SearchHit>?>(if (needle.length < 3) emptyList() else null, client, needle) { value = if (needle.length < 3) emptyList() else null; if (needle.length >= 3) { delay(220); value = tried { client.search(needle) }.getOrElse { emptyList() } } }
  // Solange ein PC seine Verläufe noch einliest, kann etwas fehlen
  val reading = live(Part.PEERS) { peers().filter { it.indexing < 1 && it.status == PeerStatus.CONNECTED } }
  val texts = remember(hits, found) { hits.orEmpty().take(60).mapNotNull { h -> client.session(h.sessionId)?.let { h to it } } }
  LazyColumn(modifier.fillMaxSize()) {
    if (needle.isEmpty()) {
      if (recent.isNotEmpty()) { item("recent") { SectionHead(t("app.lastOpened")) }; items(recent, { it.id }) { SessionRow(it, byId[it.projectId]) } }
      else if (latest.isNotEmpty()) { item("latest") { SectionHead(t("android.latest")) }; items(latest, { it.id }) { SessionRow(it, byId[it.projectId]) } }
      return@LazyColumn
    }
    if (found.projects.isNotEmpty()) { item("projects") { SectionHead(t("common.projects")) }; items(found.projects, { "p" + it.id }) { Hit(it) } }
    if (found.sessions.isNotEmpty()) { item("sessions") { SectionHead(t("android.sessions")) }; items(found.sessions, { "s" + it.id }) { SessionRow(it, byId[it.projectId]) } }
    if (texts.isNotEmpty()) { item("texts") { SectionHead(t("app.written")) }; items(texts.size, { "t$it" }) { TextHit(texts[it].first, texts[it].second, byId[texts[it].second.projectId], needle) } }
    items(reading, { "r" + it.id }) { Text(t("app.indexing", "name" to it.name, "percent" to (it.indexing * 100).toInt()), Modifier.padding(16.dp), LocalColors.current.ink2, style = Type.second) }
    if (hits == null) item("busy") { Text(t("android.searching"), Modifier.padding(16.dp), LocalColors.current.ink2, style = Type.second) }
    else if (found.projects.isEmpty() && found.sessions.isEmpty() && texts.isEmpty()) item("none") { Empty(t("android.nothingFound"), t("android.nothingFoundText")) }
  }
}
@Composable
private fun Hit(p: Project) {
  val nav = LocalNav.current
  Entry(p.name, { nav.open(Place.OfProject(p.id)) }) { Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = 16.dp, vertical = 8.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) { Token(p, 36.dp); Text(p.name, style = Type.strong) } }
}
@Composable
private fun TextHit(h: SearchHit, s: Session, p: Project?, q: String) {
  val nav = LocalNav.current; val res = LocalResources.current; val now = LocalNow.current; val c = LocalColors.current; val line = remember(h.text, q) { excerpt(h.text, q) }
  Entry(listOf(line.text, s.title, res.age(h.at, now)).filter { it.isNotEmpty() }.joinToString(), { nav.open(Place.OfSession(s.id)) }) {
    Row(Modifier.fillMaxWidth().heightIn(min = 60.dp).padding(horizontal = 16.dp, vertical = 9.dp), Arrangement.spacedBy(13.dp)) {
      Token(p, 36.dp); Column(Modifier.weight(1f)) { Text(line, style = Type.body, maxLines = 3, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis); Beside(act = { Text(res.age(h.at, now), color = c.ink2, style = Type.small) }) { Ellipsis(s.title, it, Type.small, c.ink2) } }
    }
  }
}
/** Die Stelle rund um den Treffer, die Suchwörter fett */
fun excerpt(text: String, q: String): AnnotatedString {
  val flat = text.replace(Regex("\\s+"), " ").trim(); val words = q.lowercase().split(' ').filter { it.isNotEmpty() }; val low = flat.lowercase()
  val first = words.map { low.indexOf(it) }.filter { it >= 0 }.minOrNull() ?: 0
  val from = if (first > 70) flat.lastIndexOf(' ', first - 40).coerceAtLeast(0) else 0; val part = (if (from > 0) "… " else "") + flat.substring(from).trimStart().take(240); val lp = part.lowercase(); val keep = slashes(part)
  return buildAnnotatedString {
    var i = 0
    while (i < part.length) { val w = words.filter { lp.startsWith(it, i) }.maxByOrNull { it.length }; if (w != null && lp.length == part.length) { withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(part.substring(i, i + w.length)) }; i += w.length } else { append(part[i]); if (i in keep) append('\u2060'); i++ } }
  }
}
