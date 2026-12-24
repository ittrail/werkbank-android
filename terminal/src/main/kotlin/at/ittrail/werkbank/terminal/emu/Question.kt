package at.ittrail.werkbank.terminal.emu

/**
 * Die Frage, die ein Programm auf dem Schirm stellt: [text] darüber, [choices] die nummerierten Antworten. Dient nur dazu, zwei Fragen auseinanderzuhalten.
 * Leerraum, Rahmen, Häkchen und der Pfeil vor der Auswahl zählen nicht, sonst wäre jede Bewegung darin und jeder andere Umbruch eine neue Frage.
 */
internal data class Question(val text: String, val choices: List<String>) {
    companion object {
        private val CHOICE = Regex("""^[^\p{L}\p{N}]*(\d{1,2})\.\s+(\S.*)$""")
        /** Durchgezogen beginnt eine Frage. Gestrichelt trennt Claude innerhalb der Frage den Inhalt einer Datei ab. */
        private val RULE = Regex("[\u2500\u2501\u2550]{10}")
        private val FRAME = Regex("[\u2500-\u257f\\s]+")
        /** Rechts neben den Antworten kann eine Vorschau stehen */
        private val SIDE = Regex("[\u2500-\u257f]")

        /** `null`: Hier steht keine Auswahl */
        fun of(emu: Emulator): Question? {
            val lines = List(emu.rows) { emu.screen.line(it).run { toText(0, trimmedLength()) } }
            val at = lines.map { line -> CHOICE.find(line.trimStart { it in '\u2500'..'\u257f' || it.isWhitespace() })?.let { it.groupValues[1] + "." + it.groupValues[2].split(SIDE, 2)[0].replace(FRAME, "") } }
            // Auch im Text darüber kann aufgezählt sein, darum die unterste „1.“
            val first = at.indexOfLast { it != null && it.startsWith("1.") }
            if (first < 0) return null
            val rule = (first - 1 downTo 0).firstOrNull { RULE.containsMatchIn(lines[it]) }
            val from = if (rule != null) rule + 1 else {
                var i = first - 1
                while (i >= 0 && lines[i].isBlank()) i--
                while (i >= 0 && lines[i].isNotBlank()) i--
                i + 1
            }
            return Question(lines.subList(from, first).joinToString("").replace(FRAME, ""), at.drop(first).filterNotNull())
        }
    }
}
