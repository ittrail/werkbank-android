package at.ittrail.werkbank.terminal.emu

import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock

/**
 * Hält den Emulator und füttert ihn abseits des Hauptthreads, der Reihe nach und in kleinen Stücken. Wer zeichnet oder liest, nimmt
 * [lock] und wartet damit nie länger als auf ein Stück.
 */
internal class Engine(scrollback: Int, conpty: Boolean, private val out: Events, private val mayWait: () -> Boolean = { true }, private val now: () -> Long = { System.nanoTime() / 1_000_000 }) {
    /** Kommt auf dem Arbeiter, nicht auf dem Hauptthread */
    interface Events {
        fun reply(text: String)
        fun title(text: String)
        /** Es gibt etwas zu zeichnen */
        fun changed()
    }
    private object Reset
    private object Resume
    private object Live
    private class Resize(val cols: Int, val rows: Int)

    /** Fair, damit der Zeichner auch im größten Schwall an die Reihe kommt */
    val lock = ReentrantLock(true)
    private val painted = lock.newCondition()
    private var paintedAt = 0L
    /** Der Zeichner wollte ein Bild und fand ein halbes vor */
    private var frameWanted = false
    /** Zählt fertige Bilder (DEC 2026) */
    var frames = 0
        private set
    /** Zählt Stücke der Ausgabe */
    var outputs = 0
        private set
    var outputAt = 0L
        private set

    /** Seit [reset] oder [resume] kommt Vergangenes, bis [caughtUp]. Was darin gefragt wird, ist längst beantwortet, und zu sehen ist es erst, wenn alles da ist. */
    @Volatile var catchingUp = false
        private set

    val emu: Emulator = Emulator(80, 24, scrollback, conpty, object : Host {
        // Beim Nachholen landete die Antwort sonst als Text in der Eingabe
        override fun reply(text: String) { if (!catchingUp) out.reply(text) }
        override fun title(text: String) = out.title(text)
        override fun frame() {
            frames++
            if (!frameWanted || now() - paintedAt < FRAME_GAP) return
            out.changed()
            painted.await(FRAME_WAIT, TimeUnit.MILLISECONDS)
            frameWanted = false
        }
    })

    private val gate = ReentrantLock()
    private val room = gate.newCondition()
    private val todo = ArrayDeque<Any>()
    private var waiting = 0L
    private var running = false
    private var closed = false

    /** Nimmt [bytes] an sich. Ist zu viel im Rückstand, wartet der Aufrufer, damit nicht der Speicher vollläuft, sondern der PC langsamer schickt. */
    fun data(bytes: ByteArray) {
        if (bytes.isEmpty()) return
        gate.withLock {
            if (mayWait()) while (waiting > MAX_WAITING && !closed) room.await()
            waiting += bytes.size
            put(bytes)
        }
    }
    fun reset() = gate.withLock {
        // Was davor kam und noch niemand gesehen hat, wäre gleich wieder weg
        todo.removeAll { it is ByteArray }
        waiting = 0; room.signalAll()
        put(Reset)
    }
    fun resume() = gate.withLock { put(Resume) }
    fun caughtUp() = gate.withLock { put(Live) }
    fun resize(cols: Int, rows: Int) = gate.withLock { put(Resize(cols, rows)) }
    /** Läuft auf dem Arbeiter, sobald alles davor verarbeitet ist */
    fun then(run: () -> Unit) = gate.withLock { put(run) }
    fun close() = gate.withLock { closed = true; todo.clear(); waiting = 0; room.signalAll() }

    private fun put(what: Any) {
        if (closed) return
        todo.addLast(what)
        if (!running) { running = true; pool.execute(::work) }
    }

    private fun work() {
        val until = now() + TURN
        while (now() < until) {
            val next = gate.withLock {
                todo.removeFirstOrNull().also { if (it == null) running = false else if (it is ByteArray) { waiting -= it.size; room.signalAll() } }
            } ?: return
            @Suppress("UNCHECKED_CAST")
            when (next) {
                is ByteArray -> feed(next)
                is Resize -> { lock.withLock { emu.resize(next.cols, next.rows) }; out.changed() }
                Reset -> { lock.withLock { catchingUp = true; frameWanted = false; emu.reset() }; out.changed() }
                Resume -> lock.withLock { catchingUp = true; frameWanted = false }
                Live -> { lock.withLock { catchingUp = false }; out.changed() }
                else -> (next as () -> Unit)()
            }
        }
        // Andere Terminals sind auch dran
        pool.execute(::work)
    }

    private fun feed(bytes: ByteArray) {
        var i = 0
        while (i < bytes.size) {
            if (gate.withLock { closed }) return
            val n = minOf(SLICE, bytes.size - i)
            lock.withLock {
                // Der Verlauf kommt bei jedem Öffnen wieder. Eine Folge, über die der Emulator stolpert, beendete die App sonst jedes Mal von neuem.
                try { emu.feed(bytes, i, i + n) } catch (_: RuntimeException) { emu.recover() }
                outputs++; outputAt = now()
            }
            i += n
            out.changed()
        }
    }

    /** Unter [lock] aufzurufen, nachdem gezeichnet wurde */
    fun painted() { paintedAt = now(); if (frameWanted) { frameWanted = false; painted.signalAll() } }
    /** Unter [lock] aufzurufen, wenn das Bild gerade halb fertig ist: Am Ende des nächsten wartet der Arbeiter kurz auf den Zeichner. */
    fun wantFrame() { frameWanted = true }

    private companion object {
        const val SLICE = 4096
        const val MAX_WAITING = 4L shl 20
        const val TURN = 20L
        const val FRAME_GAP = 50L
        const val FRAME_WAIT = 20L

        private val count = AtomicInteger()
        val pool: ExecutorService = Executors.newFixedThreadPool(2) { r -> Thread(r, "terminal-${count.incrementAndGet()}").apply { isDaemon = true; priority = Thread.NORM_PRIORITY - 1 } }
    }
}
