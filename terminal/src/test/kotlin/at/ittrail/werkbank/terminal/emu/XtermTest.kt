package at.ittrail.werkbank.terminal.emu

import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.File
import java.util.zip.GZIPInputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Dieselben Bytes wie durch xterm.js, danach muss jede Zelle gleich sein. Erzeugt von pruefung/xterm.mjs. */
class XtermTest {
    private fun unpacked(f: File): ByteArray = GZIPInputStream(f.inputStream()).use { it.readBytes() }

    private fun files(): List<File> {
        val extra = System.getProperty("stroeme").orEmpty()
        val dir = if (extra.isEmpty()) File(javaClass.getResource("/stroeme")!!.toURI()) else File(extra)
        return dir.listFiles { f -> f.name.endsWith(".strom.gz") }!!.sorted()
    }

    @Test fun sameCellsAsXterm() {
        val all = files()
        assertTrue("keine Ströme gefunden", all.isNotEmpty())
        val wrong = all.filter { f ->
            val want = unpacked(File(f.path.replace(".strom.", ".soll."))).decodeToString().lines()
            val have = runCatching { show(f, Int.MAX_VALUE) }.getOrElse { listOf(it.stackTraceToString().lines().take(6).joinToString(" | ")) }
            val at = want.indices.firstOrNull { want[it] != have.getOrNull(it) }
            if (at != null) println("${f.name}, Zeile $at\n  soll ${want[at]}\n  ist  ${have.getOrNull(at)}${before(f, want.subList(0, at + 1).count { it.startsWith("groesse") } / 2)}")
            at != null
        }
        println("${all.size - wrong.size} von ${all.size} Strömen gleich")
        assertEquals("abweichend: ${wrong.take(20).map { it.name }}", 0, wrong.size)
    }

    /**
     * Wo die Leitung die Bytes trennt, darf nichts ändern: auch mitten in Zeichen und Folgen. Ausgenommen sind abgeschalteter Umbruch mit
     * breiten Zeichen am Rand und Beizeichen gleich nach einem Größenwechsel: Dort hängt es schon in xterm.js davon ab, und gleich zu sein wiegt mehr.
     */
    @Test fun splittingChangesNothing() {
        for (f in files().filterNot { it.name.startsWith("zufall") && unpacked(it).decodeToString().contains("\u001b[?7l") }.take(60)) for (size in intArrayOf(1, 3, 7)) {
            val fixed = f.name.startsWith("zufall")
            val whole = show(f, Int.MAX_VALUE, fixed)
            val parts = show(f, size, fixed)
            for (i in whole.indices) assertEquals("${f.name}, Stücke zu $size, Zeile $i", whole[i], parts.getOrNull(i))
        }
    }

    /** Die Schritte unmittelbar vor dem Bild Nummer [look], das ab 0 zählt */
    private fun before(file: File, look: Int): String {
        val steps = ArrayList<String>()
        var seen = 0
        DataInputStream(unpacked(file).inputStream()).use { s ->
            while (seen <= look) {
                val kind = s.read()
                if (kind < 0) break
                val body = ByteArray(s.readInt()).also(s::readFully)
                when (kind) {
                    2 -> seen++
                    1 -> steps.add("Größe " + body.map { it.toInt() and 255 })
                    else -> steps.add(json(body.decodeToString()).take(90))
                }
            }
        }
        return steps.takeLast(4).joinToString("") { "\n  nach $it" }
    }

    private fun show(file: File, chunk: Int, fixed: Boolean = false): List<String> {
        val replies = StringBuilder()
        var title = ""
        val emu = Emulator(80, 24, 1000, file.name.contains("-windows"), object : Host {
            override fun reply(text: String) { replies.append(text) }
            override fun title(text: String) { title = text }
            override fun frame() {}
        })
        val out = ArrayList<String>()
        fun look() {
            for (b in listOf(emu.screen, emu.hidden)) {
                out += listOf("groesse ${emu.cols} ${emu.rows}", "marke ${b.x} ${b.y}", "verlauf ${b.base} von ${b.lines.size}", "antworten ${json(replies)}", "titel ${json(title)}")
                for (i in 0 until b.lines.size) out.add(line(b.lines[i], emu.cols))
            }
        }
        DataInputStream(unpacked(file).inputStream()).use { s ->
            while (true) {
                val kind = s.read()
                if (kind < 0) break
                val body = ByteArray(s.readInt()).also(s::readFully)
                if (kind == 2) look()
                else if (kind == 1) { if (!fixed) emu.resize(body[0].toInt() and 255 shl 8 or (body[1].toInt() and 255), body[2].toInt() and 255 shl 8 or (body[3].toInt() and 255)) }
                else { var i = 0; while (i < body.size) { val n = minOf(chunk, body.size - i); emu.feed(body, i, i + n); i += n } }
            }
        }
        look()
        return out + ""
    }

    private fun line(l: Line, cols: Int): String {
        val s = StringBuilder(if (l.wrapped) ">" else "|")
        var last = ""
        for (x in 0 until cols) {
            val e = l.ext(x)
            val attr = Integer.toHexString(l.fg(x)) + "," + Integer.toHexString(l.bg(x) and Bg.EXTENDED.inv()) + (if (e.underline != 0) ",${e.underline}:${Integer.toHexString(e.color)}" else "") + (e.link?.let { ",${it.uri}" } ?: "")
            if (attr != last) { s.append('{').append(attr).append('}'); last = attr }
            val w = l.width(x)
            if (w == 0 && !l.hasContent(x)) continue
            s.append(l.text(x).take(60).ifEmpty { "·" })
            if (w != 1) s.append('^').append(w)
        }
        return s.toString().trimEnd('·')
    }

    private fun json(s: CharSequence): String = ByteArrayOutputStream().also { o ->
        o.write('"'.code)
        for (c in s) when {
            c == '"' || c == '\\' -> { o.write('\\'.code); o.write(c.code) }
            c.code < 32 -> o.write(when (c) { '\n' -> "\\n"; '\r' -> "\\r"; '\t' -> "\\t"; '\b' -> "\\b"; else -> "\\u%04x".format(c.code) }.toByteArray())
            else -> o.write(c.toString().toByteArray())
        }
        o.write('"'.code)
    }.toString("UTF-8")
}
