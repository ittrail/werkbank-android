package at.ittrail.werkbank.terminal.view

import android.view.KeyCharacterMap
import android.view.KeyEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HardwareTest {
    private val b = Bench()
    private val e = "\u001b"
    private fun key(code: Int, meta: Int = 0): Boolean {
        var used = false
        b.onMain { used = b.view.onKeyDown(code, KeyEvent(0, 0, KeyEvent.ACTION_DOWN, code, 0, meta, KeyCharacterMap.VIRTUAL_KEYBOARD, 0)) }
        return used
    }
    private fun sent(code: Int, meta: Int = 0): String { b.out.clear(); assertTrue(key(code, meta)); return b.out.joinToString("") }
    private val shift = KeyEvent.META_SHIFT_ON or KeyEvent.META_SHIFT_LEFT_ON
    private val ctrl = KeyEvent.META_CTRL_ON or KeyEvent.META_CTRL_LEFT_ON
    private val alt = KeyEvent.META_ALT_ON or KeyEvent.META_ALT_LEFT_ON
    private val altGr = KeyEvent.META_ALT_ON or KeyEvent.META_ALT_RIGHT_ON

    @Test fun keysForTheProgram() {
        assertEquals("a", sent(KeyEvent.KEYCODE_A))
        assertEquals("A", sent(KeyEvent.KEYCODE_A, shift))
        assertEquals(" ", sent(KeyEvent.KEYCODE_SPACE))
        assertEquals("\u0003", sent(KeyEvent.KEYCODE_C, ctrl))
        assertEquals("\u0000", sent(KeyEvent.KEYCODE_SPACE, ctrl))
        assertEquals("${e}b", sent(KeyEvent.KEYCODE_B, alt))
        assertEquals("\r", sent(KeyEvent.KEYCODE_ENTER))
        assertEquals("$e\r", sent(KeyEvent.KEYCODE_ENTER, shift))
        assertEquals("$e[Z", sent(KeyEvent.KEYCODE_TAB, shift))
        assertEquals(e, sent(KeyEvent.KEYCODE_ESCAPE))
        assertEquals("$e[1;5C", sent(KeyEvent.KEYCODE_DPAD_RIGHT, ctrl))
        assertEquals("$e[H", sent(KeyEvent.KEYCODE_MOVE_HOME))
        assertEquals("$e[F", sent(KeyEvent.KEYCODE_MOVE_END))
        assertEquals("$e[15~", sent(KeyEvent.KEYCODE_F5))
        assertEquals("$e[5~", sent(KeyEvent.KEYCODE_PAGE_UP))
        assertEquals("$e[3~", sent(KeyEvent.KEYCODE_FORWARD_DEL))
        b.show("$e[?1h")
        assertEquals("${e}OA", sent(KeyEvent.KEYCODE_DPAD_UP))
    }
    /** AltGr und tote Tasten machen Zeichen, keine Befehle */
    @Test fun deadKeys() {
        assertEquals("", sent(KeyEvent.KEYCODE_E, altGr))
        assertEquals("á", sent(KeyEvent.KEYCODE_A))
        sent(KeyEvent.KEYCODE_E, altGr)
        assertEquals("´", sent(KeyEvent.KEYCODE_SPACE))
        sent(KeyEvent.KEYCODE_E, altGr)
        assertEquals("´x", sent(KeyEvent.KEYCODE_X))
    }
    @Test fun systemKeysStayWithTheSystem() {
        for (code in listOf(KeyEvent.KEYCODE_BACK, KeyEvent.KEYCODE_VOLUME_UP, KeyEvent.KEYCODE_SHIFT_LEFT, KeyEvent.KEYCODE_MEDIA_PLAY)) assertFalse(KeyEvent.keyCodeToString(code), key(code))
        assertFalse(key(KeyEvent.KEYCODE_TAB, ctrl))
        assertFalse(key(KeyEvent.KEYCODE_H, KeyEvent.META_META_ON or KeyEvent.META_META_LEFT_ON))
        assertEquals(emptyList<String>(), b.out)
    }
    @Test fun ownShortcuts() {
        assertEquals("", sent(KeyEvent.KEYCODE_F, ctrl or shift))
        assertTrue(b.state.searching)
        b.show((1..200).joinToString("\r\n") { "Zeile $it" })
        b.picture()
        assertEquals("", sent(KeyEvent.KEYCODE_PAGE_UP, shift))
        assertTrue(b.view.scroll > 0)
        // Jede Taste, die etwas schickt, bringt das Ende zurück
        sent(KeyEvent.KEYCODE_A)
        assertEquals(0f, b.view.scroll)
    }
}
