package at.ittrail.werkbank.terminal.emu

import java.io.File

/** Zeit je Datei: im Ganzen und das längste Stück (so lange steht im schlimmsten Fall die Oberfläche), danach das Lesen */
internal object Tempo {
    private inline fun ms(f: () -> Unit): Double { val t = System.nanoTime(); f(); return (System.nanoTime() - t) / 1e6 }
    @JvmStatic fun main(args: Array<String>) {
        val slice = System.getProperty("stueck", "4096").toInt(); val cols = System.getProperty("cols", "120").toInt(); val rows = System.getProperty("rows", "50").toInt()
        for (warm in listOf(true, false)) for (f in args.map(::File)) {
            if (warm && !f.name.startsWith("a-") && !f.name.startsWith("b-")) continue
            val b = f.readBytes(); var most = 0.0; var replies = 0L
            val t = Emulator(cols, rows, 12000, true, object : Host { override fun reply(text: String) { replies += text.length }; override fun title(text: String) {}; override fun frame() {} })
            var i = 0; val all = ms { while (i < b.size) { val n = minOf(slice, b.size - i); most = maxOf(most, ms { t.feed(b, i, i + n) }); i += n } }
            if (warm) continue
            System.gc(); val mem = Runtime.getRuntime().run { totalMemory() - freeMemory() } shr 20
            val s = t.screen; val last = s.lines.trimmed + s.lines.size - 1
            val r = listOf("verweis" to ms { Text.link(s, Spot(last - 2, 5)) }, "wort" to ms { Text.word(s, Spot(last - 2, 5)) }, "zeile" to ms { Text.line(s, last - 2) }, "alles" to ms { Text.copy(s, Range(Spot(s.lines.trimmed, 0), Spot(last, t.cols))) },
                "suche" to run { var n = s.lines.trimmed; var worst = 0.0; val into = ArrayList<Range>(); while (n <= last && into.size < 20000) worst = maxOf(worst, ms { n = Text.find(s, "zzz", n, 400, 20000, into) }); worst }, "breiter" to ms { t.resize(cols + 1, rows) }, "schmal" to ms { t.resize(40, rows) })
            println("%-16s %6.0f ms, längstes Stück %7.1f ms, %4d MB, Antwort %d Zeichen, ".format(f.nameWithoutExtension, all, most, mem, replies) + r.joinToString { "${it.first} %.1f".format(it.second) })
        }
    }
}
