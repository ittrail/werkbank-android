package at.ittrail.werkbank.terminal.emu

/**
 * Eine Zelle sind drei Zahlen: Inhalt, Vordergrund, Hintergrund. Die Aufteilung der Bits ist die von xterm.js,
 * damit sich beide Puffer Zelle für Zelle vergleichen lassen.
 */
internal object Cell {
    const val SIZE = 3
    const val CODE = 0x1FFFFF
    /** Mehrere Zeichen in einer Zelle, der Text steht daneben in der Zeile */
    const val COMBINED = 0x200000
    const val HAS_CONTENT = 0x3FFFFF
    const val WIDTH_SHIFT = 22
    const val WIDTH = 3 shl WIDTH_SHIFT
    const val EMPTY = 1 shl WIDTH_SHIFT
}

internal object Color {
    const val MODE = 0x3000000
    const val DEFAULT = 0
    const val P16 = 0x1000000
    const val P256 = 0x2000000
    const val RGB = 0x3000000
    const val INDEX = 0xFF
    const val VALUE = 0xFFFFFF
}

/** Merkmale im Vordergrund-Wort */
internal object Fg {
    const val INVERSE = 0x4000000
    const val BOLD = 0x8000000
    const val UNDERLINE = 0x10000000
    const val BLINK = 0x20000000
    const val INVISIBLE = 0x40000000
    const val STRIKE = Int.MIN_VALUE
}

/** Merkmale im Hintergrund-Wort */
internal object Bg {
    const val ITALIC = 0x4000000
    const val DIM = 0x8000000
    const val EXTENDED = 0x10000000
    const val PROTECTED = 0x20000000
    const val OVERLINE = 0x40000000
}

internal object Underline {
    const val NONE = 0
    const val SINGLE = 1
    const val DOUBLE = 2
    const val CURLY = 3
    const val DOTTED = 4
    const val DASHED = 5
}

/** Ein Verweis aus OSC 8. Zellen mit demselben Objekt gehören zusammen. */
class Link internal constructor(val uri: String)

/** Seltenes, das nicht in die drei Zahlen passt. Unveränderlich, damit viele Zellen sich eines teilen. */
internal class Ext(val underline: Int, val color: Int, val link: Link?) {
    val empty: Boolean get() = underline == Underline.NONE && link == null

    companion object { val NONE = Ext(Underline.NONE, 0, null) }
}

/** Merkmale, mit denen als Nächstes geschrieben wird */
internal class Pen {
    var fg = 0
    var bg = 0
    var ext = Ext.NONE
        set(value) { field = value; bg = if (value.empty) bg and Bg.EXTENDED.inv() else bg or Bg.EXTENDED }

    /** Die Farbe allein ändert nicht, ob es Zusätze gibt: Ohne Unterstreichung ist sie nicht zu sehen */
    fun underlineColor(color: Int) { val flags = bg; ext = Ext(ext.underline, color, ext.link); bg = flags }

    fun reset() { fg = 0; bg = 0; ext = Ext.NONE }
}
