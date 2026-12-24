package at.ittrail.werkbank.terminal.emu

/** Zeichensätze, die sich mit `ESC (` und Verwandten umschalten lassen: Linien und die alten Landessätze. Je zwei Zeichen: getippt, gezeigt. */
internal object Charsets {
    /** `null` heißt gewöhnliches ASCII */
    fun of(flag: Int): CharArray? = when (flag.toChar()) {
        '0' -> set0
        '4' -> set1
        '5', 'C' -> set2
        '6', 'E' -> set3
        '7', 'H' -> set4
        'A' -> set5
        'R' -> set6
        'Q' -> set7
        'K' -> set8
        'Y' -> set9
        'Z' -> set10
        '=' -> set11
        else -> null
    }

    private val set0 by lazy { table("`\u25C6a\u2592b\u2409c\u240Cd\u240De\u240Af\u00B0g\u00B1h\u2424i\u240Bj\u2518k\u2510l\u250Cm\u2514n\u253Co\u23BAp\u23BBq\u2500r\u23BCs\u23BDt\u251Cu\u2524v\u2534w\u252Cx\u2502y\u2264z\u2265{\u03C0|\u2260}\u00A3~\u00B7") }
    private val set1 by lazy { table("#\u00A3@\u00BE[i\\\u00BD]|{\u00A8|f}\u00BC~\u00B4") }
    private val set2 by lazy { table("[\u00C4\\\u00D6]\u00C5^\u00DC`\u00E9{\u00E4|\u00F6}\u00E5~\u00FC") }
    private val set3 by lazy { table("@\u00C4[\u00C6\\\u00D8]\u00C5^\u00DC`\u00E4{\u00E6|\u00F8}\u00E5~\u00FC") }
    private val set4 by lazy { table("@\u00C9[\u00C4\\\u00D6]\u00C5^\u00DC`\u00E9{\u00E4|\u00F6}\u00E5~\u00FC") }
    private val set5 by lazy { table("#\u00A3") }
    private val set6 by lazy { table("#\u00A3@\u00E0[\u00B0\\\u00E7]\u00A7{\u00E9|\u00F9}\u00E8~\u00A8") }
    private val set7 by lazy { table("@\u00E0[\u00E2\\\u00E7]\u00EA^\u00EE`\u00F4{\u00E9|\u00F9}\u00E8~\u00FB") }
    private val set8 by lazy { table("@\u00A7[\u00C4\\\u00D6]\u00DC{\u00E4|\u00F6}\u00FC~\u00DF") }
    private val set9 by lazy { table("#\u00A3@\u00A7[\u00B0\\\u00E7]\u00E9`\u00F9{\u00E0|\u00F2}\u00E8~\u00EC") }
    private val set10 by lazy { table("#\u00A3@\u00A7[\u00A1\\\u00D1]\u00BF{\u00B0|\u00F1}\u00E7") }
    private val set11 by lazy { table("#\u00F9@\u00E0[\u00E9\\\u00E7]\u00EA^\u00EE_\u00E8`\u00F4{\u00E4|\u00F6}\u00FC~\u00FB") }

    private fun table(pairs: String) = CharArray(128).also { for (i in pairs.indices step 2) it[pairs[i].code] = pairs[i + 1] }
}
