package at.ittrail.werkbank.terminal.view

import android.text.InputType
import android.view.KeyEvent
import android.view.inputmethod.EditorInfo
import kotlinx.coroutines.CompletableDeferred
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Bildschirmtastaturen bearbeiten Text. Die Folgen hier sind die, die Gboard, Samsung und SwiftKey schicken. */
class TypingTest {
    private val b = Bench()

    @Test fun asksForPlainTextWithoutCorrection() {
        val info = EditorInfo()
        b.onMain { b.view.onCreateInputConnection(info) }
        assertEquals(InputType.TYPE_CLASS_TEXT, info.inputType and InputType.TYPE_MASK_CLASS)
        assertTrue(info.inputType and InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS != 0)
        assertEquals(0, info.inputType and (InputType.TYPE_TEXT_FLAG_AUTO_CORRECT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES))
        assertTrue(info.imeOptions and EditorInfo.IME_FLAG_NO_FULLSCREEN != 0)
        assertTrue("image/png" in info.contentMimeTypes!!)
    }
    @Test fun letterByLetter() {
        b.type { for (c in "hallo wält") commitText(c.toString(), 1) }
        assertEquals("hallo wält".map { it.toString() }, b.out)
    }
    /** Gboard setzt das Wort zusammen und schließt es mit dem Leerzeichen ab */
    @Test fun composing() {
        b.type { for (s in listOf("h", "ha", "hal", "hall", "hallo")) setComposingText(s, 1); finishComposingText(); commitText(" ", 1) }
        assertEquals(listOf("h", "a", "l", "l", "o", " "), b.out)
    }
    @Test fun correction() {
        b.type { for (s in listOf("s", "st", "stö", "stör", "störn", "störng")) setComposingText(s, 1); commitText("Störung", 1); commitText(" ", 1) }
        assertEquals("Störung |", b.prompt())
    }
    /** Wischen bringt ganze Wörter, die Tastatur setzt das Leerzeichen davor */
    @Test fun swiping() {
        b.type { setComposingText("Der", 1); finishComposingText(); beginBatchEdit(); commitText(" ", 1); setComposingText("Wind", 1); endBatchEdit(); finishComposingText() }
        assertEquals("Der Wind|", b.prompt())
        // Anderes Wort aus der Vorschlagsleiste
        b.type { beginBatchEdit(); setComposingRegion(4, 8); setComposingText("Winter", 1); finishComposingText(); endBatchEdit() }
        assertEquals("Der Winter|", b.prompt())
    }
    /** Diktat schreibt den Satz immer wieder um, solange gesprochen wird */
    @Test fun dictation() {
        b.type {
            for (s in listOf("ich", "ich teste", "Ich teste das", "Ich teste das mit Rad", "Ich teste das Mikrofon.")) setComposingText(s, 1)
            commitText("Ich teste das Mikrofon.", 1)
        }
        assertEquals("Ich teste das Mikrofon.|", b.prompt())
    }
    /** SwiftKey ersetzt über Löschen und Schreiben */
    @Test fun replaceByDeleting() {
        b.type { commitText("teh", 1); beginBatchEdit(); deleteSurroundingText(3, 0); commitText("the ", 1); endBatchEdit() }
        assertEquals("the |", b.prompt())
    }
    /** Samsung löscht mit einer Taste statt im Text */
    @Test fun deleteAsKey() {
        b.type { commitText("ab🚠", 1); for (i in 0..1) { sendKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DEL)); sendKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DEL)) } }
        assertEquals(listOf("ab🚠", "\u007f", "\u007f"), b.out)
        assertEquals("a|", b.prompt())
        b.type { assertEquals("a", getTextBeforeCursor(10, 0).toString()) }
    }
    /** Weiter zurück, als hier jemand geschrieben hat: Dann steht der Text schon im Programm */
    @Test fun deleteBeyondTheStart() {
        b.type { deleteSurroundingText(1, 0) }
        assertEquals(listOf("\u007f"), b.out)
        b.type { commitText("ab", 1); deleteSurroundingText(4, 0) }
        assertEquals(listOf("\u007f", "ab", "\u007f", "\u007f", "\u007f", "\u007f"), b.out)
    }
    /** Schieben auf der Leertaste bewegt die Schreibmarke, danach geht es mitten im Wort weiter */
    @Test fun movingTheCursor() {
        b.type { commitText("Stütze", 1); setSelection(4, 4) }
        assertEquals("Stüt|ze", b.prompt())
        b.type { commitText("x", 1); setSelection(7, 7) }
        assertEquals("Stütxze|", b.prompt())
    }
    @Test fun enterInAllWays() {
        b.type { commitText("a", 1); commitText("\n", 1) }
        b.type { sendKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_ENTER)); sendKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_ENTER)) }
        b.type { performEditorAction(EditorInfo.IME_ACTION_SEND) }
        b.type { setComposingText("ja", 1); commitText("ja\n", 1) }
        assertEquals(listOf("a", "\r", "\r", "\r", "ja", "\r"), b.out)
        // Nach dem Abschicken ist die Zeile leer, die Tastatur darf nicht mehr daran herumbessern
        b.type { assertEquals("", getTextBeforeCursor(50, 0).toString()) }
    }
    /** Mehrere Zeilen aus der Zwischenablage der Tastatur werden eingefügt, nicht Zeile für Zeile abgeschickt */
    @Test fun severalLinesArePasted() {
        b.show("\u001b[?2004h")
        b.type { commitText("rm a\nrm b", 1) }
        assertEquals(emptyList<String>(), b.out)
        assertEquals(listOf("rm a\nrm b"), b.pasted)
    }
    /** Auch eine einzige Zeile, die ihr Zeilenende mitbringt */
    @Test fun oneLineWithItsEndIsPasted() {
        b.show("\u001b[?2004h")
        b.type { commitText("x", 1); commitText("rm -rf a\n", 1) }
        assertEquals(listOf("x"), b.out)
        assertEquals(listOf("rm -rf a\n"), b.pasted)
        b.type { assertEquals("", getTextBeforeCursor(50, 0).toString()) }
    }
    /** Eine echte Maus bewegt sich in Bildpunkten, das Programm rechnet in Zellen */
    @Test fun mouseIsReportedOncePerCell() {
        b.show("\u001b[?1003h\u001b[?1006h")
        b.onMain { for (x in listOf(3f, 4f, 5f, 200f, 201f)) b.view.report(at.ittrail.werkbank.terminal.emu.Button.NONE, at.ittrail.werkbank.terminal.emu.Press.MOVE, x, 5f) }
        assertEquals(2, b.out.size)
    }
    @Test fun arrowForgetsTheLine() {
        b.type { commitText("abc", 1) }
        b.onMain { b.view.typing.press(at.ittrail.werkbank.terminal.emu.Key.UP) }
        b.type { assertEquals("", getTextBeforeCursor(50, 0).toString()); commitText("x", 1) }
        assertEquals(listOf("abc", "\u001b[A", "x"), b.out)
    }
    /** Strg aus der Leiste gilt für genau das nächste Zeichen, auch wenn die Tastatur zusammensetzt */
    @Test fun stickyControl() {
        b.type { setComposingText("ab", 1) }
        b.onMain { b.view.typing.ctrl = true }
        b.type { setComposingText("abc", 1) }
        assertEquals(listOf("ab", "\u0003"), b.out)
        assertEquals(1, b.ctrlUsed)
        b.type { commitText("c", 1) }
        assertEquals(listOf("ab", "\u0003", "c"), b.out)
        b.onMain { b.view.typing.ctrl = true; b.view.typing.press(at.ittrail.werkbank.terminal.emu.Key.LEFT) }
        assertEquals("\u001b[1;5D", b.out.last())
    }
    @Test fun nothingLeavesWhenClosed() {
        b.onMain { b.state.readOnly = true }
        b.type { commitText("abc", 1); sendKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_ENTER)) }
        b.onMain { b.state.insert("x") }
        assertEquals(emptyList<String>(), b.out)
        assertEquals(emptyList<String>(), b.pasted)
    }
    /** Was während eines Abrisses getippt wurde, steht nirgends. Käme es im Textfeld wieder zum Vorschein, löschten Rücktaste und Autokorrektur danach am PC Fremdes. */
    @Test fun forgetsWhatNeverArrived() {
        b.type { commitText("ls", 1) }
        b.onMain { b.state.readOnly = true }
        b.type { commitText(" -la", 1) }
        b.onMain { b.state.readOnly = false }
        b.type { assertEquals("", getTextBeforeCursor(50, 0).toString()); setComposingRegion(0, 6); setComposingText("cd", 1); finishComposingText() }
        assertEquals(listOf("ls", "cd"), b.out)
    }
    /** Reißt die Verbindung ab, ist das Terminal zu, die Größe gehört aber weiter diesem Gerät: Der Text darf nicht unter den oberen Rand rutschen */
    @Test fun keepsItsPlaceWhenCutOff() {
        b.show("Darf ich die Datei anlegen?\r\n> ")
        val rows = b.state.engine.emu.rows; val told = b.sizes.size
        b.onMain { b.state.size(b.state.engine.emu.cols, rows, true); b.state.readOnly = true; b.view.layout(0, 0, b.view.width, b.view.height / 2) }
        // Eine Ansicht ohne Fenster bekommt ihre aufgeschobenen Aufträge nicht, darum hier von Hand
        b.onMain { b.state.fit(b.state.engine.emu.cols, rows / 2) }; b.settle()
        assertEquals(false, b.state.isForeign); assertEquals(rows / 2, b.state.engine.emu.rows); assertEquals("Dem PC wird ohne Verbindung nichts gemeldet", told, b.sizes.size)
        b.onMain { b.state.size(120, 50, false); b.state.readOnly = true }
        b.onMain { assertTrue(b.state.isForeign) }
    }
    /** Der Bildschirm des PCs ist höher als unserer: Zu sehen ist die Frage, nicht die leere Fläche darunter */
    @Test fun foreignScreenShowsWhatIsWritten() {
        b.onMain { b.state.size(80, 200, false) }; b.show("Darf ich die Datei anlegen?\r\n1. Ja\r\n2. Nein")
        val p = b.picture(); val px = IntArray(p.width * p.height); p.getPixels(px, 0, p.width, 0, 0, p.width, p.height)
        assertTrue("Von der Frage ist nichts zu sehen", px.toSet().size > 8)
    }
    /** Kleiner als 6 Punkt wird ein fremdes Bild nicht. Was übersteht, kommt mit dem Finger herein, und das Programm am PC merkt davon nichts. */
    @Test fun foreignScreenStaysReadable() {
        b.onMain { b.state.size(400, 300, false) }; b.show("\u001b[?1049h\u001b[HOben\u001b[300;1HUnten"); b.picture(); b.out.clear()
        b.onMain { assertEquals(6f / 13f, b.view.scaleNow, 0.001f); assertTrue("Oben ist nicht erreichbar", b.view.canScrollUp) }
        fun drag(dx: Float, dy: Float) = b.onMain {
            val t = android.os.SystemClock.uptimeMillis(); val steps = 10
            for (i in 0..steps + 1) { val e = android.view.MotionEvent.obtain(t, t + i * 16L, if (i == 0) 0 else if (i > steps) 1 else 2, 500 + dx * minOf(i, steps) / steps, 800 + dy * minOf(i, steps) / steps, 0); b.view.dispatchTouchEvent(e); e.recycle() }
        }
        drag(0f, 500f); b.onMain { assertTrue("Der Ausschnitt bewegt sich nicht nach oben", b.view.scroll > 0) }
        val far = b.view.spotAtPicture(10f); drag(-400f, 0f); b.picture(); assertTrue("Das Bild lässt sich nicht seitlich schieben", b.view.spotAtPicture(10f) > far + 20)
        assertEquals("Dem Programm am PC wird nichts geschickt", emptyList<String>(), b.out)
    }
    /** Solange Claude fragt, ist der Befehl zu lesen, auch wenn der PC viel breiter ist. Wer selbst eine Größe zieht, behält sie. */
    @Test fun aQuestionIsReadable() {
        fun scale(): Float { b.picture(); var k = 0f; b.onMain { k = b.view.scaleNow }; return k }
        b.onMain { b.state.size(160, 50, false) }; b.show("Darf ich das ausführen?\r\n1. Ja"); val small = scale(); assertTrue("Das Bild ist nicht verkleinert", small * 13 < 11)
        b.onMain { b.view.panBy(300f); b.view.asking = true }; assertEquals(1f, scale(), 0f); assertEquals("Die Frage beginnt links", 0, b.view.spotAtPicture(10f))
        b.onMain { b.view.asking = false }; assertEquals(small, scale(), 0f)
        // Beim Schreiben ebenso, dann aber dort, wo die Schreibmarke steht
        b.show("x".repeat(120)); b.onMain { b.view.writing = true }; assertEquals(1f, scale(), 0f); assertTrue("Die Schreibmarke ist nicht zu sehen", b.view.spotAtPicture(10f) in 40..120)
        b.onMain { b.view.writing = false }; assertEquals(small, scale(), 0f); assertEquals(0, b.view.spotAtPicture(10f))
        b.onMain { b.view.pinched(1.2f, 0f) }; val mine = scale(); assertEquals(small * 1.2f, mine, .001f)
        b.onMain { b.view.asking = true }; assertEquals(mine, scale(), 0f); b.onMain { b.view.asking = false }; assertEquals(mine, scale(), 0f)
    }
    private fun TerminalView.spotAtPicture(x: Float): Int { var col = 0; b.onMain { col = spotAt(x, 10f, b.state.engine.emu.screen, b.state.engine.emu.cols).col }; return col }
    /** Klammern setzt der Empfänger, auch wenn das Programm hier keine verlangt hat: Es kann nur nicht mehr zu sehen sein */
    @Test fun insertCleansAndPastes() {
        b.onMain { b.state.insert("eins\r\nzwei\u001b[201~") }
        b.show("\u001b[?2004h")
        b.onMain { b.state.insert("eins\r\nzwei") }
        assertEquals(listOf("eins\nzwei[201~", "eins\nzwei"), b.pasted); assertEquals(emptyList<String>(), b.out)
    }
    /** Eine Shell, die Zeilen sofort ausführt: Vorher entscheidet ein Mensch, egal, auf welchem Weg sie kommen */
    @Test fun linesThatRunAtOnceWaitForAHuman() {
        b.loose = true
        for (way in listOf<() -> Unit>({ b.onMain { b.state.insert("rm a\r\nrm b") } }, { b.type { commitText("rm a\nrm b", 1) } })) {
            way(); assertEquals(1, b.state.asked?.runs); assertEquals("rm a\nrm b", b.state.asked?.text); assertEquals(emptyList<String>(), b.out + b.pasted)
            b.onMain { b.state.dropAsked() }; assertNull(b.state.asked); assertEquals(emptyList<String>(), b.out + b.pasted)
        }
        b.onMain { b.state.insert("rm a\nrm b"); b.state.insertAsked(); b.state.insertAsked() }
        assertNull(b.state.asked); assertEquals(listOf("rm a\nrm b"), b.pasted)
        // Ohne Umbruch läuft nichts los
        b.onMain { b.state.insert("rm c") }; assertNull(b.state.asked); assertEquals("rm c", b.pasted.last())
    }
    /** Ist noch offen, ob es gleich hinausdarf, bleibt Getipptes dahinter. Ein Enter schickte sonst eine leere Zeile und nicht das Eingefügte. */
    @Test fun typedAfterAPasteStaysBehindIt() {
        val told = CompletableDeferred<Unit>(); b.told = told
        b.onMain { b.state.insert("a\nb"); b.state.insert("c") }; b.type { commitText("d", 1) }; b.onMain { b.view.typing.press(at.ittrail.werkbank.terminal.emu.Key.ENTER) }
        assertEquals(emptyList<String>(), b.out + b.pasted)
        b.onMain { told.complete(Unit) }; b.settle()
        assertEquals(listOf("a\nb", "c"), b.pasted); assertEquals(listOf("d", "\r"), b.out)
        // Fragt es doch, galt das Getippte dem, was nicht hinausging
        val again = CompletableDeferred<Unit>(); b.told = again; b.loose = true; b.out.clear(); b.pasted.clear()
        b.onMain { b.state.insert("a\nb") }; b.type { commitText("d", 1) }; b.onMain { b.view.typing.press(at.ittrail.werkbank.terminal.emu.Key.ENTER) }; b.onMain { again.complete(Unit) }; b.settle()
        assertNotNull(b.state.asked); assertEquals(emptyList<String>(), b.out + b.pasted)
    }
    /** Einmal durcheinander wie im echten Leben: Am Ende muss im Programm stehen, was im Textfeld steht */
    @Test fun randomEditing() {
        val r = java.util.Random(7)
        val words = listOf("Seil", "ä", "日本", "🚠", "ok", "Stütze", "a", "👷‍♀️")
        b.type {
            repeat(600) {
                val text = getTextBeforeCursor(1000, 0).toString() + getTextAfterCursor(1000, 0)
                when (r.nextInt(7)) {
                    0 -> commitText(words[r.nextInt(words.size)], 1)
                    1 -> commitText(" ", 1)
                    2 -> setComposingText(words[r.nextInt(words.size)], 1)
                    3 -> finishComposingText()
                    4 -> if (text.length > 1) deleteSurroundingTextInCodePoints(1, 0)
                    5 -> { val at = text.length; setSelection(at, at) }
                    6 -> { beginBatchEdit(); setComposingText("x", 1); setComposingText("xyz", 1); commitText("Ende", 1); endBatchEdit() }
                }
            }
        }
        val now = b.view.typing.let { StringBuilder().also { s -> b.type { s.append(getTextBeforeCursor(100_000, 0)).append("|").append(getTextAfterCursor(100_000, 0)) } } }.toString()
        // Ein einzeln gelöschter Bestandteil eines verbundenen Zeichens ändert, was ein Zeichen ist: verglichen wird ohne Verbinder
        fun plain(s: String) = s.filter { it != '\u200d' && it != '\ufe0f' }
        assertEquals(plain(now), plain(b.prompt()))
    }
}
