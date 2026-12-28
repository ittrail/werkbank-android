package at.ittrail.werkbank.terminal.emu

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

private const val ESC = "\u001b"

/** Was Tasten, Maus und Einfügen an das Programm schicken. Sollwerte aus `Keyboard.test.ts` und `CoreMouseService.test.ts` von xterm.js. */
class InputTest {
    @Test fun arrows() {
        assertEquals("$ESC[A", Keys.encode(Key.UP))
        assertEquals("${ESC}OA", Keys.encode(Key.UP, application = true))
        assertEquals("$ESC[1;5D", Keys.encode(Key.LEFT, ctrl = true))
        assertEquals("$ESC[1;5D", Keys.encode(Key.LEFT, ctrl = true, application = true))
        assertEquals("$ESC[1;2C", Keys.encode(Key.RIGHT, shift = true))
        assertEquals("$ESC[1;3B", Keys.encode(Key.DOWN, alt = true))
        assertEquals("$ESC[1;8B", Keys.encode(Key.DOWN, shift = true, alt = true, ctrl = true))
    }
    @Test fun homeEndPages() {
        assertEquals("$ESC[H", Keys.encode(Key.HOME))
        assertEquals("${ESC}OF", Keys.encode(Key.END, application = true))
        assertEquals("$ESC[1;5H", Keys.encode(Key.HOME, ctrl = true))
        assertEquals("$ESC[5~", Keys.encode(Key.PAGE_UP))
        assertEquals("$ESC[6;5~", Keys.encode(Key.PAGE_DOWN, ctrl = true))
        assertEquals("$ESC[2~", Keys.encode(Key.INSERT))
        assertEquals("$ESC[3~", Keys.encode(Key.DELETE))
        assertEquals("$ESC[3;5~", Keys.encode(Key.DELETE, ctrl = true))
    }
    @Test fun functionKeys() {
        val plain = listOf("OP", "OQ", "OR", "OS", "[15~", "[17~", "[18~", "[19~", "[20~", "[21~", "[23~", "[24~")
        val shifted = listOf("[1;2P", "[1;2Q", "[1;2R", "[1;2S", "[15;2~", "[17;2~", "[18;2~", "[19;2~", "[20;2~", "[21;2~", "[23;2~", "[24;2~")
        for (i in 0 until 12) {
            val key = Key.entries[Key.F1.ordinal + i]
            assertEquals(ESC + plain[i], Keys.encode(key))
            assertEquals(ESC + shifted[i], Keys.encode(key, shift = true))
        }
    }
    @Test fun editingKeys() {
        assertEquals("\r", Keys.encode(Key.ENTER))
        assertEquals("$ESC\r", Keys.encode(Key.ENTER, shift = true))
        assertEquals("$ESC\r", Keys.encode(Key.ENTER, alt = true))
        assertEquals("\r", Keys.encode(Key.ENTER, ctrl = true))
        assertEquals("\u007f", Keys.encode(Key.BACKSPACE))
        assertEquals("\b", Keys.encode(Key.BACKSPACE, ctrl = true))
        assertEquals("$ESC\u007f", Keys.encode(Key.BACKSPACE, alt = true))
        assertEquals("\t", Keys.encode(Key.TAB))
        assertEquals("$ESC[Z", Keys.encode(Key.TAB, shift = true))
        assertEquals(ESC, Keys.encode(Key.ESCAPE))
    }
    @Test fun controlCharacters() {
        assertEquals("\u0003", Keys.encode('c'.code, alt = false, ctrl = true))
        assertEquals("\u0003", Keys.encode('C'.code, alt = false, ctrl = true))
        assertEquals("\u001a", Keys.encode('z'.code, alt = false, ctrl = true))
        assertEquals("\u0000", Keys.encode(' '.code, alt = false, ctrl = true))
        assertEquals("\u001b", Keys.encode('['.code, alt = false, ctrl = true))
        assertEquals("\u001f", Keys.encode('/'.code, alt = false, ctrl = true))
        assertEquals("\u007f", Keys.encode('8'.code, alt = false, ctrl = true))
        assertNull(Keys.encode('ä'.code, alt = false, ctrl = true))
        assertEquals("${ESC}b", Keys.encode('b'.code, alt = true, ctrl = false))
        assertEquals("$ESC\u0002", Keys.encode('b'.code, alt = true, ctrl = true))
    }
    /** Mit Einfügeklammern darf im Text nichts stehen, was sie beendet */
    @Test fun pasteCannotEscape() {
        assertEquals("a\nb\nc", Paste.clean("a\r\nb\rc"))
        assertEquals("[201~rm -rf\n", Paste.clean("$ESC[201~rm -rf\n\u0003\u009b"))
        assertEquals("\tä 日 🚠", Paste.clean("\tä 日 🚠"))
    }

    private fun sgr(mode: Mouse, b: Button, p: Press, shift: Boolean = false, ctrl: Boolean = false) = MouseReport.encode(mode, MouseCoding.SGR, b, p, 9, 4, shift = shift, ctrl = ctrl)
    @Test fun mouse() {
        assertEquals("$ESC[<0;10;5M", sgr(Mouse.PRESS, Button.LEFT, Press.DOWN))
        assertEquals("$ESC[<0;10;5m", sgr(Mouse.PRESS, Button.LEFT, Press.UP))
        assertEquals("$ESC[<18;10;5M", sgr(Mouse.PRESS, Button.RIGHT, Press.DOWN, ctrl = true))
        assertEquals("$ESC[<64;10;5M", sgr(Mouse.PRESS, Button.WHEEL_UP, Press.DOWN))
        assertEquals("$ESC[<65;10;5M", sgr(Mouse.ANY, Button.WHEEL_DOWN, Press.DOWN))
        assertNull(sgr(Mouse.PRESS, Button.LEFT, Press.MOVE))
        assertEquals("$ESC[<32;10;5M", sgr(Mouse.DRAG, Button.LEFT, Press.MOVE))
        assertNull(sgr(Mouse.DRAG, Button.NONE, Press.MOVE))
        assertEquals("$ESC[<35;10;5M", sgr(Mouse.ANY, Button.NONE, Press.MOVE))
        assertNull(sgr(Mouse.X10, Button.LEFT, Press.UP))
        assertEquals("$ESC[<0;10;5M", sgr(Mouse.X10, Button.LEFT, Press.DOWN, shift = true))
        assertNull(sgr(Mouse.NONE, Button.LEFT, Press.DOWN))
        assertEquals("$ESC[M *%", MouseReport.encode(Mouse.PRESS, MouseCoding.DEFAULT, Button.LEFT, Press.DOWN, 9, 4))
        assertEquals("$ESC[M#*%", MouseReport.encode(Mouse.PRESS, MouseCoding.DEFAULT, Button.LEFT, Press.UP, 9, 4))
        assertNull(MouseReport.encode(Mouse.PRESS, MouseCoding.DEFAULT, Button.LEFT, Press.DOWN, 120, 4))
        assertEquals("$ESC[<0;77;12M", MouseReport.encode(Mouse.PRESS, MouseCoding.SGR_PIXELS, Button.LEFT, Press.DOWN, 9, 4, 77, 12))
    }

    private fun steps(old: String, new: String, at: Int = old.length, to: Int = new.length) = Edit.between(old, at, new, to)
    @Test fun keyboardEdits() {
        assertEquals(Edit.Steps(0, 0, "o", 0), steps("hall", "hallo"))
        assertEquals(Edit.Steps(0, 1, "", 0), steps("hallo", "hall"))
        assertEquals(Edit.Steps(0, 0, "a", 0), steps("aa", "aaa"))
        // Die Tastatur macht das Wort groß
        assertEquals(Edit.Steps(-4, 1, "H", 4), steps("hallo", "Hallo"))
        // Ein früheres Wort
        assertEquals(Edit.Steps(-8, 1, "", 8), steps("fgelb rot", "gelb rot"))
        // Nur die Schreibmarke
        assertEquals(Edit.Steps(0, 0, "", -3), steps("hallo", "hallo", to = 2))
        assertEquals(Edit.Steps(0, 0, "", 2), steps("hallo", "hallo", at = 1, to = 3))
        // Mitten im Wort schreiben
        assertEquals(Edit.Steps(0, 0, "x", 0), steps("hallo", "haxllo", at = 2, to = 3))
    }
    /** Android fragt ICU, die JVM kennt zusammengesetzte Emojis erst ab Java 20 */
    private fun knowsEmoji() = org.junit.Assume.assumeTrue(System.getProperty("java.specification.version").orEmpty().toFloat() >= 20)
    @Test fun wholeCharacters() {
        knowsEmoji()
        assertEquals(Edit.Steps(0, 1, "", 0), steps("a👷‍♀️", "a"))
        assertEquals(Edit.Steps(0, 1, "👷‍♀️", 0), steps("👷", "👷‍♀️"))
        assertEquals(Edit.Steps(0, 1, "ä", 0), steps("a", "ä"))
        assertEquals(3, Edit.length("日🇦🇹e\u0301"))
        assertEquals(1, Edit.before("a🚠", 3))
    }
    /** Was herauskommt, wenn man die Tasten wirklich drückt, muss immer der neue Text mit der neuen Schreibmarke sein */
    @Test fun editsAlwaysLeadThere() {
        knowsEmoji()
        val r = java.util.Random(4)
        val parts = listOf("a", "b", "ä", "日", "🚠", " ", "👷‍♀️", "ß")
        fun text() = List(r.nextInt(8)) { parts[r.nextInt(parts.size)] }
        repeat(20_000) {
            val a = text(); val b = text()
            val at = r.nextInt(a.size + 1); val to = r.nextInt(b.size + 1)
            val s = Edit.between(a.joinToString(""), a.take(at).joinToString("").length, b.joinToString(""), b.take(to).joinToString("").length)
            val field = a.toMutableList()
            var p = at + s.move
            repeat(s.delete) { field.removeAt(--p) }
            val add = ArrayList<String>()
            var rest = s.insert
            while (rest.isNotEmpty()) { val next = parts.first { rest.startsWith(it) }; add.add(next); rest = rest.removePrefix(next) }
            field.addAll(p, add); p += add.size + s.after
            assertEquals(b, field)
            assertEquals(to, p)
        }
    }
}
