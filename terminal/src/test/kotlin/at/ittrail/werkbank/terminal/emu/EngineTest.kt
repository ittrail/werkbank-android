package at.ittrail.werkbank.terminal.emu

import java.util.Collections
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
import kotlin.concurrent.withLock
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EngineTest {
    private class Out : Engine.Events {
        val replies: MutableList<String> = Collections.synchronizedList(ArrayList())
        @Volatile var changes = 0
        var onChange = {}
        override fun reply(text: String) { replies.add(text) }
        override fun title(text: String) {}
        override fun changed() { changes++; onChange() }
    }
    private fun Engine.settle() { val done = CountDownLatch(1); then { done.countDown() }; assertTrue("hängt", done.await(30, TimeUnit.SECONDS)) }
    private fun Engine.row(y: Int) = lock.withLock { emu.screen.line(y).toText() }

    @Test fun keepsTheOrder() {
        val e = Engine(100, true, Out())
        e.resize(10, 5); e.data("0123456789ab".encodeToByteArray()); e.resize(20, 5); e.data("cd".encodeToByteArray())
        e.settle()
        // Beim Schreiben war es zehn breit, also ist umbrochen; die Zeile der Schreibmarke bleibt beim Breiterwerden, wie sie ist
        assertEquals("0123456789", e.row(0)); assertEquals("abcd", e.row(1))
    }
    @Test fun resetDropsWhatNobodySaw() {
        val e = Engine(100, true, Out())
        e.data("alt\r\nalt".encodeToByteArray()); e.reset(); e.data("neu".encodeToByteArray())
        e.settle()
        assertEquals("neu", e.row(0)); assertEquals("", e.row(1))
    }
    /** Fragen aus dem bisherigen Inhalt sind längst beantwortet */
    @Test fun answersOnlyWhenLive() {
        val out = Out()
        val e = Engine(100, true, out)
        val ask = { text: String -> e.data("$text\u001b[6n".encodeToByteArray()); e.settle() }
        e.reset(); ask("bisher"); ask("mehr")
        assertEquals(emptyList<String>(), out.replies)
        e.caughtUp(); ask("")
        assertEquals(listOf("\u001b[1;11R"), out.replies)
        // Nach einem Abriss bleibt der Schirm, und das Verpasste ist wieder Vergangenes
        e.resume(); ask("fehlte"); assertEquals(1, out.replies.size); assertTrue(e.catchingUp)
        e.caughtUp(); ask(""); assertEquals("\u001b[1;17R", out.replies.last()); assertEquals("bishermehrfehlte", e.row(0))
    }
    /** Wer nicht nachkommt, bremst den, der liefert, aber nie den Hauptthread */
    @Test fun slowReaderHoldsBackTheSender() {
        val e = Engine(100, true, Out())
        val big = ByteArray(1 shl 20) { 'x'.code.toByte() }
        val sent = CountDownLatch(1)
        e.lock.lock()
        val sender = thread { repeat(12) { e.data(big) }; sent.countDown() }
        assertFalse("müsste warten", sent.await(300, TimeUnit.MILLISECONDS))
        e.lock.unlock()
        assertTrue(sent.await(30, TimeUnit.SECONDS))
        sender.join(); e.settle()

        val main = Engine(100, true, Out(), mayWait = { false })
        main.lock.lock()
        repeat(12) { main.data(big) }
        main.lock.unlock()
        main.settle()
    }
    @Test fun closingFreesTheSender() {
        val e = Engine(100, true, Out())
        e.lock.lock()
        val sender = thread { repeat(12) { e.data(ByteArray(1 shl 20)) } }
        Thread.sleep(50); e.close(); e.lock.unlock()
        sender.join(5000)
        assertFalse(sender.isAlive)
    }
    /** Mitten im Schwall bekommt der Zeichner fertige Bilder zu sehen, nicht nur halbe */
    @Test fun painterGetsWholeFrames() {
        val out = Out()
        val e = Engine(1000, true, out)
        var whole = 0
        var half = 0
        val running = CountDownLatch(1)
        // Ein Zeichner wie die Ansicht: Findet er ein halbes Bild, sagt er Bescheid und versucht es wieder
        val painter = thread {
            while (running.count > 0) {
                e.lock.withLock { if (e.emu.synchronized) { half++; e.wantFrame() } else { whole++; e.painted() } }
                Thread.sleep(4)
            }
        }
        val body = "\u001b[?2026h" + "\u001b[H\u001b[2J" + "viel Text ".repeat(600) + "\u001b[?2026l"
        val bytes = body.repeat(6000).encodeToByteArray()
        val t = System.nanoTime()
        for (i in bytes.indices step 60_000) e.data(bytes.copyOfRange(i, minOf(bytes.size, i + 60_000)))
        e.settle()
        val took = (System.nanoTime() - t) / 1_000_000
        running.countDown(); painter.join()
        println("fertige Bilder $whole, halbe $half in $took ms")
        // Spätestens alle hundert Millisekunden eines, so schnell die Ausgabe auch läuft
        assertTrue("$whole fertige, $half halbe in $took ms", whole >= took / 100)
    }
    /** Fünf Megabyte am Stück, dabei wartet niemand lange auf die Sperre */
    @Test fun fiveMegabytes() {
        val out = Out()
        val e = Engine(12_000, true, out)
        val line = "\u001b[32m\u2713\u001b[0m test/alarm/group.test.ts \u001b[2m(12 tests)\u001b[0m ${"x".repeat(60)}\r\n".encodeToByteArray()
        val bytes = ByteArray(5 shl 20) { line[it % line.size] }
        var worst = 0L
        val stop = CountDownLatch(1)
        val reader = thread { while (stop.count > 0) { val t = System.nanoTime(); e.lock.withLock { }; worst = maxOf(worst, System.nanoTime() - t); Thread.sleep(3) } }
        val t = System.nanoTime()
        for (i in bytes.indices step 65_536) e.data(bytes.copyOfRange(i, minOf(bytes.size, i + 65_536)))
        e.settle()
        val took = (System.nanoTime() - t) / 1_000_000
        stop.countDown(); reader.join()
        println("5 MB in $took ms, längstes Warten auf die Sperre ${worst / 1000} µs")
        assertEquals(12_024, e.lock.withLock { e.emu.screen.lines.size })
        assertTrue("$took ms", took < 5000)
    }
}
