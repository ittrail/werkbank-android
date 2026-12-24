package at.ittrail.werkbank.terminal.view

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import androidx.test.platform.app.InstrumentationRegistry
import at.ittrail.werkbank.terminal.TerminalLook
import java.io.File
import kotlin.math.abs
import kotlin.math.max
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Gezeichnet in eine Bitmap: Kästchen ohne Lücken, jedes Zeichen in seinen Zellen, und das Gesamtbild wie aufgenommen */
class PictureTest {
    private val e = "\u001b"
    private val context = InstrumentationRegistry.getInstrumentation()

    private class Cells(b: Bench, val picture: Bitmap) {
        val m = Metrics(android.util.TypedValue.applyDimension(android.util.TypedValue.COMPLEX_UNIT_SP, SIZE, b.view.resources.displayMetrics))
        val pad = (6 * b.view.resources.displayMetrics.density + 0.5f).toInt()
        val ground = picture.getPixel(picture.width - 1, picture.height - 1)
        /** Wie weit ein Punkt vom Grund entfernt ist */
        fun ink(x: Int, y: Int): Int { val p = picture.getPixel(x, y); return max(abs(Color.red(p) - Color.red(ground)), max(abs(Color.green(p) - Color.green(ground)), abs(Color.blue(p) - Color.blue(ground)))) }
        /** Oberkante einer Zeile. Passt alles auf den Schirm, beginnt es oben. */
        fun top(row: Int) = row * m.cellH
        fun left(col: Int) = pad + col * m.cellW
    }
    private fun draw(text: String, density: Float? = null): Cells { val b = Bench(density = density, size = SIZE); b.show("$e[?25l$text"); return Cells(b, b.picture()) }

    /** Eine Linie über mehrere Zellen hat an keiner Stelle ein Loch */
    @Test fun linesHaveNoGaps() {
        for (density in listOf(1f, 1.5f, 2f, 2.625f, 3f, 3.5f, 4f)) {
            val c = draw("┌────┬────┐\r\n│    │    │\r\n│    │    │\r\n├────┼────┤\r\n└────┴────┘", density)
            for (row in listOf(0, 3, 4)) for (x in c.left(0) + c.m.cellW / 2 until c.left(10) + c.m.cellW / 2)
                assertTrue("Dichte $density, Zeile $row, Punkt $x", (0 until c.m.cellH).any { c.ink(x, c.top(row) + it) > 100 })
            for (col in listOf(0, 5, 10)) for (y in c.top(0) + c.m.cellH / 2 until c.top(4) + c.m.cellH / 2)
                assertTrue("Dichte $density, Spalte $col, Punkt $y", (0 until c.m.cellW).any { c.ink(c.left(col) + it, y) > 100 })
        }
    }
    @Test fun blocksFillTheirCells() {
        val c = draw("████\r\n████")
        for (y in c.top(0) until c.top(2)) for (x in c.left(0) until c.left(4)) assertTrue("$x,$y", c.ink(x, y) > 150)
    }
    /** Was Claude Code und gängige Werkzeuge ausgeben: sichtbar, in der eigenen Zelle, in der Textfarbe statt als buntes Emoji */
    @Test fun symbolsStayInTheirCells() {
        val signs = "✳✢✶✻✽⏺⎿⏵⏸◐◓◑◒☐☒☑✔✓✗✘❯❮→←↑↓●○★☆…⚠⚙✎♦►◆■□▪•·∙※⌘⏎⇧⚑☰⟳↻⧉ⓘ".codePoints().toArray()
        val c = draw(signs.toList().chunked(20).joinToString("\r\n") { row -> row.joinToString(" ") { "$e[38;2;0;200;0m" + String(Character.toChars(it)) + "$e[0m" } })
        for ((i, code) in signs.withIndex()) {
            val row = i / 20
            val col = i % 20 * 2
            var seen = 0
            var beside = 0
            val name = "U+%04X %s".format(code, String(Character.toChars(code)))
            for (y in c.top(row) until c.top(row + 1)) {
                for (x in c.left(col) until c.left(col + 1)) if (c.ink(x, y) > 90) {
                    seen++
                    val p = c.picture.getPixel(x, y)
                    assertTrue("$name ist bunt", Color.green(p) > Color.red(p) + 20 && Color.green(p) > Color.blue(p) + 20)
                }
                if (col > 0) for (x in c.left(col - 1) + c.m.cellW / 4 until c.left(col)) if (c.ink(x, y) > 90) beside++
                for (x in c.left(col + 1) until c.left(col + 2) - c.m.cellW / 4) if (c.ink(x, y) > 90) beside++
            }
            assertTrue("$name ist nicht zu sehen", seen >= 2)
            assertTrue("$name ragt $beside Punkte hinaus", beside <= c.m.cellH / 3)
        }
    }
    @Test fun wideCharactersUseTwoCells() {
        val c = draw("日|✅|한|🚠|Ａ|🎉|")
        for (i in 0 until 6) {
            // Der Strich danach steht genau dort, wo die Breite zwei ihn hinstellt
            val bar = c.left(i * 3 + 2)
            assertTrue("Strich $i", (0 until c.m.cellW).any { x -> (0 until c.m.cellH).count { c.ink(bar + x, c.top(0) + it) > 90 } > c.m.cellH / 2 })
            assertTrue("Zeichen $i", (0 until 2 * c.m.cellW).count { x -> (0 until c.m.cellH).any { c.ink(c.left(i * 3) + x, c.top(0) + it) > 60 } } > c.m.cellW)
        }
    }
    @Test fun coloursOfThePalette() {
        val c = draw("$e[48;2;18;52;86m    $e[0m$e[41m    $e[0m$e[48;5;46m    $e[0m")
        val y = c.top(0) + c.m.cellH / 2
        assertEquals(Color.rgb(18, 52, 86), c.picture.getPixel(c.left(1), y))
        assertEquals(Color.rgb(0xF0, 0x80, 0x70), c.picture.getPixel(c.left(5), y))
        assertEquals(Color.rgb(0, 255, 0), c.picture.getPixel(c.left(9), y))
        assertEquals(Color.rgb(0x14, 0x1B, 0x17), c.ground)
    }

    /**
     * Vergleich mit aufgenommenen Bildern in `assets/bilder`. Neu aufnehmen: `-e aufnehmen ja`, die Bilder liegen danach im Ordner
     * `files/bilder` der Test-App. Kleine Unterschiede in der Kantenglättung zählen nicht.
     */
    @Test fun sameAsRecorded() {
        val record = InstrumentationRegistry.getArguments().getString("aufnehmen") != null
        for ((name, text) in SCENES) for (night in listOf(false, true)) {
            if (night && name != "claude") continue
            val b = Bench(width = 1080, height = 1300, size = SIZE, density = 2.625f, look = if (night) TerminalLook.night() else TerminalLook.day())
            b.show(text)
            val now = b.picture()
            val file = name + (if (night) "-nacht" else "") + ".png"
            if (record) { File(context.targetContext.filesDir, "bilder").apply { mkdirs() }.resolve(file).outputStream().use { now.compress(Bitmap.CompressFormat.PNG, 100, it) }; continue }
            val then = context.context.assets.open("bilder/$file").use(BitmapFactory::decodeStream)
            assertEquals(then.width, now.width); assertEquals(then.height, now.height)
            var off = 0
            for (y in 0 until now.height) for (x in 0 until now.width) {
                val p = now.getPixel(x, y); val q = then.getPixel(x, y)
                if (abs(Color.red(p) - Color.red(q)) + abs(Color.green(p) - Color.green(q)) + abs(Color.blue(p) - Color.blue(q)) > 120) off++
            }
            assertTrue("$file: $off Punkte anders", off < now.width * now.height / 2000)
        }
    }

    private companion object {
        const val SIZE = 13f
        const val E = "\u001b"
        val SCENES = mapOf(
            "claude" to "$E[38;2;78;186;101m⏺$E[0m $E[1mUpdate$E[0m(server/alarm/group.ts)\r\n  ⎿  Added $E[1m3$E[0m lines, removed $E[1m1$E[0m line\r\n" +
                "      $E[38;2;153;153;153m42$E[0m $E[48;2;122;41;54m-   return rows.sort(byTime);$E[0m\r\n      $E[38;2;153;153;153m42$E[0m $E[48;2;34;92;43m+   return group(rows, r => r.tower);$E[0m\r\n\r\n" +
                "  ┌────────┬───────────────────┐\r\n  │ Stütze │ Störung           │\r\n  ├────────┼───────────────────┤\r\n  │ 4      │ Wind über 60 km/h │\r\n  └────────┴───────────────────┘\r\n\r\n" +
                "$E[38;2;215;119;87m✻ Denke nach…$E[0m $E[2m(12s · ↑ 1.4k tokens)$E[0m\r\n$E[2m${"─".repeat(40)}$E[0m\r\n❯ $E[7m $E[27m\r\n$E[2m${"─".repeat(40)}$E[0m\r\n  $E[38;2;175;135;255m⏵⏵ accept edits on$E[0m$E[?25l",
            "linien" to "$E[?25l┌─┬─┐ ╔═╦═╗ ┏━┳━┓ ╭─┬─╮ ╒═╤═╕ ╓─╥─╖\r\n│ │ │ ║ ║ ║ ┃ ┃ ┃ │ │ │ │ │ │ ║ ║ ║\r\n├─┼─┤ ╠═╬═╣ ┣━╋━┫ ├─┼─┤ ╞═╪═╡ ╟─╫─╢\r\n└─┴─┘ ╚═╩═╝ ┗━┻━┛ ╰─┴─╯ ╘═╧═╛ ╙─╨─╜\r\n" +
                "┄┄┄ ┅┅┅ ┈┈┈ ╌╌╌ ╱╲╳ ┝┿┥ ┠╂┨ ╼╾ ╽╿\r\n▁▂▃▄▅▆▇█ ▏▎▍▌▋▊▉█ ░▒▓█ ▀▄▌▐ ▖▗▘▝▙▛▜▟▚▞\r\n⠋⠙⠹⠸⠼⠴⠦⠧⠇⠏⣿⣀⡇⢸ \uE0B0\uE0B1 \uE0B2\uE0B3",
            "schrift" to "$E[?25l$E[1mfett$E[0m $E[3mkursiv$E[0m $E[1;3mbeides$E[0m $E[2mblass$E[0m $E[7mumgekehrt$E[0m $E[9mgestrichen$E[0m\r\n$E[4mein$E[0m $E[21mdoppelt$E[0m $E[4:3;58;2;240;128;112mWelle$E[0m $E[4:4mPunkte$E[0m $E[4:5mStriche$E[0m $E[53mdarüber$E[0m\r\n" +
                "!= => -> === <= www ffi 0O 1lI\r\nÄÖÜß ŁŠČ e\u0301a\u0308 ΑΒΓ Ж\r\n$E[31mrot $E[1mfett$E[0m $E[34mblau$E[0m $E[38;2;40;50;45mdunkel auf dunkel$E[0m $E[48;2;230;230;230m$E[38;2;250;250;250mhell auf hell$E[0m",
        )
    }
}
