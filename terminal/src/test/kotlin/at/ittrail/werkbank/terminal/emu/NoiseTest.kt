package at.ittrail.werkbank.terminal.emu

import java.io.File
import java.util.zip.GZIPInputStream
import kotlin.concurrent.withLock
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Was ein Programm auch schickt, der Emulator hält es aus. Verglichen wird hier nichts, nur dass danach alles noch zu lesen ist. */
class NoiseTest {
    private val quiet = object : Host { override fun reply(text: String) {}; override fun title(text: String) {}; override fun frame() {} }

    /** Alles, was Zeichner, Suche und Vorlesen vom Bildschirm wollen */
    private fun look(e: Emulator) {
        val s = e.screen
        // Rechts darf sie überstehen: Ein Zeichen ohne Breite am Rand rückt sie wie in xterm.js weiter
        assertTrue("Schreibmarke bei ${s.x}, ${s.y} von ${e.cols}, ${e.rows}", s.x >= 0 && s.y in 0 until e.rows)
        for (y in 0 until e.rows) { val l = s.line(y); l.toText(); for (x in 0 until e.cols) { l.width(x); l.content(x); l.ext(x) } }
        val hits = ArrayList<Range>()
        Text.find(s, "a", s.lines.trimmed, 200, 50, hits)
        for (h in hits) Text.copy(s, h)
        val spot = Spot(s.lines.trimmed + s.base + s.y, minOf(s.x, e.cols - 1)); Text.word(s, spot); Text.link(s, spot)
    }
    private fun run(seed: Int, parts: Random.() -> ByteArray) {
        val r = Random(seed); val e = Emulator(80, 24, 200, r.nextBoolean(), quiet); val said = ArrayList<ByteArray>()
        try {
            repeat(60) {
                val b = r.parts(); said += b
                // Auch mitten in einer Folge darf das Stück enden
                val cut = r.nextInt(b.size + 1); e.feed(b, 0, cut); e.feed(b, cut, b.size)
                if (r.nextInt(12) == 0) e.resize(r.nextInt(1, 200), r.nextInt(1, 80))
                look(e)
            }
        } catch (x: Throwable) {
            throw AssertionError("Lauf $seed, zuletzt ${said.takeLast(2).joinToString { b -> b.decodeToString().map { if (it in ' '..'~') "$it" else "\\u%04x".format(it.code) }.joinToString("") }}", x)
        }
    }

    /** Fünf Werte und ein sechster hinter dem Doppelpunkt */
    @Test fun colourWithOneTooMany() {
        val e = Emulator(80, 24, 100, true, quiet)
        for (kind in intArrayOf(38, 48, 58)) for (s in listOf("$kind;2;1;2;3:4", "$kind;2;1;2;3:4:5:6", "$kind;2;1;2:3:4:5:6", "$kind;5;1:2:3:4:5", "$kind:2:1:2:3:4:5:6:7:8", "$kind;0;0;0;0;0:1")) e.feed("\u001b[${s}mx".encodeToByteArray())
        assertEquals("x".repeat(18), e.screen.line(0).toText())
    }
    /** 27 Bytes, die zusammen eine halbe Million Zeichen verlangen: In einem Stück von 4 KB stand die Oberfläche dafür sekundenlang */
    @Test fun repeatingEndsWithTheScreen() {
        for (what in listOf("e" + "\u0301".repeat(8), "日", "a")) {
            val e = Emulator(80, 24, 12_000, true, quiet); val one = "$what\u001b[65535b"; val all = one.repeat(4096 / one.encodeToByteArray().size).encodeToByteArray()
            val start = System.nanoTime(); e.feed(all); val ms = (System.nanoTime() - start) / 1_000_000
            assertTrue("$what: $ms ms", ms < 1000)
            e.feed("\r\nweiter".encodeToByteArray()); assertEquals("weiter", e.screen.line(e.screen.y).toText().trimEnd())
        }
    }
    @Test fun unknownCursorStyleChangesNothing() {
        val e = Emulator(80, 24, 100, true, quiet); e.feed("\u001b[3 q\u001b[7 q".encodeToByteArray()); assertEquals(CursorShape.UNDERLINE, e.cursorShape)
    }
    /** Folgen, wie es sie gibt, aber mit beliebigen Werten, Trennern und Enden */
    @Test fun sequences() {
        val ends = "@ABCDEFGHIJKLMPSTXZ`abcdefghijklmnpqrstuvwxyz{|}~"; val seps = ";;;;:"; val marks = listOf("", "", "", "?", ">", "!", " ", "$", "\"", "'", "=")
        for (seed in 0 until 3000) run(seed) {
            fun number() = when (nextInt(8)) { 0 -> ""; 1 -> "${nextInt()}".trimStart('-'); 2 -> "99999999999"; 3 -> "0"; 4 -> listOf("38", "48", "58", "2", "5", "4", "1049", "2026", "1000", "1006", "7", "6", "69").random(this); else -> "${nextInt(120)}" }
            fun numbers() = buildString { repeat(nextInt(9)) { append(number()); append(seps.random(this@run)) }; append(number()) }
            when (nextInt(10)) {
                in 0..5 -> "\u001b[${marks.random(this)}${numbers()}${marks.random(this).let { if (it in setOf("?", ">", "=")) "" else it }}${ends.random(this)}"
                6 -> "\u001b]${number()};${listOf("?", "#fff", "rgb:1/2/3", "id=a;https://x.y/z", ";", "4;?", "300;#123456", "").random(this)}${listOf("\u0007", "\u001b\\", "", "\u0018").random(this)}"
                7 -> "\u001bP${marks.random(this)}${numbers()}${listOf("q", "\$qm", "\$qr", "+q").random(this)}${listOf("\u001b\\", "", "\u009c").random(this)}"
                8 -> "\u001b${"()*+-./#% ".random(this)}${"@ABCDEFGHKNRZ0123456789<=>".random(this)}\u001b${"78DEHMNOZc=>no|}~".random(this)}"
                else -> listOf("a漢🚠é\r\n", "👨‍👩‍👧\u0301", "\t\b\b\r\n\u000b\u000c", "x".repeat(200), "\u000e\u000fqq", "\ufe0f\u200d").random(this)
            }.encodeToByteArray()
        }
    }
    @Test fun anyBytes() { for (seed in 0 until 1500) run(seed) { ByteArray(nextInt(1, 160)) { if (nextInt(3) == 0) "\u001b[]P;:0123456789mhlrqHJK?".random(this).code.toByte() else nextInt().toByte() } } }
    /** Echte Mitschnitte, in denen einzelne Bytes fehlen oder anders sind: So sieht es aus, wenn der Anfang des Verlaufs abgeschnitten ist */
    @Test fun damagedRecordings() {
        val all = File(javaClass.getResource("/stroeme")!!.toURI()).listFiles { f -> f.name.endsWith(".strom.gz") }!!.sorted().map { f -> GZIPInputStream(f.inputStream()).use { it.readBytes() } }
        assertTrue(all.isNotEmpty())
        for (seed in 0 until 400) run(seed) { val b = all.random(this); val from = nextInt(b.size); b.copyOfRange(from, minOf(b.size, from + nextInt(1, 3000))).also { x -> repeat(nextInt(6)) { x[nextInt(x.size)] = nextInt().toByte() } } }
    }
}
