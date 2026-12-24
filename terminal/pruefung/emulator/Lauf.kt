package at.ittrail.werkbank.terminal.emu

import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.system.exitProcess

/**
 * Prüflauf für den Emulator: nimmt Fälle (Aufbau in format.mjs) und schreibt auf, was danach in jeder Zelle steht, in derselben Form wie ref.mjs.
 *   Lauf summen <Datei.fall …>   je Datei eine Datei .kt mit einer Prüfsumme je Bild
 *   Lauf rede                    Fälle über stdin, Bilder über stdout, zum Einkreisen
 */
internal object Lauf {
    private val ANSI = intArrayOf(0x1E2722, 0xF08070, 0x8CCB9B, 0xE9C46A, 0x7FB2E5, 0xC9A0DC, 0x7CCBC4, 0xDCE3DA, 0x7E8C83, 0xFF9F90, 0xA9E0B5, 0xFFDE8A, 0xA5CCF3, 0xDEBDEB, 0xA0E2DC, 0xFFFFFF)
    private fun Palette.desk() = theme(ANSI, 0xDCE3DA, 0x141B17, 0xFFD02B)
    private val BASE = Palette().apply { desk() }

    fun run(b: ByteBuffer): List<String> {
        b.order(ByteOrder.LITTLE_ENDIAN)
        val cols = b.getShort(0).toInt() and 0xFFFF; val rows = b.getShort(2).toInt() and 0xFFFF; val scrollback = b.getInt(4); val conpty = b.get(8).toInt() == 1
        val replies = StringBuilder(); var title = ""
        val out = ArrayList<String>()
        try {
            val emu = Emulator(cols, rows, scrollback, conpty, object : Host {
                override fun reply(text: String) { replies.append(text) }
                override fun title(text: String) { title = text }
                override fun frame() {}
            })
            emu.palette.desk()
            var i = 12
            while (i < b.limit()) {
                when (b.get(i).toInt()) {
                    2 -> out.add(dump(emu, replies, title))
                    1 -> emu.resize(b.getShort(i + 1).toInt() and 0xFFFF, b.getShort(i + 3).toInt() and 0xFFFF)
                    else -> { val n = b.getInt(i + 1); val part = ByteArray(n); for (k in 0 until n) part[k] = b.get(i + 5 + k); emu.feed(part); i += n }
                }
                i += 5
            }
            out.add(dump(emu, replies, title))
            Reads.all(emu)
        } catch (e: Throwable) {
            val at = e.stackTrace.firstOrNull { it.className.contains("terminal.emu") && !it.className.contains("Lauf") }
            out.add("ABSTURZ ${e.javaClass.simpleName} ${e.message} bei ${at?.fileName}:${at?.lineNumber}")
        }
        return out
    }

    /** Ob die Schreibmarke blinkt, ist getrennt geprüft: Dafür hat xterm.js zwei Schalter, der Emulator einen */
    private val BLINK = Regex("\u001b\\[\\?12;\\d\\\$y|\u001bP1\\\$r\\d q\u001b\\\\")
    private fun bit(v: Boolean) = if (v) 1 else 0
    private fun hex(v: Int) = Integer.toHexString(v)
    private fun cut(s: String, n: Int): String = if (s.codePointCount(0, s.length) <= n) s else s.substring(0, s.offsetByCodePoints(0, n))

    private fun dump(e: Emulator, replies: CharSequence, title: String): String {
        val s = StringBuilder(4096); val b = e.screen
        val alt = if (e.onAlternate) b else e.hidden; val normal = if (e.onAlternate) e.hidden else b
        s.append("groesse ${e.cols}x${e.rows} marke ${b.x},${b.y} alt ${bit(e.onAlternate)}\n")
        val mouse = when (e.mouse) { Mouse.NONE -> "NONE"; Mouse.X10 -> "X10"; Mouse.PRESS -> "VT200"; Mouse.DRAG -> "DRAG"; Mouse.ANY -> "ANY" }
        s.append("schalter versteckt${bit(e.cursorHidden)} app${bit(e.applicationCursor)} block${bit(e.applicationKeypad)} klammer${bit(e.bracketedPaste)} fokus${bit(e.sendFocus)} sync${bit(e.synchronized)} maus $mouse ${e.mouseCoding} form ${e.cursorShape.name.lowercase()}\n")
        s.append("titel ${json(cut(title, 200))}\nfarben"); for (i in 0..258) if (e.palette[i] != BASE[i]) s.append(" $i=${hex(e.palette[i])}")
        s.append("\nantworten ${json(BLINK.replace(replies, ""))}\n")
        for ((name, buf) in listOf("normal" to normal, "alt" to alt)) {
            s.append("$name ${buf.lines.size} ab ${buf.base} bereich ${buf.top}-${buf.bottom}\n")
            for (y in 0 until buf.lines.size) { val l = buf.lines.getOrNull(y); if (l == null) s.append("FEHLT") else line(s, l, e.cols); s.append('\n') }
        }
        return s.toString()
    }
    /** Farbe der Unterstreichung: keine, eine aus der Tabelle (nur die Nummer zählt) oder 24 Bit */
    private fun shade(c: Int): Int = if (c and Color.MODE == 0 || c == 0x3FFFFFF) 0 else if (c and Color.MODE == Color.RGB) c else c and (Color.MODE or Color.INDEX)
    private fun line(s: StringBuilder, l: Line, cols: Int) {
        val from = s.length
        s.append(if (l.wrapped) '>' else '|')
        var last = "0,0"
        for (x in 0 until cols) {
            val e = l.ext(x)
            val attr = hex(l.fg(x)) + "," + hex(l.bg(x) and Bg.EXTENDED.inv()) + (if (e.underline != 0) ",${e.underline}:${hex(shade(e.color))}" else "") + (e.link?.let { "," + cut(it.uri, 60) } ?: "")
            if (attr != last) { s.append('{').append(attr).append('}'); last = attr }
            val w = l.width(x)
            if (w == 0 && !l.hasContent(x)) continue
            s.append(cut(l.text(x), 20).ifEmpty { "␣" })
            if (w != 1) s.append('^').append(w)
        }
        var n = s.length
        while (n > from && s[n - 1] == '␣') n--
        s.setLength(n)
    }
    /** Wie JSON.stringify */
    private fun json(s: CharSequence): String = buildString {
        append('"')
        for ((i, c) in s.withIndex()) when {
            c == '"' || c == '\\' -> append('\\').append(c)
            c == '\n' -> append("\\n"); c == '\r' -> append("\\r"); c == '\t' -> append("\\t"); c == '\b' -> append("\\b"); c == '\u000c' -> append("\\f")
            c.code < 32 || (c.isSurrogate() && !(c.isHighSurrogate() && i + 1 < s.length && s[i + 1].isLowSurrogate()) && !(c.isLowSurrogate() && i > 0 && s[i - 1].isHighSurrogate())) -> append("\\u%04x".format(c.code))
            else -> append(c)
        }
        append('"')
    }

    private fun sum(s: String): String = MessageDigest.getInstance("MD5").digest(s.toByteArray()).take(8).joinToString("") { "%02x".format(it) }

    @JvmStatic fun main(args: Array<String>) {
        if (args[0] == "rede") {
            val input = DataInputStream(System.`in`.buffered()); val output = DataOutputStream(System.out.buffered())
            while (true) {
                val len = runCatching { Integer.reverseBytes(input.readInt()) }.getOrElse { return }
                val b = ByteArray(len).also(input::readFully)
                val text = run(ByteBuffer.wrap(b)).joinToString("\u0001").toByteArray()
                output.writeInt(Integer.reverseBytes(text.size)); output.write(text); output.flush()
            }
        }
        val now = java.util.concurrent.ConcurrentHashMap<Thread, Pair<String, Long>>()
        Thread { while (true) { Thread.sleep(1000); for ((t, v) in now) if (System.currentTimeMillis() - v.second > 20_000) { println("HAENGT ${v.first} ${t.stackTrace.take(6)}"); now[t] = v.first to System.currentTimeMillis() } } }.apply { isDaemon = true; start() }
        val pool = Executors.newFixedThreadPool(System.getProperty("faeden", "16").toInt())
        for (name in args.drop(1)) pool.execute {
            val all = ByteBuffer.wrap(File(name).readBytes()).order(ByteOrder.LITTLE_ENDIAN)
            val out = StringBuilder(); var i = 0; var k = 0
            while (i < all.limit()) {
                val n = all.getInt(i); val b = all.slice(i + 4, n)
                now[Thread.currentThread()] = "$name #$k" to System.currentTimeMillis()
                out.append(run(b).joinToString(" ") { if (it.startsWith("ABSTURZ")) it.replace(' ', '_') else sum(it) }).append('\n')
                i += 4 + n; k++
            }
            now.remove(Thread.currentThread())
            File(name.removeSuffix(".fall") + ".kt").writeText(out.toString())
        }
        pool.shutdown(); pool.awaitTermination(10, TimeUnit.HOURS); exitProcess(0)
    }
}

/** Liest so, wie Ansicht, Auswahl, Suche und Vorlesen es tun. Hier zählt nur, dass nichts abstürzt oder hängt. */
internal object Reads {
    fun all(e: Emulator) {
        for (s in listOf(e.screen, e.hidden)) {
            if (s.lines.size == 0) continue
            val first = s.lines.trimmed; val last = first + s.lines.size - 1
            s.freeBelow()
            for (line in setOf(first, first + s.base, first + s.base + s.y, last)) {
                Text.line(s, line)
                for (col in setOf(0, 1, s.cols / 2, s.cols - 1)) { val at = Spot(line, col); Text.word(s, at)?.let { Text.copy(s, it) }; Text.link(s, at)?.let { Text.copy(s, it.range) } }
            }
            Text.copy(s, Range(Spot(first, 0), Spot(last, s.cols)))
            for (q in listOf("a", "日", "e\u0301", " ")) { val hits = ArrayList<Range>(); var n = first; var turns = 0; while (n <= last && hits.size < 500) { n = Text.find(s, q, n, 400, 500, hits); check(++turns < 10_000) { "Suche dreht sich" } }; for (h in hits) Text.copy(s, h) }
        }
    }
}
