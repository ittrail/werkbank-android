package at.ittrail.werkbank.terminal.view

import android.view.KeyCharacterMap
import android.view.KeyEvent
import at.ittrail.werkbank.terminal.TerminalState
import at.ittrail.werkbank.terminal.emu.Key
import at.ittrail.werkbank.terminal.emu.Keys

/** Echte Tastaturen, und die Tasten, die Bildschirmtastaturen als solche schicken */
internal class Hardware(private val view: TerminalView, private val state: TerminalState) {
    /** Akzent, der auf seinen Buchstaben wartet */
    private var accent = 0

    fun down(code: Int, e: KeyEvent): Boolean {
        if (!owns(code, e)) return false
        val shift = e.isShiftPressed
        val ctrl = e.isCtrlPressed
        // AltGr ist rechts und macht Zeichen, das linke Alt ist die Taste des Terminals
        val right = e.metaState and KeyEvent.META_ALT_RIGHT_ON != 0
        val alt = e.metaState and KeyEvent.META_ALT_LEFT_ON != 0 || e.isAltPressed && !right
        if (local(code, shift, ctrl, alt)) return true
        if (!state.open) return code !in NAVIGATION
        val key = KEYS[code]
        if (key != null) { accent = 0; view.typing.press(key, shift, alt || right, ctrl); return true }

        // Mit Strg oder Alt zählt die Taste, nicht das Zeichen, das Android daraus macht
        if (ctrl || alt) {
            val c = e.getUnicodeChar(e.metaState and (KeyEvent.META_CTRL_MASK or KeyEvent.META_ALT_LEFT_ON or KeyEvent.META_ALT_ON).inv() or (if (right) KeyEvent.META_ALT_RIGHT_ON or KeyEvent.META_ALT_ON else 0))
            // AltGr kommt von manchen Tastaturen als Strg+Alt
            if (ctrl && alt) { val both = e.getUnicodeChar(KeyEvent.META_ALT_ON or KeyEvent.META_ALT_RIGHT_ON or (e.metaState and KeyEvent.META_SHIFT_MASK)); if (both != 0 && both != c) { view.typing.type(String(Character.toChars(both))); return true } }
            val s = Keys.encode(c and KeyCharacterMap.COMBINING_ACCENT_MASK, alt, ctrl) ?: return true
            if (c == 0) return true
            view.typing.forget(); state.send(s); view.touched()
            return true
        }
        var c = e.unicodeChar
        if (c == 0) return false
        if (c and KeyCharacterMap.COMBINING_ACCENT != 0) {
            val next = c and KeyCharacterMap.COMBINING_ACCENT_MASK
            // Zweimal derselbe Akzent heißt: das Zeichen selbst
            if (accent == next) { accent = 0; view.typing.type(String(Character.toChars(next))) } else accent = next
            return true
        }
        if (accent != 0) {
            val joined = KeyCharacterMap.getDeadChar(accent, c)
            if (joined != 0) c = joined else if (c == ' '.code) c = accent else view.typing.type(String(Character.toChars(accent)))
            accent = 0
        }
        view.typing.type(String(Character.toChars(c)))
        return true
    }

    /** Was das Terminal selbst tut: kopieren, einfügen, suchen, blättern. Wie am Desktop. */
    private fun local(code: Int, shift: Boolean, ctrl: Boolean, alt: Boolean): Boolean {
        if (alt) return false
        when {
            ctrl && code == KeyEvent.KEYCODE_C && (shift || view.picker.range != null) || ctrl && code == KeyEvent.KEYCODE_INSERT || code == KeyEvent.KEYCODE_COPY -> { if (view.picker.range != null) view.picker.copy() }
            ctrl && code == KeyEvent.KEYCODE_V || shift && !ctrl && code == KeyEvent.KEYCODE_INSERT || code == KeyEvent.KEYCODE_PASTE -> view.paste()
            ctrl && shift && code == KeyEvent.KEYCODE_F || code == KeyEvent.KEYCODE_SEARCH -> state.searching = true
            ctrl && shift && code == KeyEvent.KEYCODE_A -> { view.picker.all(); view.picker.showBar() }
            shift && !ctrl && code == KeyEvent.KEYCODE_PAGE_UP -> view.page(true)
            shift && !ctrl && code == KeyEvent.KEYCODE_PAGE_DOWN -> view.page(false)
            else -> return false
        }
        return true
    }

    companion object {
        private val NAVIGATION = setOf(KeyEvent.KEYCODE_TAB, KeyEvent.KEYCODE_ESCAPE, KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT)
        private val KEYS = mapOf(
            KeyEvent.KEYCODE_DPAD_UP to Key.UP, KeyEvent.KEYCODE_DPAD_DOWN to Key.DOWN, KeyEvent.KEYCODE_DPAD_LEFT to Key.LEFT, KeyEvent.KEYCODE_DPAD_RIGHT to Key.RIGHT,
            KeyEvent.KEYCODE_MOVE_HOME to Key.HOME, KeyEvent.KEYCODE_MOVE_END to Key.END, KeyEvent.KEYCODE_PAGE_UP to Key.PAGE_UP, KeyEvent.KEYCODE_PAGE_DOWN to Key.PAGE_DOWN,
            KeyEvent.KEYCODE_INSERT to Key.INSERT, KeyEvent.KEYCODE_FORWARD_DEL to Key.DELETE, KeyEvent.KEYCODE_DEL to Key.BACKSPACE, KeyEvent.KEYCODE_TAB to Key.TAB,
            KeyEvent.KEYCODE_ENTER to Key.ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER to Key.ENTER, KeyEvent.KEYCODE_DPAD_CENTER to Key.ENTER, KeyEvent.KEYCODE_ESCAPE to Key.ESCAPE,
            KeyEvent.KEYCODE_F1 to Key.F1, KeyEvent.KEYCODE_F2 to Key.F2, KeyEvent.KEYCODE_F3 to Key.F3, KeyEvent.KEYCODE_F4 to Key.F4, KeyEvent.KEYCODE_F5 to Key.F5, KeyEvent.KEYCODE_F6 to Key.F6,
            KeyEvent.KEYCODE_F7 to Key.F7, KeyEvent.KEYCODE_F8 to Key.F8, KeyEvent.KEYCODE_F9 to Key.F9, KeyEvent.KEYCODE_F10 to Key.F10, KeyEvent.KEYCODE_F11 to Key.F11, KeyEvent.KEYCODE_F12 to Key.F12,
        )
        private val COMMANDS = setOf(KeyEvent.KEYCODE_COPY, KeyEvent.KEYCODE_PASTE, KeyEvent.KEYCODE_SEARCH)

        /** Tasten des Geräts und Kürzel mit der Windows-Taste bleiben beim System. Strg+Tab führt mit der Tastatur wieder aus dem Terminal hinaus. */
        fun owns(code: Int, e: KeyEvent): Boolean = when {
            e.isMetaPressed || code == KeyEvent.KEYCODE_TAB && e.isCtrlPressed -> false
            code in KEYS || code in COMMANDS -> true
            e.isSystem || KeyEvent.isModifierKey(code) || KeyEvent.isGamepadButton(code) -> false
            else -> e.isPrintingKey || code == KeyEvent.KEYCODE_SPACE
        }
    }
}
