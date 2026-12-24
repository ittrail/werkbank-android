package at.ittrail.werkbank.terminal.view

import android.os.SystemClock
import android.view.KeyCharacterMap
import android.view.KeyEvent
import at.ittrail.werkbank.terminal.emu.Button
import at.ittrail.werkbank.terminal.emu.Key
import at.ittrail.werkbank.terminal.emu.Press
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Zwei Fragen hintereinander: Die zweite steht am PC schon da, während hier noch die erste zu sehen ist. Kein Weg darf eine Antwort hinauslassen, bevor die
 * vorige quittiert ist und das Bild danach hier steht.
 */
class AnswerTest {
    private val b = Bench()

    init { b.state.caughtUp(); b.show("Erste Frage"); b.onMain { b.state.awaiting = true }; ready() }

    /** Bis die Frage lange genug dasteht, dass eine Antwort zählt */
    private fun ready() = wait("Die Tasten bleiben matt") { b.state.ready }
    private fun wait(what: String, done: () -> Boolean) { val end = SystemClock.uptimeMillis() + 20_000; while (!done()) { check(SystemClock.uptimeMillis() < end) { what }; SystemClock.sleep(5) } }

    private fun code(code: Int, meta: Int = 0) = b.onMain { b.view.onKeyDown(code, KeyEvent(0, 0, KeyEvent.ACTION_DOWN, code, 0, meta, KeyCharacterMap.VIRTUAL_KEYBOARD, 0)) }
    private fun clear() { b.answers.clear(); b.out.clear(); b.pasted.clear() }
    /** Der PC hat sie, und sein neues Bild ist da */
    private fun done(picture: String = "Zweite Frage", ok: Boolean = true, ready: Boolean = true) {
        if (picture.isNotEmpty()) b.state.data(picture.encodeToByteArray())
        b.onMain { b.ack!!.complete(ok) }
        wait("Die Sperre geht nicht auf") { b.state.answering == null }
        if (ready) ready()
    }
    /** Alles, womit ein Mensch etwas an das Programm schickt */
    private val ways = listOf<Pair<String, () -> Unit>>(
        "Taste" to { b.onMain { b.state.answer("1") } },
        "Bildschirmtastatur" to { b.type { commitText("1", 1) } },
        "Bildschirmtastatur, Enter" to { b.type { performEditorAction(0) } },
        "Ziffer an der Tastatur" to { code(KeyEvent.KEYCODE_1) },
        "Enter an der Tastatur" to { code(KeyEvent.KEYCODE_ENTER) },
        "Esc" to { code(KeyEvent.KEYCODE_ESCAPE) },
        "Umschalt und Tab" to { code(KeyEvent.KEYCODE_TAB, KeyEvent.META_SHIFT_ON) },
        "Tab" to { code(KeyEvent.KEYCODE_TAB) },
        "Pfeil" to { b.onMain { b.view.typing.press(Key.DOWN) } },
        "Buchstabe" to { b.type { commitText("j", 1) } },
        "Rücktaste" to { b.type { deleteSurroundingText(1, 0) } },
        "Einfügen" to { b.onMain { b.state.insert("1") } },
        "Rollen" to { b.onMain { b.view.wheel(false, 10f, 10f) } },
        "Diktat" to { b.type { setComposingText("1", 1); finishComposingText() } },
    )

    @Test fun nothingLeavesUntilTheNewPictureStands() {
        b.onMain { b.state.answer("1") }
        assertEquals(listOf("1"), b.answers)
        clear()
        for ((name, way) in ways) { way(); assertTrue("$name ging trotz Sperre hinaus: ${b.answers + b.out + b.pasted}", (b.answers + b.out + b.pasted).isEmpty()) }
        assertTrue("Dass eine Taste verworfen wurde, muss zu sehen sein", b.state.refused)
        // Das neue Bild allein reicht nicht, es kann von etwas anderem kommen
        b.show("Zweite Frage"); clear(); b.onMain { b.state.answer("1") }; assertTrue(b.answers.isEmpty())
        done("")
        assertTrue("Verworfenes darf nicht nachkommen", (b.answers + b.out + b.pasted).isEmpty())
        b.onMain { b.state.answer("2") }; assertEquals(listOf("2"), b.answers)
    }
    /** Die Quittung ist da, das Bild steckt noch in der Verarbeitung */
    @Test fun acknowledgedIsNotYetSeen() {
        b.onMain { b.state.answer("1") }; clear()
        val much = ("x".repeat(200) + "\r\n").repeat(6_000)
        b.onMain {
            b.state.data(much.encodeToByteArray()); b.ack!!.complete(true)
            b.state.answer("1")
        }
        assertTrue(b.answers.isEmpty())
        done("")
        val text = b.state.engine.run { lock.lock(); try { (0 until emu.rows).any { emu.screen.line(it).trimmedLength() > 0 } } finally { lock.unlock() } }
        assertTrue("Frei wurde es, bevor das Bild stand", text)
    }
    @Test fun everyWayToAnswerLocks() {
        for ((name, way) in ways.take(7) + ways.filter { it.first == "Einfügen" }) {
            clear(); way()
            assertEquals("$name muss als Antwort hinausgehen", 1, b.answers.size); assertTrue(name, b.out.isEmpty() && b.pasted.isEmpty())
            b.onMain { b.state.answer("1") }; assertEquals("$name muss sperren", 1, b.answers.size)
            done()
        }
        // Damit beantwortet man nichts
        for ((name, way) in ways.filter { it.first in setOf("Tab", "Pfeil", "Buchstabe", "Rollen") }) { clear(); way(); assertTrue("$name ist keine Antwort", b.answers.isEmpty() && b.out.isNotEmpty()) }
    }
    /** Eine eingefügte Ziffer kommt in Einfügeklammern, wenn das Programm sie verlangt */
    @Test fun pastedDigit() {
        b.show("\u001b[?2004h"); b.onMain { b.state.insert("1") }
        assertEquals(listOf("\u001b[200~1\u001b[201~"), b.answers); done()
        clear(); b.onMain { b.state.insert("Nimm 10 Stück") }; assertEquals(listOf("Nimm 10 Stück"), b.pasted); assertTrue(b.answers.isEmpty())
    }
    /** Wer statt einer Ziffer einen Satz schreibt, darf darin Zahlen haben */
    @Test fun numbersInASentence() {
        b.type { for (c in "Nimm 10 Stück") commitText(c.toString(), 1) }
        assertEquals("Nimm 10 Stück", b.out.joinToString("")); assertTrue(b.answers.isEmpty())
        code(KeyEvent.KEYCODE_ENTER); assertEquals(listOf("\r"), b.answers); done()
        // Danach steht die nächste Frage da, und eine Ziffer ist wieder eine Antwort
        clear(); b.type { commitText("1", 1) }; assertEquals(listOf("1"), b.answers)
    }
    /** Was während der Sperre getippt wurde, kennt auch das Textfeld nicht mehr: Die Rücktaste löschte sonst am PC etwas anderes */
    @Test fun refusedTextIsForgotten() {
        b.type { commitText("a", 1) }; b.onMain { b.state.answer("1") }; b.type { commitText("bc", 1) }; done(); pause(); clear()
        b.type { commitText("d", 1); deleteSurroundingText(1, 0) }
        assertEquals(listOf("d", "\u007f"), b.out)
    }
    @Test fun mouse() {
        b.show("\u001b[?1000h\u001b[?1006h")
        b.onMain { b.view.report(Button.LEFT, Press.DOWN, 10f, 10f); b.view.report(Button.LEFT, Press.UP, 10f, 10f) }
        assertEquals(1, b.out.size); assertEquals(1, b.answers.size); clear()
        b.onMain { b.view.report(Button.LEFT, Press.DOWN, 10f, 10f); b.view.report(Button.LEFT, Press.UP, 10f, 10f); b.view.wheel(true, 10f, 10f) }
        assertTrue((b.out + b.answers).isEmpty())
    }
    /** Die Verbindung reißt: Frei wird es erst mit dem Stand, den der PC nachreicht. Er kann schon die nächste Frage zeigen. */
    @Test fun afterALossOnlyTheFreshPictureCounts() {
        b.onMain { b.state.answer("1") }; clear()
        b.state.away(); done("", ok = false, ready = false)
        assertFalse(b.state.current)
        b.onMain { b.state.answer("1") }; b.type { commitText("1", 1) }; code(KeyEvent.KEYCODE_ENTER); assertTrue((b.answers + b.out).isEmpty())
        b.state.resumed(); b.show("Zweite Frage"); b.onMain { b.state.answer("1") }; assertTrue("Nachgereicht ist noch nicht alles", b.answers.isEmpty())
        b.state.caughtUp(); b.settle(); b.onMain { b.state.answer("1") }; assertTrue("Eben erst nachgereicht, noch nicht gelesen", b.answers.isEmpty()); ready(); b.onMain { b.state.answer("1") }; assertEquals(listOf("1"), b.answers)
    }
    /**
     * Die Leitung reißt nur kurz: Dass die Antwort ohne Quittung blieb, erfährt das Terminal vor dem Abriss selbst. Bis der PC den Stand nachgereicht hat, steht hier noch das alte Bild.
     */
    @Test fun aShortLossIsNotFreeUntilThePcCaughtUp() {
        ask("Film3.txt"); ready(); b.onMain { b.state.answer("1") }; done("", ok = false, ready = false); clear()
        // Nichts davon, was sonst freigibt, hilft: Zeit nicht, ein Bild nicht, die Rückkehr nicht
        SystemClock.sleep(800); assertFalse("Frei auf dem alten Bild", b.state.ready); ask("Film3.txt"); b.onMain { b.view.onVisibilityAggregated(false); b.view.onVisibilityAggregated(true) }; SystemClock.sleep(800)
        for ((name, way) in ways) if (name in counted) { way(); assertTrue("$name ging auf dem alten Bild hinaus", (b.answers + b.out + b.pasted).isEmpty()) }
        b.state.resumed(); ask("Film4.txt"); b.onMain { b.state.answer("1") }; assertTrue(b.answers.isEmpty())
        tooEarlyThenFine("Nachgereicht") { b.state.caughtUp(); b.settle() }
    }
    /** Der PC nahm sie nicht an, die Leitung steht aber: Es hängt sich einmal neu an, dann darf man es noch einmal versuchen. */
    @Test fun refusedByThePc() {
        b.onMain { b.state.answer("1") }; done("", ok = false, ready = false); clear(); assertEquals(1, b.refreshed); assertFalse(b.state.ready)
        b.state.resumed(); b.state.caughtUp(); ready(); b.onMain { b.state.answer("1") }; assertEquals(listOf("1"), b.answers); done(); assertEquals("Quittiert gibt es nichts nachzusehen", 1, b.refreshed)
    }
    private fun ask(file: String, arrow: Int = 1, own: String = "") { b.show("\u001b[2J\u001b[H" + "─".repeat(40) + "\r\nSoll $file angelegt werden?\r\n" + listOf("Ja", "Ja, immer", own.ifEmpty { "Nein" }).mapIndexed { i, x -> (if (arrow == i + 1) "❯ " else "  ") + "${i + 1}. $x" }.joinToString("\r\n")); b.picture() }
    private val counted = listOf("Taste", "Bildschirmtastatur", "Bildschirmtastatur, Enter", "Ziffer an der Tastatur", "Enter an der Tastatur", "Esc", "Umschalt und Tab", "Einfügen")
    /** Nach 0,3 s verfällt eine Antwort auf jedem Weg und kommt auch nicht nach, nach 0,8 s zählt sie */
    private fun tooEarlyThenFine(what: String, appear: () -> Unit) {
        clear(); val from = SystemClock.uptimeMillis(); appear()
        SystemClock.sleep(maxOf(0, from + 300 - SystemClock.uptimeMillis())); assertFalse("$what: Die Tasten zählen sofort", b.state.ready)
        for ((name, way) in ways) if (name in counted) { way(); assertTrue("$what, $name: zählte zu früh", (b.answers + b.out + b.pasted).isEmpty()) }
        assertNull(b.state.answering); assertTrue("Dass sie verfallen ist, muss zu sehen sein", b.state.refused)
        // Der Beginn liegt zwei Bildwechsel nach dem Bild, und der Emulator braucht für das Tippen oben selbst Zeit
        SystemClock.sleep(maxOf(0, from + 800 - SystemClock.uptimeMillis())); ready(); assertTrue("$what: Verworfenes kam nach", b.answers.isEmpty())
        b.onMain { b.state.answer("2") }; assertEquals("$what: zählt nach der Frist nicht", listOf("2"), b.answers); done("")
    }
    @Test fun aFreshQuestionNeedsTimeToBeRead() {
        ask("Film3.txt"); ready()
        tooEarlyThenFine("Neue Frage") { b.onMain { b.state.awaiting = false }; ask("Film4.txt"); b.onMain { b.state.awaiting = true } }
        tooEarlyThenFine("Andere Frage im selben Schirm") { ask("Film5.txt") }
        tooEarlyThenFine("Nach einem Abriss") { b.state.away(); b.state.resumed(); b.state.caughtUp(); b.settle() }
        tooEarlyThenFine("Wieder zu sehen") { b.onMain { b.view.onVisibilityAggregated(false); b.view.onVisibilityAggregated(true) } }
    }
    /** Dieselbe Frage noch einmal, etwa derselbe Befehl: Am Bild ist sie nicht zu unterscheiden, darum zählt die Zeit ab der Quittung */
    @Test fun theSameQuestionAgainIsNew() { ask("Film4.txt"); ready(); b.onMain { b.state.answer("1") }; ask("Film4.txt"); done("", ready = false); clear(); b.onMain { b.state.answer("1") }; assertTrue(b.answers.isEmpty()); ready() }
    /** Der Pfeil in der Auswahl und der eigene Text darin sind keine neue Frage. Sonst verfiele das Enter, das gleich folgt. */
    @Test fun ownMovesDoNotStartItAgain() {
        ask("Film4.txt"); ready(); clear()
        b.onMain { b.view.typing.press(Key.DOWN) }; ask("Film4.txt", 2); assertTrue(b.state.ready)
        b.type { commitText("n", 1) }; ask("Film4.txt", 3, "n"); b.type { commitText("ein", 1) }; ask("Film4.txt", 3, "nein"); assertTrue(b.state.ready)
        code(KeyEvent.KEYCODE_ENTER); assertEquals(listOf("\r"), b.answers)
    }
    /** Tab ändert bei Claude die Beschriftung der Zeile */
    @Test fun ownTabDoesNotStartItAgain() {
        ask("Film4.txt"); ready(); clear(); code(KeyEvent.KEYCODE_TAB); assertEquals(listOf("\t"), b.out); ask("Film4.txt", 1, "Nein, und zwar"); assertTrue(b.state.ready)
        // Eine andere Frage ist trotzdem eine
        ask("Film5.txt"); assertFalse(b.state.ready)
    }
    /** Der angefangene Satz gehörte zur vorigen Frage. Eine Ziffer ist bei der nächsten wieder eine Antwort und geht nicht als Text daran vorbei. */
    @Test fun proseEndsWithItsQuestion() {
        ask("Film4.txt"); ready(); b.type { commitText("n", 1) }; ask("Film5.txt"); clear()
        code(KeyEvent.KEYCODE_1); assertTrue((b.out + b.answers).isEmpty()); ready(); SystemClock.sleep(1_600); code(KeyEvent.KEYCODE_1); assertEquals(listOf("1"), b.answers)
    }
    /** Lässt den Text der Frage weiterlaufen, alle [ms] ein Schritt, und schreibt mit, wann die Tasten frei sind */
    private fun ticking(ms: Long, steps: Int, from: Int = 0): List<Boolean> = (from until from + steps).map { ask("Film3.txt seit $it s"); val free = b.state.ready; SystemClock.sleep(ms); free }
    /** Läuft im Text ein Zähler mit, wäre die Frist sonst nie um. Nach zwei Sekunden ist sie es, und dann bleibt es so. */
    @Test fun aTickingQuestionOpens() {
        val from = SystemClock.uptimeMillis(); b.onMain { b.state.awaiting = false }; ask("Film3.txt"); b.onMain { b.state.awaiting = true }
        var step = 0; while (!b.state.ready) { assertTrue("Nie frei, solange der Text läuft", SystemClock.uptimeMillis() - from < 4000); ticking(200, 1, step++) }
        assertTrue("Zu früh: ${SystemClock.uptimeMillis() - from} ms", SystemClock.uptimeMillis() - from > 1900)
        assertFalse("Matt, obwohl nur der Zähler läuft", false in ticking(200, 10, step))
        // Dabei verliert der Mensch nichts: weder angefangenen Text noch die Stelle, an der er liest
        clear(); b.type { commitText("n", 1) }; ticking(200, 2, 50); code(KeyEvent.KEYCODE_1); assertEquals(listOf("n", "1"), b.out); assertTrue(b.answers.isEmpty())
        b.onMain { b.state.answer("1") }; assertEquals(listOf("1"), b.answers)
    }
    @Test fun aTickingQuestionDoesNotPullDown() {
        b.show("Zeile\r\n".repeat(400)); ask("Film3.txt"); ready(); ticking(200, 12); b.onMain { b.view.scrollBy(100_000f) }; b.picture(); val at = b.view.scroll; assertTrue(at > 0); ticking(200, 3, 20); assertEquals(at, b.view.scroll)
    }
    /** Ein Sekundenzähler: nach zwei kurzen Pausen frei, kein Flackern im Takt */
    @Test fun aSlowCounterStopsBlocking() { ask("Film3.txt"); ready(); ticking(1000, 3); assertFalse(false in ticking(1000, 4, 3)) }
    /** Eine andere Frage sperrt auch dann voll, wenn die vorige unruhig war, und eine einzelne Änderung wird nie verkürzt */
    @Test fun aRealQuestionStillWaits() {
        ask("Film3.txt"); ready(); SystemClock.sleep(1000); tooEarlyThenFine("Einmal anderer Text kurz vor Ablauf") { ask("Film4.txt") }
        ask("Film3.txt"); ready(); ticking(200, 14); assertTrue(b.state.ready)
        tooEarlyThenFine("Andere Antworten in der Unruhe") { ask("Film5.txt", own = "Nein, frag mich") }
        ask("Film3.txt"); ready(); ticking(200, 14); assertTrue(b.state.ready); b.onMain { b.state.answer("1") }; ticking(200, 14, 20)
        // Während die Antwort unterwegs ist, läuft der Text weiter, und die nächste Frage sieht aus wie ein weiterer Schritt
        ask("Film4.txt"); tooEarlyThenFine("Nach der eigenen Antwort in der Unruhe") { b.onMain { b.ack!!.complete(true) }; wait("Die Sperre geht nicht auf") { b.state.answering == null } }
    }
    /** Wer in einer unruhigen Frage schon einen Pfeil gedrückt hat, bekommt trotzdem keine fremde mit freien Tasten */
    @Test fun movedInATickingQuestion() {
        ask("Film3.txt"); ready(); ticking(200, 14); b.onMain { b.view.typing.press(Key.DOWN) }; assertTrue(b.state.ready)
        b.show("\u001b[2J\u001b[H" + "─".repeat(40) + "\r\nWelchen Weg?\r\n❯ 1. Links\r\n  2. Rechts\r\n  3. Zurück"); b.picture(); b.settle(); assertFalse(b.state.ready)
    }
    /** Wer oben im Verlauf liest, sieht eine neue Frage, bevor er sie beantworten kann */
    @Test fun aNewQuestionComesIntoView() {
        b.show("Zeile\r\n".repeat(400)); ask("Film3.txt"); ready(); b.onMain { b.view.scrollBy(100_000f) }; b.picture(); assertTrue(b.view.scroll > 0)
        ask("Film4.txt"); b.settle(); assertEquals(0f, b.view.scroll)
    }
    /** Eine Maustaste, die vor der Frist gedrückt und danach losgelassen wird, ist keine Antwort */
    @Test fun aClickBegunTooEarly() {
        b.show("\u001b[?1000h\u001b[?1006h"); ask("Film4.txt"); clear(); assertFalse(b.state.ready)
        b.onMain { b.view.report(Button.LEFT, Press.DOWN, 10f, 10f) }; ready(); b.onMain { b.view.report(Button.LEFT, Press.UP, 10f, 10f) }; assertTrue((b.out + b.answers).isEmpty())
    }
    /** Eine Ziffer, die beim Einfügen zu früh kam, macht aus der nächsten keinen Text: Der ginge ungefragt hinaus */
    @Test fun aRefusedPasteIsNoText() { ask("Film3.txt"); ready(); ask("Film4.txt"); clear(); b.onMain { b.state.insert("1") }; b.type { commitText("1", 1) }; code(KeyEvent.KEYCODE_1); assertTrue((b.answers + b.out + b.pasted).isEmpty()) }
    private fun letters(text: String, ms: Long) { for (c in text) { b.type { if (c == '\r') performEditorAction(0) else commitText(c.toString(), 1) }; SystemClock.sleep(ms) } }
    /** Länger, als irgendetwas Verworfenes nachwirkt */
    private fun pause() = SystemClock.sleep(3_300)
    private fun sent() = (b.out + b.answers + b.pasted).joinToString("")
    /** Die Freigabe ist erteilt, Claude arbeitet danach weiter. Die Quittung kommt nach [ms]. */
    private fun grant(ms: Long): Thread { b.onMain { b.state.answer("1") }; clear(); val ack = b.ack!!; return Thread { SystemClock.sleep(ms); b.onMain { b.state.awaiting = false; ack.complete(true) } }.apply { start() } }
    private fun askAgain(file: String) { b.onMain { b.state.awaiting = false }; ask(file); b.onMain { b.state.awaiting = true } }
    /** Wer nach einer Freigabe weitertippt, schickt seinen Auftrag ganz oder gar nicht. „e nur mit L08“ hieße etwas anderes. */
    @Test fun whatFollowsAPermissionGoesWholeOrNotAtAll() {
        for (lock in listOf(500L, 1500L)) for (from in listOf(0L, 300L, 1000L)) {
            askAgain("Film$lock$from.txt"); ready(); val ack = grant(lock); SystemClock.sleep(from); letters("Antworte nur mit L08\r", 200); ack.join()
            val what = "Sperre $lock ms, getippt ab $from ms"
            if (from > lock) { assertEquals(what, "Antworte nur mit L08\r", sent()); assertFalse(what, b.state.refused) } else { assertEquals(what, "", sent()); assertTrue("$what: Davon erfährt niemand", b.state.refused) }
            pause(); clear(); letters("Antworte\r", 200); assertEquals("$what: Nach der Pause geht es wieder", "Antworte\r", sent()); assertFalse("$what: Der Hinweis bleibt stehen", b.state.refused)
        }
    }
    /** Wer die Tasten einzeln sucht, braucht eine Sekunde je Zeichen. Auch von ihm geht kein halber Auftrag hinaus. */
    @Test fun slowTypingIsNoPause() {
        val ack = grant(300); letters("Antworte\r", 1_000); ack.join(); assertEquals("", sent()); assertTrue(b.state.refused)
        pause(); letters("Ja\r", 1_000); assertEquals("Ja\r", sent()); assertFalse(b.state.refused)
    }
    /** In der Frist einer neuen Frage verfällt nur, was sie beantwortet. Der Text dahinter ist dann schon kein ganzer mehr, und sein Enter bestätigte, was vorgewählt ist. */
    @Test fun whatFollowsAnExpiredDigitExpiresToo() {
        askAgain("Film4.txt"); clear(); letters("1 Fehler\r", 200); assertEquals("", sent()); assertTrue(b.state.refused); assertTrue(b.state.ready)
        SystemClock.sleep(1_700); code(KeyEvent.KEYCODE_ENTER); code(KeyEvent.KEYCODE_2); assertEquals("Ein Enter allein gehört noch zu den verworfenen Worten", "", sent())
        pause(); code(KeyEvent.KEYCODE_ENTER); assertEquals(listOf("\r"), b.answers); assertFalse(b.state.refused); done()
        // War es nur eine Ziffer, darf man es gleich noch einmal versuchen
        askAgain("Film5.txt"); clear(); code(KeyEvent.KEYCODE_1); assertTrue(b.state.refused); SystemClock.sleep(1_600); ready(); code(KeyEvent.KEYCODE_1); assertEquals(listOf("1"), b.answers)
    }
    /** Zwischen zwei gewischten oder diktierten Wörtern vergeht mehr Zeit als zwischen zwei Tasten */
    @Test fun wholeWordsBelongTogether() {
        val ways = listOf<Pair<String, (String) -> Unit>>(
            "Wischen" to { w -> b.type { beginBatchEdit(); commitText(" ", 1); setComposingText(w, 1); endBatchEdit(); finishComposingText() } },
            "Diktat" to { w -> b.type { setComposingText(w.take(2), 1); setComposingText(w, 1); finishComposingText() } },
            "Autokorrektur" to { w -> b.type { setComposingText(w.dropLast(1), 1); commitText("$w ", 1) } },
            "Einfügen" to { w -> b.onMain { b.state.insert(w) } },
        )
        for ((name, way) in ways) {
            askAgain("$name.txt"); ready(); val ack = grant(500); for (w in listOf("Lösche", "nur", "die", "Kopien")) { way(w); SystemClock.sleep(1_300) }; ack.join(); b.type { performEditorAction(0) }
            assertEquals(name, "", sent()); pause(); way("Lösche"); assertTrue("$name geht nach der Pause nicht hinaus", "Lösche" in sent())
        }
    }
    /** Abbrechen geht immer sofort, sobald keine Antwort mehr unterwegs ist, und eine gehaltene Taste läuft nicht nach */
    @Test fun stoppingIsNeverHeldBack() {
        val ack = grant(300); letters("ab", 200); ack.join(); b.type { commitText("c", 1) }; clear()
        code(KeyEvent.KEYCODE_ESCAPE); code(KeyEvent.KEYCODE_C, KeyEvent.META_CTRL_ON or KeyEvent.META_CTRL_LEFT_ON); assertEquals(listOf("\u001b", "\u0003"), b.out)
        b.onMain { b.view.typing.ctrl = true }; b.type { commitText("c", 1) }; assertEquals("Strg in der Leiste, c auf der Tastatur", listOf("\u001b", "\u0003", "\u0003"), b.out)
        clear(); b.type { commitText("d", 1) }; code(KeyEvent.KEYCODE_ENTER); assertEquals("", sent()); pause()
        // Gehalten: Sie wiederholt sich über das Ende der Sperre hinaus
        askAgain("Film6.txt"); ready(); val next = grant(500); repeat(30) { code(KeyEvent.KEYCODE_J); SystemClock.sleep(50) }; next.join(); assertEquals("", sent())
        SystemClock.sleep(1_600); code(KeyEvent.KEYCODE_J); assertEquals("j", sent())
    }
    /** Hängt die App, stellt Android die Tasten erst danach zu. Die Pause dazwischen hat niemand gemacht. */
    @Test fun aHangIsNoPause() {
        val ack = grant(300); b.type { commitText("a", 1) }; ack.join(); wait("Die Sperre geht nicht auf") { b.state.answering == null }
        b.type { commitText("b", 1); SystemClock.sleep(2_500) }; b.type { commitText("c", 1) }; assertEquals("", sent()); assertTrue(b.state.refused)
    }
    /** Das leere Textfeld meldet die Tastatur nach jeder Antwort von selbst. Getippt hat da niemand, auch wer rollt, nicht. */
    @Test fun nothingTypedIsNothingRefused() {
        b.type { commitText("1", 1) }; assertEquals(listOf("1"), b.answers); b.type { finishComposingText(); setSelection(0, 0); beginBatchEdit(); endBatchEdit() }; b.onMain { b.view.wheel(false, 10f, 10f) }
        assertFalse(b.state.refused); assertTrue(b.out.isEmpty()); done(); assertFalse(b.state.refused)
    }
    /** Ohne offene Frage bleibt alles, wie es war */
    @Test fun withoutAQuestion() {
        b.onMain { b.state.awaiting = false }; b.type { commitText("1", 1) }; code(KeyEvent.KEYCODE_ENTER); code(KeyEvent.KEYCODE_ESCAPE)
        assertEquals(listOf("1", "\r", "\u001b"), b.out); assertTrue(b.answers.isEmpty()); assertNull(b.state.answering)
    }
}
