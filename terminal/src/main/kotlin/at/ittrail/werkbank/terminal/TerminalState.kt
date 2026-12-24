package at.ittrail.werkbank.terminal

import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.Choreographer
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import at.ittrail.werkbank.terminal.emu.Cell
import at.ittrail.werkbank.terminal.emu.Engine
import at.ittrail.werkbank.terminal.emu.Key
import at.ittrail.werkbank.terminal.emu.Keys
import at.ittrail.werkbank.terminal.emu.Paste
import at.ittrail.werkbank.terminal.emu.Question
import at.ittrail.werkbank.terminal.emu.Range
import at.ittrail.werkbank.terminal.emu.Text
import at.ittrail.werkbank.terminal.view.TerminalView
import kotlin.concurrent.withLock
import kotlin.coroutines.resume
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine

/**
 * @param scrollback Zeilen Verlauf, so viele wie am Desktop
 * @param conpty Das Terminal läuft unter Windows. Dort zeichnet ConPTY nach einem Größenwechsel den Schirm selbst neu.
 */
data class TerminalOptions(val scrollback: Int = 12_000, val conpty: Boolean = true)

/**
 * Ein Terminal: Bildschirm, Verlauf und was hinausgeht. Lebt unabhängig davon, ob es gerade zu sehen ist.
 *
 * [reset], [resumed], [data], [size], [caughtUp], [away] und [ended] dürfen von jedem Thread kommen und wirken in der Reihenfolge, in der sie gerufen werden. Alles
 * andere gehört auf den Hauptthread.
 */
@Stable
class TerminalState(internal val port: TerminalPort, options: TerminalOptions = TerminalOptions()) : AutoCloseable {
    /** Es steht mehr da als ein leerer Schirm */
    var hasContent by mutableStateOf(false)
        private set
    /** Ein anderes Gerät bestimmt gerade die Größe. Welches, sagt der PC nicht: Es kann er selbst sein oder ein weiteres Handy. */
    var sizedElsewhere by mutableStateOf(false)
        private set
    /** Rückgabewert, wenn das Programm zu Ende ist */
    var endCode by mutableStateOf<Int?>(null)
        private set
    /** Titel, den das Programm gesetzt hat */
    var title by mutableStateOf("")
        private set
    /** Suchleiste offen. Die App darf sie von außen öffnen, etwa aus ihrem Menü. */
    var searching by mutableStateOf(false)

    /** Eingefügtes, das erst ein Mensch freigeben muss: Das Programm führte [runs] Zeilen davon sofort aus. Zeigen muss es die App, dann [insertAsked] oder [dropAsked]. */
    class Asked internal constructor(val text: String, val runs: Int)
    var asked by mutableStateOf<Asked?>(null)
        private set
    /** Was kommt, solange noch offen ist, ob Eingefügtes gleich hinausdarf. Ein Enter überholte es sonst. */
    private var behind: ArrayList<() -> Unit>? = null

    /** Diese Antwort ist unterwegs. Bis das Bild danach hier steht, geht von Hand nichts hinaus: Die nächste Taste träfe sonst eine Frage, die noch niemand gesehen hat. */
    var answering by mutableStateOf<String?>(null)
        private set
    /** [answering] dauert so lange, dass ein Satz dazu nötig ist. Im schnellen Netz ist das neue Bild da, bevor er zu lesen wäre. */
    internal var slow by mutableStateOf(false)
        private set
    /** Getipptes ging nicht hinaus. Das steht da, bis wieder etwas hinausgeht, sonst merkt es nur, wer in die Eingabezeile schaut. */
    internal var refused by mutableStateOf(false)
        private set
    /** Freier Platz unter dem Geschriebenen. So weit darf ein Hinweis über dem Terminal liegen, ohne etwas zu verdecken. */
    internal var blank by mutableIntStateOf(0)
    /** Was jetzt kommt, ist der Rest von Verworfenem. Ein halber Auftrag kann etwas anderes heißen als der ganze, darum verfällt er mit, bis der Mensch innehält. */
    private var rest = false
    /** Verworfen sind Worte. Ein Enter oder eine Ziffer gehörte noch dazu und beantwortete allein die nächste Frage. */
    private var wordless = false
    private val quiet = Pause { rest = false }
    private val over = Pause { wordless = false }
    /** Läuft ab, wenn so lange nichts kam. Hing die App inzwischen, zählt es nicht: Was derweil getippt wurde, stellt Android erst danach zu. */
    private inner class Pause(private val done: () -> Unit) : Runnable {
        var ms = 0L
            private set
        private var due = 0L
        fun start(ms: Long) { this.ms = ms; due = SystemClock.uptimeMillis() + ms; main.removeCallbacks(this); main.postDelayed(this, ms) }
        override fun run() { if (SystemClock.uptimeMillis() - due > LATE) start(ms) else { ms = 0; done() } }
    }
    /** Was dasteht, ist der Stand am PC. Nach einem Abriss ist es das erst wieder mit [caughtUp]. */
    internal var current by mutableStateOf(false)
        private set
    /** Das Programm hat eine Frage offen: Ziffern, Enter, Esc und ⇧Tab beantworten sie */
    internal var awaiting = false
        set(value) { if (field != value) { field = value; if (value) appeared(true) else weigh() } }
    /** In der Frage steht schon freier Text. Bis zum nächsten Enter gehören Ziffern dazu, sonst käme „Nimm 10 Stück“ nicht durch. */
    private var prose = false
    /** Der Mensch hat in dieser Frage schon etwas geschickt, und sei es ein Pfeil. Was sich danach in der Auswahl ändert, kommt von ihm. */
    private var moved = false
    /**
     * Eine Antwort zählt: Frage offen, Stand vom PC, keine Antwort unterwegs, und die Frage steht seit [READING] unverändert da. Wer ungeduldig zweimal tippt, gäbe
     * sonst die nächste frei, sobald sie zwischen seinen Tipps erscheint. Was vorher kommt, verfällt.
     */
    var ready by mutableStateOf(false)
        private set
    /** Die offene Frage stand lange genug da */
    private var read = false
    private var reading: Job? = null
    /** Zählt, wie oft eine Frage neu erschien */
    private var appearances = 0
    private var question: Question? = null
    /** Wann die Zeit zuletzt ganz von vorn begann, wann sich der Text danach zuletzt änderte und wie oft. Ein Zähler in der Frage gäbe die Tasten sonst nie frei. */
    private var begun = 0L
    private var stirred = 0L
    private var stirs = 0
    // Sofort, nicht erst beim nächsten Durchlauf: Eine Antwort bleibt so an ihrem Platz hinter dem, was davor getippt wurde
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val main = Handler(Looper.getMainLooper())
    @Volatile internal var view: TerminalView? = null
    @Volatile internal var readOnly = false
        set(value) {
            if (field == value) return
            field = value
            // Was während eines Abrisses getippt wurde, kam nie an, und was davor stand, kann sich am PC geändert haben. Rücktaste und Autokorrektur löschten sonst dort Fremdes.
            view?.typing?.forget()
            if (!value) refit()
        }
    /** Wie [sizedElsewhere], aber sofort gültig */
    @Volatile private var foreign = false
    /** Dieses Gerät bestimmt die Größe. Das bleibt so, während die Verbindung weg ist und niemand tippen kann. */
    @Volatile private var own = false
    private var wish: Pair<Int, Int>? = null
    @Volatile private var filled = false

    internal val engine = Engine(options.scrollback, options.conpty, object : Engine.Events {
        override fun reply(text: String) { if (!foreign && !readOnly) post { port.write(text.encodeToByteArray()) } }
        override fun title(text: String) = post { title = text }
        override fun changed() { if (!filled) lookForContent(); if (!past) view?.outputChanged() }
    }, mayWait = { Looper.myLooper() != Looper.getMainLooper() })

    private val past: Boolean get() = engine.catchingUp
    private fun post(run: () -> Unit) { main.post(run) }

    /** Neuer Anfang: Bildschirm und Verlauf leeren. Danach kommt der bisherige Inhalt noch einmal, bis [caughtUp]. */
    fun reset() {
        filled = false; anew = true
        engine.reset()
        engine.then { post { gone(); hasContent = false; endCode = null; refit() } }
    }

    /** Eine Frage steht neu am Schirm, oder er ist nach einer Pause wieder zu sehen. Die Zeit zum Lesen beginnt, wenn das Bild wirklich dort ist. */
    private fun appeared(anew: Boolean) { begin(); await(READING, anew) }
    private fun begin() { begun = SystemClock.uptimeMillis(); stirred = begun; stirs = 0 }
    private fun await(ms: Long, anew: Boolean) {
        read = false; weigh(); reading?.cancel()
        if (!awaiting) return
        appearances++
        // Eine andere Frage: Angefangener Text gehörte zur vorigen, und wer oben im Verlauf liest, hätte sonst Tasten zu einer, die er nicht sieht
        if (anew) { prose = false; moved = false; post { view?.toEnd() } }
        reading = scope.launch { suspendCancellableCoroutine { go -> drawn { go.resume(Unit) } }; delay(ms); read = true; weigh() }
    }
    /**
     * Nur der Text der Frage ist anders, die Antworten sind gleich. Das kann eine andere Frage sein, darum zählen die ersten Male voll. Ändert er sich immer weiter, läuft darin
     * etwas mit: Dann ist nach [ENOUGH_TIME] Schluss mit dem Warten, und danach stört es weder die Tasten noch den Menschen.
     */
    private fun stirred() {
        val now = SystemClock.uptimeMillis(); val calm = now - stirred > CALM; stirred = now
        if (calm) return appeared(true)
        if (++stirs < 3) return await(READING, true)
        val left = begun + ENOUGH_TIME - now
        if (left > 0) await(minOf(READING, left), false)
    }
    private fun weigh() { ready = read && awaiting && current && answering == null }
    /** Dieses Bild ist gezeichnet. Halb aufgebaute ohne Auswahl sagen nichts über die Frage. */
    internal fun painted(now: Question?) {
        val old = question
        question = now ?: return
        if (!awaiting || now == old) return
        val same = now.text == old?.text
        // Eigener Text landet in einer der Antworten, und Tab ändert sie. Zählte das als neue Frage, verfiele das Enter am Ende. Ist auch der Text darüber anders, darf es nur diese eine sein.
        val mine = moved && old != null && (same || now.choices.size == old.choices.size && now.choices.indices.count { now.choices[it] != old.choices[it] } < 2)
        if (now.choices != old?.choices && !mine) appeared(true) else if (!same) stirred()
    }
    /** Die Ansicht ist wieder zu sehen: Was dasteht, kann neu sein */
    internal fun visible() = appeared(false)

    @Volatile private var anew = false
    /** Es geht dort weiter, wo es stand: Der Schirm bleibt, bis [caughtUp] folgt nur das Verpasste. */
    fun resumed() {
        anew = false
        engine.resume()
        engine.then { post { gone(); refit() } }
    }
    /** Alles Nachgereichte ist da. Ab hier geschieht es gerade, und erst jetzt ist es zu sehen, nach einem neuen Anfang am Ende. */
    fun caughtUp() {
        val all = anew
        engine.caughtUp()
        engine.then { post { current = true; if (all) view?.toEnd(); appeared(false) } }
    }
    /** Die Leitung ist weg. Was dasteht, bleibt stehen, gilt aber nicht mehr, bis [caughtUp] kommt. */
    fun away() = engine.then { post { gone() } }
    private fun gone() { current = false; weigh() }

    /** Ausgabe des Programms, beliebig zerteiltes UTF-8. Das Feld gehört danach dem Terminal. Bei großem Rückstand wartet der Aufruf, außer auf dem Hauptthread. */
    fun data(bytes: ByteArray) = engine.data(bytes)

    fun size(cols: Int, rows: Int, mine: Boolean) {
        own = mine
        // Die eigene Größe steht hier schon, die Antwort darauf könnte von einer älteren sein
        if (mine && !foreign && !readOnly && wish != null) return
        foreign = !mine
        engine.resize(cols, rows)
        engine.then { post { sizedElsewhere = !mine; if (mine) refit(); view?.sizeChanged() } }
    }

    fun ended(code: Int) { engine.caughtUp(); engine.then { post { endCode = code; view?.outputChanged() } } }

    /** Nimmt die Bildschirmtastatur weg, wenn hier niemand mehr tippen darf */
    fun hideKeyboard() { view?.hideKeyboard() }

    /** Fügt Text in die Eingabe des Programms ein, ohne ihn abzuschicken. Führte es Zeilen davon sofort aus, steht er stattdessen in [asked]. */
    fun insert(text: String) {
        val clean = Paste.clean(text)
        if (clean.isEmpty() || !open || held(clean)) return
        behind?.let { it.add { insert(text) }; return }
        view?.typing?.forget()
        // Ohne Umbruch läuft nirgends etwas los
        if ('\n' !in clean) return put(clean, false)
        val later = ArrayList<() -> Unit>().also { behind = it }
        scope.launch {
            val runs = port.runsAtOnce(clean); behind = null
            // Was der Mensch danach getippt hat, galt dem Eingefügten. Allein hinausgeschickt führte ein Enter etwas anderes aus.
            if (runs > 0) { view?.typing?.forget(); asked = Asked(clean, runs) } else { put(clean, false); later.forEach { it() } }
        }
    }
    /** Der Mensch hat es gesehen und will es trotzdem */
    fun insertAsked() { val x = asked ?: return; asked = null; put(x.text, true) }
    fun dropAsked() { asked = null }
    private fun put(clean: String, runs: Boolean) {
        if (!open || held(clean)) return
        val brackets = engine.lock.withLock { engine.emu.bracketedPaste }; val lines = clean.replace('\n', '\r')
        // Auch eine eingefügte „1“ beantwortet die Frage. Verfällt sie, steht dort auch kein angefangener Text.
        if (awaiting && (runs || counts(lines))) { if (ready) answer(if (brackets) "\u001b[200~$lines\u001b[201~" else lines) else drop(clean) }
        else { port.paste(clean); wentOut(clean); if (awaiting) { prose = true; moved = true } }
        view?.toEnd()
    }

    override fun close() { scope.cancel(); engine.close(); search = null }

    /** Nimmt gerade Eingaben an */
    internal val open: Boolean get() = !readOnly && endCode == null

    internal fun send(text: String) { type(text) }
    /** Wie [send]. `true`: Es steht danach in der Eingabe des Programms. Antworten und Verfallenes stehen dort nicht. */
    internal fun type(text: String): Boolean {
        if (text.isEmpty()) return true
        if (!open || held(text)) return false
        behind?.let { it.add { type(text) }; return true }
        view?.toEnd()
        if (awaiting && counts(text)) { if (ready) answer(text) else drop(text); return false }
        if (awaiting && text.any { it.isLetter() || it == ' ' } && text[0] != ESC) prose = true
        moved = awaiting
        port.write(text.encodeToByteArray()); wentOut(text)
        return true
    }
    /** Beantwortet dieser Text eine offene Frage? */
    private fun counts(text: String) = text == "\r" || text == "\n" || text == "$ESC" || text == BACK_TAB || !prose && text.any(Char::isDigit) && text[0] != ESC && text.none(Char::isLetter)
    /** Verfällt [text] jetzt? Das tut alles, solange eine Antwort unterwegs ist, und danach sein Rest. Aufgehoben wird es nicht, denn später träfe es genauso blind. */
    internal fun held(text: String): Boolean {
        val held = answering != null || !stops(text) && (rest || wordless && (text == "\r" || awaiting && counts(text)))
        if (held) drop(text)
        return held
    }
    /** Esc und Strg+C brechen ab. Sie gehören zu keinem Text und warten auf keinen. */
    private fun stops(text: String) = text == "$ESC" || text == CTRL_C
    private fun drop(text: String) {
        refused = true
        if (stops(text)) return
        val typed = text[0] != ESC
        // Wer wischt, diktiert oder einfügt, braucht von Stück zu Stück länger als von Taste zu Taste
        rest = true; quiet.start(maxOf(quiet.ms, if (typed && text.length > 1) PIECES else KEYS))
        if (typed && text.any { it.isLetter() || it == ' ' }) { wordless = true; over.start(PIECES) }
    }
    private fun wentOut(text: String) { refused = false; if (text[0] >= ' ' && text != "\u007f") wordless = false }
    /** Schickt eine Antwort und gibt die Tasten erst frei, wenn das Bild danach zu sehen war. */
    internal fun answer(text: String) {
        if (!open || !ready) return
        val before = appearances
        answering = text; refused = false; prose = false; moved = false; begin(); weigh()
        val say = scope.launch { delay(PATIENCE); slow = true }
        scope.launch {
            var taken = false
            try { taken = port.answer(text.encodeToByteArray()) }
            // Verarbeitet ist es, wenn die Reihe daran war, gezeichnet einen Bildwechsel später
            finally {
                engine.then { post { drawn {
                    say.cancel(); answering = null; slow = false
                    // Die nächste Frage kann genauso aussehen wie die beantwortete, etwa derselbe Befehl noch einmal. Dann fiel sie am Bild nicht auf.
                    // Und lief der Text schon vorher mit, sagt eine Änderung darin nichts. Ohne Quittung gilt das Bild nicht mehr: Vielleicht riss die Leitung, und hier weiß es noch niemand.
                    if (!taken) { gone(); port.refresh() } else if (before == appearances || stirs > 2) appeared(false) else weigh()
                } } }
            }
        }
    }
    private fun drawn(run: () -> Unit) = Choreographer.getInstance().run { postFrameCallback { postFrameCallback { run() } } }
    internal fun send(key: Key, shift: Boolean = false, alt: Boolean = false, ctrl: Boolean = false) =
        send(Keys.encode(key, shift, alt, ctrl, engine.lock.withLock { engine.emu.applicationCursor }))

    /** Größe, die in die Ansicht passt */
    internal fun fit(cols: Int, rows: Int) {
        wish = cols to rows
        refit()
    }
    internal val isForeign: Boolean get() = foreign || readOnly && !own
    /** Der Empfänger merkt sich, was er schon weiß. Nach einem neuen Anhängen weiß er es nicht mehr, darum wird immer gemeldet. */
    private fun refit() {
        val (cols, rows) = wish ?: return
        if (!isForeign) engine.resize(cols, rows)
        if (!readOnly) port.resize(cols, rows)
    }

    private fun lookForContent() {
        val much = engine.lock.withLock {
            val s = engine.emu.screen
            var n = 0
            if (s.base > 0) n = ENOUGH + 1
            else for (y in 0 until engine.emu.rows) { val row = s.line(y); for (x in 0 until row.trimmedLength()) { val c = row.content(x) and Cell.HAS_CONTENT; if (c != 0 && c != ' '.code) n++ }; if (n > ENOUGH) break }
            n > ENOUGH
        }
        if (much) { filled = true; post { hasContent = true } }
    }

    // Suche

    internal class Search(val query: String, val layout: Int) { val hits = ArrayList<Range>(); var at = -1; var done = false }
    /** Zählt, wenn sich an der Suche etwas ändert. Die Funde selbst sind zu viele, um sie einzeln zu beobachten. */
    internal var searchVersion by mutableIntStateOf(0)
        private set
    internal var search: Search? = null
        private set

    /** Sucht rückwärts vom Ende, denn meistens sucht man etwas, das gerade vorbeigekommen ist */
    internal fun find(query: String) {
        if (query.isEmpty()) { search = null; searchVersion++; view?.marksChanged(); return }
        val run = Search(query, engine.lock.withLock { engine.emu.layout })
        search = run; searchVersion++
        findMore(run, 0)
    }
    private fun findMore(run: Search, from: Long): Unit = engine.then {
        val found = ArrayList<Range>()
        var next = 0L
        val done = engine.lock.withLock {
            val s = engine.emu.screen
            next = Text.find(s, run.query, from, LINES_AT_ONCE, MAX_HITS, found)
            next >= s.lines.trimmed + s.lines.size
        }
        post {
            if (search !== run) return@post
            run.hits.addAll(found)
            if (done || run.hits.size >= MAX_HITS) { run.done = true; run.at = run.hits.size - 1; searchVersion++; run.hits.lastOrNull()?.let { view?.reveal(it) }; view?.marksChanged() } else findMore(run, next)
        }
    }
    internal fun step(back: Boolean) {
        val run = search ?: return
        if (!run.done) return
        // Seither kam Neues dazu, oder der Umbruch ist anders
        if (engine.lock.withLock { engine.emu.layout } != run.layout) { find(run.query); return }
        if (run.hits.isEmpty()) return
        run.at = (run.at + (if (back) -1 else 1) + run.hits.size) % run.hits.size
        searchVersion++
        view?.reveal(run.hits[run.at]); view?.marksChanged()
    }

    /** Was zuletzt dazukam, zum Ansagen */
    internal var spoken by mutableStateOf("")

    private companion object {
        const val ENOUGH = 24
        const val PATIENCE = 800L
        /** So lange kommt nichts mehr, wenn jemand aufgehört hat, zu tippen. Wer die Tasten einzeln sucht, braucht bis zu einer Sekunde je Zeichen. */
        const val KEYS = 1_500L
        /** Dasselbe für ganze Wörter */
        const val PIECES = 3_000L
        /** Kommt das Ende einer Pause so viel zu spät, hing die App */
        const val LATE = 300L
        const val READING = 600L
        /** Ein Text, der ständig mitläuft, hält die Tasten höchstens so lange auf */
        const val ENOUGH_TIME = 2_000L
        /** So lange muss der Text stillgestanden haben, damit eine Änderung wieder eine neue Frage ist */
        const val CALM = 5_000L
        const val ESC = '\u001b'
        const val BACK_TAB = "\u001b[Z"
        const val CTRL_C = "\u0003"
        const val LINES_AT_ONCE = 400
        const val MAX_HITS = 5000
    }
}
