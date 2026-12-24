package at.ittrail.werkbank.terminal.emu

internal enum class Key { UP, DOWN, RIGHT, LEFT, HOME, END, PAGE_UP, PAGE_DOWN, INSERT, DELETE, BACKSPACE, TAB, ENTER, ESCAPE, F1, F2, F3, F4, F5, F6, F7, F8, F9, F10, F11, F12 }

/** Was eine Taste an das Programm schickt. Tabelle wie `evaluateKeyboardEvent` in xterm.js, dazu Umschalt+Enter wie am Desktop. */
internal object Keys {
    private const val ESC = "\u001b"

    fun encode(key: Key, shift: Boolean = false, alt: Boolean = false, ctrl: Boolean = false, application: Boolean = false): String {
        val mods = (if (shift) 1 else 0) or (if (alt) 2 else 0) or (if (ctrl) 4 else 0)
        fun letter(c: Char, plain: String = "$ESC[$c") = if (mods != 0) "$ESC[1;${mods + 1}$c" else if (application) "${ESC}O$c" else plain
        fun function(c: Char) = if (mods != 0) "$ESC[1;${mods + 1}$c" else "${ESC}O$c"
        fun number(n: Int, with: Boolean = mods != 0) = if (with) "$ESC[$n;${mods + 1}~" else "$ESC[$n~"
        return when (key) {
            Key.UP -> letter('A')
            Key.DOWN -> letter('B')
            Key.RIGHT -> letter('C')
            Key.LEFT -> letter('D')
            Key.HOME -> letter('H')
            Key.END -> letter('F')
            Key.PAGE_UP -> number(5, ctrl)
            Key.PAGE_DOWN -> number(6, ctrl)
            Key.INSERT -> number(2, false)
            Key.DELETE -> number(3)
            Key.BACKSPACE -> (if (alt) ESC else "") + (if (ctrl) "\b" else "\u007f")
            Key.TAB -> if (shift) "$ESC[Z" else "\t"
            // Umschalt+Enter ist in Claude Code eine neue Zeile, genau wie Alt+Enter
            Key.ENTER -> if (alt || (shift && !ctrl)) "$ESC\r" else "\r"
            Key.ESCAPE -> if (alt) ESC + ESC else ESC
            Key.F1 -> function('P')
            Key.F2 -> function('Q')
            Key.F3 -> function('R')
            Key.F4 -> function('S')
            Key.F5 -> number(15)
            Key.F6 -> number(17)
            Key.F7 -> number(18)
            Key.F8 -> number(19)
            Key.F9 -> number(20)
            Key.F10 -> number(21)
            Key.F11 -> number(23)
            Key.F12 -> number(24)
        }
    }

    /** Ein Zeichen mit Strg oder Alt. `null`: Dazu gibt es keine Taste im Terminal. */
    fun encode(code: Int, alt: Boolean, ctrl: Boolean): String? {
        val text = if (ctrl) (control(code) ?: return null).toString() else String(Character.toChars(code))
        return if (alt) ESC + text else text
    }

    private fun control(code: Int): Char? = when (code) {
        in 'a'.code..'z'.code -> (code - 96).toChar()
        in '@'.code..'_'.code -> (code - 64).toChar()
        ' '.code, '2'.code -> '\u0000'
        in '3'.code..'7'.code -> (code - '3'.code + 27).toChar()
        '8'.code, '?'.code -> '\u007f'
        '/'.code, '-'.code -> '\u001f'
        else -> null
    }
}

/** Fügt Text so ein, dass er nichts abschicken und nichts steuern kann */
internal object Paste {
    /** Ein ESC im Text könnte das Einfügen beenden, der Rest wäre dann getippt. Darum fallen Steuerzeichen weg, außer Zeile und Tabulator. */
    fun clean(raw: String): String {
        val text = raw.replace("\r\n", "\n").replace('\r', '\n')
        return if (text.none(::bad)) text else text.filterNot(::bad)
    }
    private fun bad(c: Char) = (c < ' ' && c != '\n' && c != '\t') || c in '\u007f'..'\u009f'
}

internal enum class Button(val code: Int) { LEFT(0), MIDDLE(1), RIGHT(2), NONE(3), WHEEL_UP(64), WHEEL_DOWN(65) }
internal enum class Press { DOWN, UP, MOVE }

/** Mausmeldungen, wie das Programm sie bestellt hat (`CoreMouseService.ts`). Spalte und Zeile zählen ab 0, [px] und [py] sind Pixel. */
internal object MouseReport {
    fun encode(mode: Mouse, coding: MouseCoding, button: Button, press: Press, col: Int, row: Int, px: Int = 0, py: Int = 0, shift: Boolean = false, alt: Boolean = false, ctrl: Boolean = false): String? {
        val wheel = button == Button.WHEEL_UP || button == Button.WHEEL_DOWN
        val wanted = when (mode) {
            Mouse.NONE -> false
            Mouse.X10 -> press == Press.DOWN && !wheel
            Mouse.PRESS -> press != Press.MOVE
            Mouse.DRAG -> press != Press.MOVE || button != Button.NONE
            Mouse.ANY -> true
        }
        if (!wanted || (button == Button.NONE && press != Press.MOVE)) return null
        val sgr = coding != MouseCoding.DEFAULT
        var code = if (press == Press.UP && !sgr) Button.NONE.code else button.code
        if (press == Press.MOVE) code += 32
        if (mode != Mouse.X10) code += (if (shift) 4 else 0) + (if (alt) 8 else 0) + (if (ctrl) 16 else 0)
        val end = if (press == Press.UP) 'm' else 'M'
        return when (coding) {
            MouseCoding.SGR -> "\u001b[<$code;${col + 1};${row + 1}$end"
            MouseCoding.SGR_PIXELS -> "\u001b[<$code;$px;$py$end"
            // Die alte Form steckt jede Zahl in ein Byte. Ab 128 wäre es kein gültiges UTF-8 mehr, die Leitung trägt aber nur Text.
            MouseCoding.DEFAULT -> if (code + 32 > 127 || col + 33 > 127 || row + 33 > 127) null else "\u001b[M${(code + 32).toChar()}${(col + 33).toChar()}${(row + 33).toChar()}"
        }
    }
}
