package at.ittrail.werkbank.terminal

/**
 * Was vom Terminal hinausgeht, zum Beispiel an `Term` aus dem Rust-Kern.
 *
 * Alle Aufrufe kommen auf dem Hauptthread und in der Reihenfolge der Eingabe. Sie dürfen dort nicht warten.
 */
interface TerminalPort {
    /**
     * Rohe Bytes an das Programm: Tasten, Mausmeldungen, Antworten des Terminals.
     * Jede Meldung kommt einzeln. Der PC erkennt an ihrem Anfang, ob ein Mensch getippt hat; zusammengefasst ginge das verloren.
     */
    fun write(bytes: ByteArray)

    /**
     * Eine Antwort auf eine offene Frage, hinter allem, was vorher über [write] kam. Kehrt erst zurück, wenn das Programm sie hat und alles, was es daraufhin
     * zeichnete, bei [TerminalState.data] angekommen ist. `false`: Sie ging nicht hinaus, oder niemand weiß es. Wiederholen darf sie der Empfänger nie.
     */
    suspend fun answer(bytes: ByteArray): Boolean

    /**
     * Nach einer Antwort mit `false`: Niemand weiß, was dort jetzt steht, und bis hier ein Abriss zu merken ist, vergeht ein Hin- und Rückweg. Der Empfänger hängt sich neu an,
     * damit auf jeden Fall wieder [TerminalState.caughtUp] kommt. Bis dahin nimmt das Terminal keine Antwort an.
     */
    fun refresh()

    /** Text am Stück, ohne Steuerzeichen, Zeilen mit `\n`. Ob er Einfügeklammern braucht, weiß der Empfänger: Was das Programm verlangt hat, kann hier schon hinausgelaufen sein. */
    fun paste(text: String)

    /**
     * So viele Zeilen von [text] führte das Programm sofort aus, käme er jetzt über [paste]. 0: Es hält Eingefügtes in der Eingabe. Sonst fragt das Terminal
     * erst den Menschen, siehe [TerminalState.asked]. Darf einen Augenblick dauern.
     */
    suspend fun runsAtOnce(text: String): Int

    /** So viele Spalten und Zeilen passen hier hin. Bestimmt jemand anderes die Größe, ist es nur ein Wunsch. */
    fun resize(cols: Int, rows: Int)

    /** Der Mensch möchte die Größe von hier aus bestimmen, ohne etwas zu tippen. */
    fun takeSize()
}
