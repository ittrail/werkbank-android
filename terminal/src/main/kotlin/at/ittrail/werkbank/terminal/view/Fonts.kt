package at.ittrail.werkbank.terminal.view

import android.content.res.Resources
import android.graphics.Typeface
import android.graphics.fonts.Font
import android.graphics.fonts.FontFamily
import android.graphics.fonts.FontStyle
import at.ittrail.werkbank.terminal.R
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt

/** Cascadia Mono in vier Schnitten. Was ihr fehlt, kommt aus der Symbolschrift, der Rest vom System. */
internal object Fonts {
    const val BOLD = 1
    const val ITALIC = 2
    /** Vorschub, Ober- und Unterlänge der Schrift, bezogen auf die Schriftgröße */
    const val ADVANCE = 1200f / 2048f
    const val ASCENT = 1900f / 2048f
    const val DESCENT = 480f / 2048f

    @Volatile private var faces: List<Typeface>? = null

    fun faces(res: Resources): List<Typeface> = faces ?: synchronized(this) {
        faces ?: run {
            fun cut(id: Int, weight: Int, slant: Int) = Font.Builder(res, id).setWeight(weight).setSlant(slant).setFontVariationSettings("'wght' $weight").build()
            val up = FontStyle.FONT_SLANT_UPRIGHT
            val slanted = FontStyle.FONT_SLANT_ITALIC
            val mono = FontFamily.Builder(cut(R.font.cascadia_mono, 400, up)).addFont(cut(R.font.cascadia_mono, 700, up))
                .addFont(cut(R.font.cascadia_mono_italic, 400, slanted)).addFont(cut(R.font.cascadia_mono_italic, 700, slanted)).build()
            val symbols = FontFamily.Builder(Font.Builder(res, R.font.terminal_symbols).build()).build()
            List(4) { i ->
                Typeface.CustomFallbackBuilder(mono).addCustomFallback(symbols).setSystemFallback("monospace")
                    .setStyle(FontStyle(if (i and BOLD != 0) 700 else 400, if (i and ITALIC != 0) slanted else up)).build()
            }.also { faces = it }
        }
    }
}

/** Maße einer Zelle in Pixeln. Die Breite ist immer ganz, die Schrift wird passend dazu gewählt: So stoßen Kästchen lückenlos aneinander. */
internal class Metrics(wanted: Float) {
    val cellW: Int = maxOf(3, (wanted * Fonts.ADVANCE).roundToInt())
    val textSize: Float = cellW / Fonts.ADVANCE
    val cellH: Int
    val baseline: Int
    /** Dicke dünner Linien */
    val thin: Int = maxOf(1, (cellW / 8f).roundToInt())

    init {
        // Zeilenhöhe 1,15 wie am Desktop
        val high = ceil(textSize * (Fonts.ASCENT + Fonts.DESCENT))
        cellH = floor(high * 1.15f).toInt()
        baseline = ((cellH - high) / 2).roundToInt() + (textSize * Fonts.ASCENT).roundToInt()
    }
}
