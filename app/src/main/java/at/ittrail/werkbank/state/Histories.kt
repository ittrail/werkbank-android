package at.ittrail.werkbank.state

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import at.ittrail.werkbank.kern.Author
import at.ittrail.werkbank.kern.Client
import at.ittrail.werkbank.kern.History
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
  private val parsed = HashMap<String, List<Block>>()
  private var job: Job? = null
  private var again = false

  /** Das Neueste und das Ältere kommen unabhängig voneinander. Der Reihe nach, sonst ginge verloren, was der andere inzwischen dazulegte. */
  private val order = Mutex()
  private suspend fun change(next: (List<Turn>) -> List<Turn>) = order.withLock { val list = next(turns); val l = withContext(Dispatchers.Default) { lines(list, parsed) }; turns = list; lines = l }

  /** Holt das Ende neu und hängt es an das schon Geladene */
  fun refresh() {
    if (until != null && (loaded || job?.isActive == true)) return
    if (job?.isActive == true) { again = true; return }
    val c = store.client ?: return
    job = store.scope.launch {
      tried { page(c) }.onSuccess { h ->
        change { old -> val (list, joined) = join(old, h.turns); if (!joined || !loaded) before = h.before; list }
        loaded = true; error = null; pending = pending.filterNot { it.arrived(turns) }
      }.onFailure { error = (it as at.ittrail.werkbank.kern.Fail).phrase(FETCH) }
      if (again) { again = false; job = null; refresh() }
    }
  }
  /** Gleich nach einem Neustart kennt ein PC seine Verläufe noch nicht. Fragte die App nur einmal, hieße es zu Unrecht, die Stelle sei weg. */
  private suspend fun page(c: Client): History { var h = c.history(id, until); var left = if (until == null) 0 else 5; while (h.turns.isEmpty() && left-- > 0) { delay(1_000); h = c.history(id, until) }; return h }
  fun more() {
    if (older || before == 0uL) return
    val c = store.client ?: return; older = true; val from = before
    store.scope.launch {
      tried { c.history(id, from) }.onSuccess { h -> change { now -> if (before != from) now else { before = h.before; h.turns + now } } }.onFailure { store.say((it as at.ittrail.werkbank.kern.Fail).phrase(FETCH), true) }
      older = false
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

/** Eine Zeile im Verlauf: eine Nachricht von dir, der Kopf einer Antwort oder ein Block daraus */
sealed interface Line {
  val key: String
  data class You(override val key: String, val turn: Turn) : Line
  data class Lead(override val key: String, val turn: Turn) : Line
  data class Piece(override val key: String, val block: Block, val turn: Turn) : Line
}
/** Das Neueste zuerst. `parsed` merkt sich Zerlegtes, damit eine neue Nachricht nicht alles noch einmal liest. */
fun lines(turns: List<Turn>, parsed: MutableMap<String, List<Block>> = HashMap()): List<Line> {
  val out = ArrayList<Line>(); val used = HashSet<String>()
  for (x in turns) {
    var key = "${x.at}${if (x.by == Author.YOU) "y" else "c"}"; while (!used.add(key)) key += "+"
    if (x.by == Author.YOU) { out += Line.You(key, x); continue }
    val blocks = synchronized(parsed) { parsed.getOrPut("$key ${x.text.length} ${x.text.hashCode()}") { Markdown.parse(x.text) } }
    out += Line.Lead(key, x); blocks.forEachIndexed { i, b -> out += Line.Piece("$key/$i", b, x) }
  }
  return out.asReversed().toList()
}

/** Wohin ein Treffer führt. lead: der Kopf der Antwort; word: der Block darin mit dem ersten gesuchten Wort. Beides Stellen in den Zeilen, das Neueste zuerst. */
class Goal(val lead: Int, val word: Int?, val turn: Turn, val terms: List<String>)
/** Fehlt die Antwort, ist die Stelle weg. Haben zwei dieselbe Zeit, gilt die, in der es steht. */
fun goalIn(lines: List<Line>, at: Long, q: String): Goal? = lines.indices.filter { i -> lines[i].let { it is Line.Lead && it.turn.at == at } }.map { lead ->
  val blocks = (lead - 1 downTo 0).takeWhile { lines[it] is Line.Piece }.map { it to Markdown.textOf((lines[it] as Line.Piece).block) }; val terms = terms(q, blocks.map { it.second })
  Goal(lead, blocks.firstOrNull { marks(it.second, terms).isNotEmpty() }?.first, (lines[lead] as Line.Lead).turn, terms)
}.let { all -> all.firstOrNull { it.word != null } ?: all.firstOrNull() }

class Histories(private val store: Store) {
  private val all = object : LinkedHashMap<String, HistoryOf>(8, .75f, true) { override fun removeEldestEntry(e: Map.Entry<String, HistoryOf>) = size > 8 }
  operator fun get(id: String, until: Long? = null): HistoryOf = all.getOrPut(if (until == null) id else "$id $until") { HistoryOf(store, id, until?.toULong()) }
  fun clear() = all.clear()
}
