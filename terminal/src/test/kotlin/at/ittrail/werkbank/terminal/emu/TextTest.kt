package at.ittrail.werkbank.terminal.emu

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

private object Deaf : Host { override fun reply(text: String) {} override fun title(text: String) {} override fun frame() {} }

class TextTest {
    private fun terminal(text: String, cols: Int = 20, rows: Int = 6) = Emulator(cols, rows, 100, true, Deaf).also { it.feed(text.encodeToByteArray()) }
    private fun Emulator.words(line: Long, col: Int) = Text.word(screen, Spot(line, col))?.let { Text.copy(screen, it) }
    private fun Emulator.all() = Text.copy(screen, Range(Spot(0, 0), Spot(screen.lines.trimmed + screen.lines.size - 1, cols)))

    @Test fun copyJoinsWrappedLines() {
        val t = terminal("Das ist eine lange Zeile, die umbricht\r\nund   \r\n\r\nnoch eine")
        assertEquals("Das ist eine lange Zeile, die umbricht\nund\n\nnoch eine", t.all().trimEnd())
    }
    /** Vor einem breiten Zeichen, das nicht mehr passt, bleibt eine Spalte frei. Sie gehört nicht zum Text. */
    @Test fun copySkipsTheGapBeforeWideCharacters() {
        assertEquals("abcd日本", terminal("abcd日本", cols = 5).all().trimEnd())
        assertEquals("a b", terminal("a\u00a0b").all().trimEnd())
    }
    @Test fun words() {
        val t = terminal("wort (src/main.ts) \"zitat\" ende")
        assertEquals("wort", t.words(0, 2))
        assertEquals("src/main.ts", t.words(0, 9))
        assertNull(t.words(3, 5))
        assertEquals("Donaudampfschifffahrt", terminal("aa Donaudampfschifffahrt").words(1, 1))
    }
    @Test fun webAddresses() {
        fun link(text: String, col: Int, line: Long = 0) = terminal(text, cols = 30).let { Text.link(it.screen, Spot(line, col))?.uri }
        assertEquals("https://example.com/a?b=c", link("siehe https://example.com/a?b=c.", 10))
        assertEquals("https://example.com/a", link("(https://example.com/a)", 3))
        assertNull(link("siehe https://example.com", 2))
        assertNull(link("ftp://example.com", 5))
        // Umbrochen, angetippt in der zweiten Zeile
        assertEquals("https://example.com/ein/langer/weg/hier", link("ab https://example.com/ein/langer/weg/hier", 3, 1))
        assertEquals("http://localhost:5173/", link("Local: http://localhost:5173/", 12))
    }
    /** Der Verweis aus OSC 8 zählt, nicht was dasteht, und reicht über den Umbruch */
    @Test fun hyperlinks() {
        val t = terminal("auf \u001b]8;id=1;https://a.example/x\u001b\\einen langen Verweis\u001b]8;;\u001b\\ da", cols = 12)
        val link = Text.link(t.screen, Spot(1, 3))!!
        assertEquals("https://a.example/x", link.uri)
        assertEquals("einen langen Verweis", link.shown)
        assertEquals(Range(Spot(0, 4), Spot(1, 12)), link.range)
        assertNull(Text.link(t.screen, Spot(0, 1)))
    }
    @Test fun findIgnoresCaseAndSpansLines() {
        val t = terminal("Störung an Stütze 4\r\nnochmal STÖRUNG und eine störung am Ende\r\n")
        val hits = ArrayList<Range>()
        val next = Text.find(t.screen, "störung", 0, 100, 100, hits)
        assertEquals(3, hits.size)
        assertEquals(Range(Spot(0, 0), Spot(0, 7)), hits[0])
        // „nochmal STÖRUNG und |eine störung“: Der dritte liegt hinter dem Umbruch
        assertEquals(Range(Spot(2, 5), Spot(2, 12)), hits[2])
        assertEquals(t.screen.lines.size.toLong(), next)
        // In Stücken kommt dasselbe heraus
        val parts = ArrayList<Range>()
        var n = 0L
        while (n < t.screen.lines.size) n = Text.find(t.screen, "störung", n, 1, 100, parts)
        assertEquals(hits, parts)
    }
    /** Zeilen behalten ihre Nummer, wenn der Verlauf oben hinausläuft */
    @Test fun numbersStayWhenHistoryTrims() {
        val t = terminal("")
        for (i in 0 until 300) t.feed("Zeile $i\r\n".encodeToByteArray())
        val hits = ArrayList<Range>()
        Text.find(t.screen, "zeile 250", 0, 1000, 10, hits)
        assertEquals(250L, hits.single().from.line)
        t.feed("\r\n".repeat(20).encodeToByteArray())
        assertEquals("Zeile 250", Text.copy(t.screen, hits.single()))
    }
}
