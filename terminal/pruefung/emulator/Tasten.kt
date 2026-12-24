package at.ittrail.werkbank.terminal.emu

/** Alle Tasten mit allen Zusatztasten und alle Mausmeldungen, in derselben Form wie tasten.mjs */
internal object Tasten {
    @JvmStatic fun main(args: Array<String>) {
        val out = StringBuilder()
        fun j(s: String?) = if (s == null) "null" else buildString { append('"'); for (c in s) when { c == '\b' -> append("\\b"); c == '\t' -> append("\\t"); c == '\r' -> append("\\r"); c == '"' || c == '\\' -> append('\\').append(c); c < ' ' -> append("\\u%04x".format(c.code)); else -> append(c) }; append('"') }
        for (k in Key.entries) for (m in 0 until 8) for (app in listOf(false, true)) out.append("$k $m $app ${j(Keys.encode(k, m and 1 != 0, m and 2 != 0, m and 4 != 0, app))}\n")
        for (mode in Mouse.entries) for (coding in MouseCoding.entries) for (b in listOf("LEFT", "MIDDLE", "RIGHT", "NONE", "WHEEL")) for (a in listOf("UP", "DOWN", "MOVE")) for (m in 0 until 8) for ((col, row) in listOf(0 to 0, 9 to 4, 90 to 10, 94 to 3, 99 to 29)) {
            if (b == "WHEEL" && a == "MOVE") continue
            val button = if (b == "WHEEL") (if (a == "UP") Button.WHEEL_UP else Button.WHEEL_DOWN) else Button.valueOf(b)
            val press = if (b == "WHEEL") Press.DOWN else Press.valueOf(a)
            val name = when (mode) { Mouse.PRESS -> "VT200"; else -> mode.name }
            out.append("maus $name $coding $b $a $m $col,$row ${j(MouseReport.encode(mode, coding, button, press, col, row, col * 8, row * 17, m and 1 != 0, m and 2 != 0, m and 4 != 0))}\n")
        }
        java.io.File(args[0]).writeText(out.toString())
    }
}
