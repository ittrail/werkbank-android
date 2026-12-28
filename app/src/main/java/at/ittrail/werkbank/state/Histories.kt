package at.ittrail.werkbank.state

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import at.ittrail.werkbank.kern.AgentRun
import at.ittrail.werkbank.kern.AgentStatus
import at.ittrail.werkbank.kern.Asset
import at.ittrail.werkbank.kern.AssetKind
import at.ittrail.werkbank.kern.Author
import at.ittrail.werkbank.kern.Client
import at.ittrail.werkbank.kern.Fail
import at.ittrail.werkbank.kern.History
import at.ittrail.werkbank.kern.Meanwhile
import at.ittrail.werkbank.kern.Phrase
import at.ittrail.werkbank.kern.Turn
import at.ittrail.werkbank.text.Block
import at.ittrail.werkbank.text.Markdown
import at.ittrail.werkbank.text.marks
import at.ittrail.werkbank.text.terms
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** Der geladene Teil eines Verlaufs. Bleibt beim Wechsel der Ansicht stehen, damit Zurückkommen sofort geht. until: So weit reicht er, wenn er an einer früheren Stelle beginnt; Neues kommt dort nie dazu. */
@Stable
class HistoryOf(private val store: Store, val id: String, private val until: ULong? = null) {
  /** Daran erkennt eine Ansicht, die das Drehen übersteht, ob sie zu diesem Verlauf schon gerollt ist */
  val born = System.nanoTime()
  var turns by mutableStateOf<List<Turn>>(emptyList()); private set
  /** 0 = Anfang erreicht */
  var before by mutableStateOf(0uL); private set
  var loaded by mutableStateOf(false); private set
  var older by mutableStateOf(false); private set
  var error by mutableStateOf<Phrase?>(null); private set
  /** Abgeschickt, steht aber noch nicht im Verlauf */
  var pending by mutableStateOf<List<Sent>>(emptyList()); private set
  /** Dasselbe in Zeilen zerlegt, das Neueste zuerst: So rollen auch sehr lange Antworten flüssig */
  var lines by mutableStateOf<List<Line>>(emptyList()); private set
  /** Was seit der letzten Antwort geschieht. An einer früheren Stelle steht das nie. */
  var now by mutableStateOf<Meanwhile?>(null); private set
  /** Die Subagents daraus in Zeilen. Sie stehen unter allem anderen, auch unter dem, was noch unterwegs ist. */
  var doing by mutableStateOf<List<Line>>(emptyList()); private set
  /** Siehe `Laid` */
  var within by mutableStateOf<Map<String, List<String>>>(emptyMap()); private set
  var running by mutableStateOf<Set<String>>(emptySet()); private set
  /** Unter dieser Zeile kam zuletzt Früheres dazu. Dann soll stehen bleiben, was darunter steht, sonst das Oberste im Bild. */
  var over: String? = null; private set
  private var open = emptyMap<String, Unfolded>()
  private val parsed = HashMap<String, List<Block>>()
  private var job: Job? = null
  private var again = false

  /** Das Neueste und das Ältere kommen unabhängig voneinander. Der Reihe nach, sonst ginge verloren, was der andere inzwischen dazulegte. */
  private val order = Mutex()
  private suspend fun change(over: String? = null, next: (Known) -> Known) = order.withLock {
    val k = next(Known(turns, now, open)); val c = store.client; val l = withContext(Dispatchers.Default) { lay(k, parsed) { c?.asset(it) } }
    turns = k.turns; now = k.now; open = k.open; this.over = over; lines = l.lines; doing = l.doing; within = l.within; running = l.running
  }

  /** Holt das Ende neu und hängt es an das schon Geladene */
  fun refresh() {
    // An einer früheren Stelle steht schon alles da. Nur eine Datei, die der Stand erst jetzt kennt, kann noch dazukommen.
    if (until != null && loaded) { store.scope.launch { change { it } }; return }
    if (job?.isActive == true) { again = until == null; return }
    val c = store.client ?: return
    job = store.scope.launch {
      tried { page(c) }.onSuccess { h ->
        change { old -> val (list, joined) = join(old.turns, h.turns); if (!joined || !loaded) before = h.before; old.copy(turns = list, now = if (until == null) h.now else null) }
        loaded = true; error = null; pending = pending.filterNot { it.arrived(turns) }
      }.onFailure { error = (it as Fail).phrase(FETCH) }
      if (again) { again = false; job = null; refresh() }
    }
  }
  /** Gleich nach einem Neustart kennt ein PC seine Verläufe noch nicht. Fragte die App nur einmal, hieße es zu Unrecht, die Stelle sei weg. */
  private suspend fun page(c: Client): History { var h = c.history(id, until); var left = if (until == null) 0 else 5; while (h.turns.isEmpty() && left-- > 0) { delay(1_000); h = c.history(id, until) }; return h }
  fun more() {
    if (older || before == 0uL) return
    val c = store.client ?: return; older = true; val from = before
    store.scope.launch {
      tried { c.history(id, from) }.onSuccess { h -> change { k -> if (before != from) k else { before = h.before; k.copy(turns = h.turns + k.turns) } } }.onFailure { store.say((it as Fail).phrase(FETCH), true) }
      older = false
    }
  }

  /** Klappt einen Subagent auf oder zu. Gemerkt wird seine Kennung und nicht die Stelle: Wird aus dem, was gerade geschieht, eine Antwort, bleibt er dort offen. */
  fun unfold(agent: String) { store.scope.launch { change { k -> k.copy(open = if (agent in k.open) k.open - agent else k.open + (agent to Unfolded())) } } }
  /** Ebenso seinen Auftrag. key: dessen Zeile */
  fun brief(agent: String, key: String) { store.scope.launch { edit(agent) { copy(briefs = if (key in briefs) briefs - key else briefs + key) } } }
  /** Ist er inzwischen zugeklappt, ändert sich nichts */
  private suspend fun edit(agent: String, over: String? = null, next: Unfolded.() -> Unfolded) = change(over) { k -> k.open[agent]?.let { k.copy(open = k.open + (agent to it.next())) } ?: k }
  /** Liest einen aufgeklappten Subagent, solange ihn jemand sieht: Arbeitet er, alle drei Sekunden, danach noch einmal. files: Stand der Assets; mit einem neuen nennt sein Verlauf vielleicht mehr Dateien. */
  suspend fun watch(agent: String, files: Int) {
    while (agent in running) { read(agent, null); delay(3_000) }
    if (open[agent].let { it != null && it.read != files }) read(agent, files)
  }
  private suspend fun read(agent: String, files: Int?) {
    val c = store.client ?: return
    tried { c.agentHistory(id, agent, null) }.onSuccess { h -> edit(agent) { val (list, joined) = threaded(turns.orEmpty(), h.turns); copy(turns = list, before = if (turns != null && joined) before else h.before, now = h.now, error = null, read = files) } }
      .onFailure { e -> edit(agent) { copy(error = (e as Fail).phrase(FETCH)) } }
  }
  /** Holt Früheres aus einem Subagent */
  fun earlier(agent: String) {
    val u = open[agent] ?: return; val from = u.before; if (u.older || from == 0uL) return
    val c = store.client ?: return
    store.scope.launch {
      edit(agent) { copy(older = true) }
      val got = tried { c.agentHistory(id, agent, from) }.onFailure { store.say((it as Fail).phrase(FETCH), true) }.getOrNull()
      edit(agent, olderKey(agent)) { if (got == null || before != from) copy(older = false) else copy(turns = prepend(turns.orEmpty(), got.turns), before = got.before, older = false) }
    }
  }

  fun sent(text: String) { val now = System.currentTimeMillis(); pending = pending + Sent(Turn(Author.YOU, text.trim(), now, 0u, 0u), turns.lastOrNull { it.by == Author.YOU && it.at > 0 }?.at ?: (now - 60_000)) }
  /** Verloren ging nichts, sonst hätte der Kern es zurückgebracht. Im Verlauf steht es trotzdem nicht: Ein Befehl wie „/compact“ kommt dort nie als Nachricht von dir an. */
  fun settled() { pending = emptyList() }
  fun failed(text: String) { pending = pending.filter { it.turn.text != text.trim() } }
}

/** Text ohne alles, was unterwegs verrutschen kann */
fun solid(s: String) = s.filterNot { it.isWhitespace() || it.isISOControl() }

/** Unterwegs in den Verlauf. after: Zeit deiner Nachricht davor, nach der Uhr des PCs. Die des Handys kann vorgehen, dann stünde die neue doppelt da. */
data class Sent(val turn: Turn, val after: Long) {
  /** Stand am PC schon etwas in der Eingabe, kam beides zusammen an. Zeilenenden und Leerraum setzt Claude manchmal anders. */
  fun arrived(turns: List<Turn>) = turns.any { it.by == Author.YOU && it.at > after && solid(turn.text) in solid(it.text) }
}

/**
 * Hängt das frisch geholte Ende an das, was schon da ist. Eine Nachricht erkennt man an Zeit und Absender: Ihr Text kann noch gewachsen sein.
 * Manchen Zeilen fehlt die Zeit (0), dort entscheidet der Text.
 * Ohne Überlappung (lange weg gewesen) zählt nur das Neue, sonst fehlte dazwischen etwas, ohne dass man es sähe.
 */
fun join(old: List<Turn>, new: List<Turn>): Pair<List<Turn>, Boolean> {
  val first = new.firstOrNull() ?: return old to true
  val i = old.indexOfFirst { it.at == first.at && it.by == first.by && (first.at != 0L || it.text == first.text) }
  return if (i < 0) new to false else (old.subList(0, i) + new) to true
}

private fun sameBrief(a: List<Turn>, b: List<Turn>): Boolean { val x = a.firstOrNull(); val y = b.firstOrNull(); return x != null && y != null && x.by == Author.YOU && y.by == Author.YOU && x.at == y.at && x.text == y.text }
/** Wie `join`, für einen Subagent: Sein Auftrag steht vor jedem Abschnitt und taugt darum nicht als gemeinsame Stelle */
fun threaded(old: List<Turn>, new: List<Turn>): Pair<List<Turn>, Boolean> {
  if (!sameBrief(old, new)) return join(old, new)
  val (list, joined) = join(old.drop(1), new.drop(1)); return (new.take(1) + list) to joined
}
/** Früheres davor, für einen Subagent: Auch dort steht sein Auftrag am Anfang, einmal genügt */
fun prepend(old: List<Turn>, more: List<Turn>): List<Turn> = more + (if (sameBrief(old, more)) old.drop(1) else old)

/** Ein aufgeklappter Subagent mit dem, was zuletzt von ihm gelesen ist. turns: null = noch nichts. older: Früheres ist unterwegs. briefs: aufgeklappte Aufträge. read: Mit diesem Stand der Assets ist er fertig gelesen, siehe `watch` */
data class Unfolded(val turns: List<Turn>? = null, val before: ULong = 0uL, val now: Meanwhile? = null, val older: Boolean = false, val error: Phrase? = null, val briefs: Set<String> = emptySet(), val read: Int? = null)
/** Woraus die Zeilen entstehen. open: die aufgeklappten Subagents nach Kennung */
data class Known(val turns: List<Turn>, val now: Meanwhile? = null, val open: Map<String, Unfolded> = emptyMap())

/** Eine Zeile im Verlauf. Jede hat einen Schlüssel, der bleibt, wenn davor oder danach etwas dazukommt. */
sealed interface Line {
  val key: String
  /** In wie vielen Subagents sie steht */
  val depth: Int
  /** Eine Nachricht von dir. hidden: Bilder dabei, die hier niemand zeigen kann */
  data class You(override val key: String, val turn: Turn, val hidden: Int) : Line { override val depth: Int get() = 0 }
  /** Der Kopf einer Antwort. agent: Name des Subagents, von dem sie ist, leer = er hat keinen */
  data class Lead(override val key: String, val turn: Turn, override val depth: Int, val agent: String?) : Line
  /** Ein Block aus einer Antwort */
  data class Piece(override val key: String, val block: Block, val turn: Turn, override val depth: Int) : Line
  /** Dateien zu der Nachricht darüber, soweit der Stand sie kennt, in ihrer Reihenfolge */
  data class Files(override val key: String, val files: List<Asset>, override val depth: Int) : Line
  /** Der Kopf eines Subagents. Darunter steht, solange er offen ist, sein Verlauf. */
  data class Agent(override val key: String, val run: AgentRun, val open: Boolean, override val depth: Int) : Line
  /** Womit Claude ihn beauftragt hat: oft lang, und selten das, was man sucht. Darum für sich zugeklappt. */
  data class Brief(override val key: String, val agent: String, val open: Boolean, override val depth: Int) : Line
  data class Task(override val key: String, val text: String, override val depth: Int) : Line
  /** Hier geht es zu Früherem aus einem Subagent */
  data class Older(override val key: String, val agent: String, val busy: Boolean, override val depth: Int) : Line
  /** Ein Subagent arbeitet noch */
  data class Works(override val key: String, val tools: UInt, override val depth: Int) : Line
  /** Von einem Subagent steht noch nichts da, oder es gibt nichts */
  data class Blank(override val key: String, val loaded: Boolean, val error: Phrase?, override val depth: Int) : Line
}
private fun olderKey(agent: String) = "a/$agent/o"

/** Beides das Neueste zuerst. doing: siehe `HistoryOf`. within: je Zeile die aufgeklappten Subagents, zu denen sie gehört, der äußerste zuerst. running: welche davon arbeiten */
class Laid(val lines: List<Line>, val doing: List<Line>, val within: Map<String, List<String>>, val running: Set<String>)
/** `parsed` merkt sich Zerlegtes, damit eine neue Nachricht nicht alles noch einmal liest. */
fun lay(k: Known, parsed: MutableMap<String, List<Block>> = HashMap(), asset: (String) -> Asset? = { null }): Laid {
  val x = Laying(k.open, parsed, asset); x.turns(k.turns); val lines = x.taken(); k.now?.let { x.agents(it.agents) }
  return Laid(lines, x.taken(), x.within, x.running)
}
private class Laying(private val open: Map<String, Unfolded>, private val parsed: MutableMap<String, List<Block>>, private val asset: (String) -> Asset?) {
  val within = HashMap<String, List<String>>(); val running = HashSet<String>()
  private val out = ArrayList<Line>(); private val used = HashSet<String>()
  fun taken(): List<Line> { val l = out.asReversed().toList(); out.clear(); return l }
  /** Zwei Nachrichten können dieselbe Zeit haben, und doppelte Schlüssel verträgt die Liste nicht */
  private fun free(key: String): String { var x = key; while (!used.add(x)) x += "+"; return x }
  private fun add(l: Line, path: List<String>) { out += l; if (path.isNotEmpty()) within[l.key] = path }

  /** path: die Subagents, in denen das steht, der äußerste zuerst; name: wie der innerste heißt */
  fun turns(list: List<Turn>, path: List<String> = emptyList(), name: String? = null) {
    val n = path.size; val agent = path.lastOrNull(); val at = if (agent == null) "" else "a/$agent/"
    for (x in list) {
      val you = x.by == Author.YOU; val key = free("$at${x.at}${if (you) "y" else "c"}"); val files = x.assets.mapNotNull(asset)
      if (you && agent != null) { val wide = key in open[agent]?.briefs.orEmpty(); add(Line.Brief(key, agent, wide, n), path); if (wide) add(Line.Task(free("$key/t"), x.text, n), path) }
      else if (you) add(Line.You(key, x, (x.images.toInt() - files.count { it.kind == AssetKind.IMAGE }).coerceAtLeast(0)), path)
      else {
        val blocks = synchronized(parsed) { parsed.getOrPut("$key ${x.text.length} ${x.text.hashCode()}") { Markdown.parse(x.text) } }
        add(Line.Lead(key, x, n, name), path); agents(x.agents, path); blocks.forEachIndexed { i, b -> add(Line.Piece(free("$key/$i"), b, x, n), path) }
      }
      if (files.isNotEmpty()) add(Line.Files(free("$key/f"), files, n), path)
    }
  }
  /** Der Schlüssel hängt nur an der Kennung, damit die Zeile dieselbe bleibt, wenn aus dem, was gerade geschieht, eine Antwort wird */
  fun agents(list: List<AgentRun>, path: List<String> = emptyList()) {
    for (a in list) {
      // Nennte einer sich selbst, ginge es darunter ohne Ende weiter
      val u = open[a.id]?.takeIf { a.id !in path }; val inside = path + a.id
      add(Line.Agent(free("a/${a.id}"), a, u != null, path.size), if (u != null) inside else path); if (u != null) thread(a, u, inside)
    }
  }
  private fun thread(a: AgentRun, u: Unfolded, path: List<String>) {
    val at = "a/${a.id}/"; val n = path.size; val list = u.turns.orEmpty(); val runs = a.status == AgentStatus.RUNNING; if (runs) running += a.id
    if (list.isEmpty() && !(runs && u.turns != null)) add(Line.Blank(free("$at-"), u.turns != null, u.error, n), path)
    // Der Auftrag steht vor jedem Abschnitt, also gehört Früheres dahinter
    val first = if (list.firstOrNull()?.by == Author.YOU) 1 else 0
    turns(list.take(first), path, a.title); if (u.before > 0uL) add(Line.Older(free(olderKey(a.id)), a.id, u.older, n), path); turns(list.drop(first), path, a.title)
    if (runs && u.turns != null) add(Line.Works(free("${at}w"), u.now?.tools ?: 0u, n), path)
    u.now?.let { agents(it.agents, path) }
  }
}

/** Wohin ein Treffer führt. lead: der Kopf der Antwort; word: der Block darin mit dem ersten gesuchten Wort. Beides Stellen in den Zeilen, das Neueste zuerst. */
class Goal(val lead: Int, val word: Int?, val turn: Turn, val terms: List<String>)
/** Fehlt die Antwort, ist die Stelle weg. Haben zwei dieselbe Zeit, gilt die, in der es steht. Zwischen Kopf und Text stehen ihre Subagents, vielleicht aufgeklappt; gesucht wurde in ihnen nicht. */
fun goalIn(lines: List<Line>, at: Long, q: String): Goal? = lines.indices.filter { i -> lines[i].let { it is Line.Lead && it.depth == 0 && it.turn.at == at } }.map { lead ->
  val blocks = (lead - 1 downTo 0).takeWhile { i -> lines[i].let { it.depth > 0 || it is Line.Agent || it is Line.Piece } }.mapNotNull { i -> (lines[i] as? Line.Piece)?.takeIf { it.depth == 0 }?.let { i to Markdown.textOf(it.block) } }; val terms = terms(q, blocks.map { it.second })
  Goal(lead, blocks.firstOrNull { marks(it.second, terms).isNotEmpty() }?.first, (lines[lead] as Line.Lead).turn, terms)
}.let { all -> all.firstOrNull { it.word != null } ?: all.firstOrNull() }

class Histories(private val store: Store) {
  private val all = object : LinkedHashMap<String, HistoryOf>(8, .75f, true) { override fun removeEldestEntry(e: Map.Entry<String, HistoryOf>) = size > 8 }
  operator fun get(id: String, until: Long? = null): HistoryOf = all.getOrPut(if (until == null) id else "$id $until") { HistoryOf(store, id, until?.toULong()) }
  fun clear() = all.clear()
}
