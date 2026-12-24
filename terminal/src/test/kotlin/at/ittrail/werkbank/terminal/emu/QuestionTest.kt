package at.ittrail.werkbank.terminal.emu

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Test

private object Mute : Host { override fun reply(text: String) {} override fun title(text: String) {} override fun frame() {} }

class QuestionTest {
    private fun on(text: String, cols: Int = 60, rows: Int = 24) = Question.of(Emulator(cols, rows, 100, true, Mute).also { it.feed(text.replace("\n", "\r\n").encodeToByteArray()) })
    private fun file(name: String, content: String = "eins", arrow: Int = 1, above: String = "✻ Denke nach… (12s)") = buildString {
        append("$above\n1. Zuerst lesen\n2. Dann schreiben\n\n${"─".repeat(60)}\n Datei anlegen\n $name\n${"╌".repeat(60)}\n 1 $content\n${"╌".repeat(60)}\n Soll $name angelegt werden?\n")
        for ((i, x) in listOf("Ja", "Ja, alle Änderungen", "Nein").withIndex()) append(" ${if (arrow == i + 1) "❯" else " "} ${i + 1}. $x\n")
    }

    @Test fun findsTheQuestionAboveTheChoices() {
        val q = on(file("Film4.txt"))!!
        assertEquals("DateianlegenFilm4.txt1einsSollFilm4.txtangelegtwerden?", q.text); assertEquals(listOf("1.Ja", "2.Ja,alleÄnderungen", "3.Nein"), q.choices)
    }
    @Test fun anotherFileOrContentIsAnotherQuestion() {
        assertNotEquals(on(file("Film4.txt")), on(file("Film5.txt"))); assertNotEquals(on(file("Film4.txt")), on(file("Film4.txt", "zwei")))
    }
    /** Der Pfeil, eine laufende Uhr weiter oben und ein anderer Umbruch machen keine neue Frage */
    @Test fun movementIsNoNewQuestion() {
        val q = on(file("Film4.txt"))
        assertEquals(q, on(file("Film4.txt", arrow = 3))); assertEquals(q, on(file("Film4.txt", above = "✳ Denke nach… (13s)")))
        fun plain(cols: Int) = on("${"─".repeat(cols)}\nDarf ich das ausführen, obwohl es lange dauern kann?\n❯ 1. Ja\n  2. Nein", cols)
        assertEquals(plain(60), plain(23))
    }
    @Test fun insideAFrameAndWithAPreview() {
        val q = on("╭${"─".repeat(40)}╮\n│ Welche Farbe?                          │\n│ ❯ 1. Grün      │ Vorschau eins         │\n│   2. Gelb      │ und noch was          │\n╰${"─".repeat(40)}╯")!!
        assertEquals("WelcheFarbe?", q.text); assertEquals(listOf("1.Grün", "2.Gelb"), q.choices)
    }
    /** Ohne Linie zählt der Absatz direkt darüber, nicht was weiter oben läuft */
    @Test fun withoutARule() { assertEquals("VertraustdudemOrdner?", on("✳ 13s\n\nVertraust du dem Ordner?\n\n 1. Ja\n 2. Nein")?.text) }
    @Test fun noChoices() { assertNull(on("Nur Text, Version 1.2")); assertNull(on("")) }
}
