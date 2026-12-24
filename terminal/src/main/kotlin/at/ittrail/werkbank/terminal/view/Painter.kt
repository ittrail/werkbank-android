package at.ittrail.werkbank.terminal.view

import android.content.res.Resources
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import androidx.core.graphics.withClip
import androidx.core.graphics.withTranslation
import at.ittrail.werkbank.terminal.TerminalLook
import at.ittrail.werkbank.terminal.emu.Bg
import at.ittrail.werkbank.terminal.emu.Boxes
import at.ittrail.werkbank.terminal.emu.Cell
import at.ittrail.werkbank.terminal.emu.Color
import at.ittrail.werkbank.terminal.emu.Contrast
import at.ittrail.werkbank.terminal.emu.Fg
import at.ittrail.werkbank.terminal.emu.Line
import at.ittrail.werkbank.terminal.emu.Palette
import at.ittrail.werkbank.terminal.emu.Underline
import kotlin.math.roundToInt

/** Was in einer Zeile hervorgehoben ist */
internal class Marks(val selected: IntRange?, val found: List<IntRange>, val now: IntRange?) {
    override fun equals(other: Any?) = other is Marks && selected == other.selected && found == other.found && now == other.now
    override fun hashCode() = (selected.hashCode() * 31 + found.hashCode()) * 31 + now.hashCode()
}

/** Zeichnet Zeilen. Farben wie im WebGL-Zeichner von xterm.js, samt Mindestkontrast. */
internal class Painter(res: Resources, val metrics: Metrics, private val palette: Palette, private val look: TerminalLook) {
    private val cw = metrics.cellW
    private val ch = metrics.cellH
    private val faces = Fonts.faces(res)
    private val text = Array(4) { i ->
        Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG or Paint.LINEAR_TEXT_FLAG).apply {
            typeface = faces[i]; textSize = metrics.textSize; hinting = Paint.HINTING_OFF
            // Sonst würden aus != und -> andere Zeichen
            fontFeatureSettings = "'liga' 0, 'calt' 0"
        }
    }
    private val fill = Paint()
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val path = Path()
    private val bounds = Rect()

    /** Wie ein Zeichen, das nicht aus Cascadia Mono kommt, in seine Zellen passt */
    private class Fit(val scale: Float, val x: Float)
    private val fits = Array(4) { HashMap<String, Fit>() }
    private val contrasts = HashMap<Long, Int>()

    private val run = CharArray(256)
    private var runLength = 0
    private var runAt = 0
    private var runStyle = 0
    private var runColor = 0

    /** [x] ohne eigenen Grund */
    private val none = -1

    fun row(canvas: Canvas, line: Line, cols: Int, marks: Marks?) {
        var from = 0
        var color = none
        for (x in 0..cols) {
            val c = if (x < cols) ground(line, x, marks) else none
            if (c == color) continue
            if (color != none) { fill.color = OPAQUE or color; canvas.drawRect(from * cw.toFloat(), 0f, x * cw.toFloat(), ch.toFloat(), fill) }
            from = x; color = c
        }
        runLength = 0
        var x = 0
        while (x < cols) {
            val content = line.content(x)
            val width = maxOf(1, content ushr Cell.WIDTH_SHIFT)
            val fg = line.fg(x)
            val bg = line.bg(x)
            val code = content and Cell.CODE
            val blank = content and Cell.COMBINED == 0 && (code == 0 || code == 32)
            if (!(blank && runLength == 0) || fg and DECORATED != 0 || bg and (Bg.EXTENDED or Bg.OVERLINE) != 0) {
                val style = (if (fg and Fg.BOLD != 0) Fonts.BOLD else 0) or (if (bg and Bg.ITALIC != 0) Fonts.ITALIC else 0)
                val c = ink(line, x, marks, content and Cell.COMBINED == 0 && ownColour(code))
                if (fg and Fg.INVISIBLE == 0) {
                    if (width == 1 && content and Cell.COMBINED == 0 && code < SIMPLE) letter(canvas, x, if (code == 0) ' ' else code.toChar(), style, c)
                    else { flush(canvas); if (!blank) glyph(canvas, line, x, width, code, content and Cell.COMBINED != 0, style, c) }
                } else flush(canvas)
                if (fg and DECORATED != 0 || bg and Bg.OVERLINE != 0) { flush(canvas); lines(canvas, line, x, width, c, ground(line, x, marks)) }
            }
            x += width
        }
        flush(canvas)
    }

    /** Ein Zeichen allein in fester Farbe, für die Schreibmarke */
    fun single(canvas: Canvas, line: Line, x: Int, color: Int) {
        val content = line.content(x)
        val code = content and Cell.CODE
        if (content and Cell.HAS_CONTENT == 0 || line.fg(x) and Fg.INVISIBLE != 0) return
        val style = (if (line.fg(x) and Fg.BOLD != 0) Fonts.BOLD else 0) or (if (line.bg(x) and Bg.ITALIC != 0) Fonts.ITALIC else 0)
        glyph(canvas, line, x, maxOf(1, content ushr Cell.WIDTH_SHIFT), code, content and Cell.COMBINED != 0, style, OPAQUE or color)
    }

    // Farben

    private fun plain(word: Int, bold: Boolean, fallback: Int): Int = when (word and Color.MODE) {
        Color.P16, Color.P256 -> (word and Color.INDEX).let { palette[if (bold && it < 8) it + 8 else it] }
        Color.RGB -> word and Color.VALUE
        else -> palette[fallback]
    }
    private fun ownGround(line: Line, x: Int): Int {
        val fg = line.fg(x)
        val bg = line.bg(x)
        return if (fg and Fg.INVERSE != 0) plain(fg, false, Palette.FOREGROUND) else if (bg and Color.MODE == 0) none else plain(bg, false, Palette.BACKGROUND)
    }
    private fun ground(line: Line, x: Int, marks: Marks?): Int {
        val own = ownGround(line, x)
        if (marks == null) return own
        if (marks.now != null && x in marks.now) return look.foundNow
        if (marks.selected != null && x in marks.selected) return if (own == none) look.selection else mix(own, look.selection)
        return if (marks.found.any { x in it }) look.found else own
    }
    private fun mix(a: Int, b: Int): Int = (((a shr 16 and 255) + (b shr 16 and 255)) / 2 shl 16) or (((a shr 8 and 255) + (b shr 8 and 255)) / 2 shl 8) or (((a and 255) + (b and 255)) / 2)

    private fun ink(line: Line, x: Int, marks: Marks?, own: Boolean): Int {
        if (marks?.now != null && x in marks.now) return OPAQUE or look.signInk
        val fg = line.fg(x)
        val bg = line.bg(x)
        val bold = fg and Fg.BOLD != 0
        val dim = bg and Bg.DIM != 0
        val c = if (fg and Fg.INVERSE != 0) plain(bg, bold, Palette.BACKGROUND) else plain(fg, bold, Palette.FOREGROUND)
        if (!own) {
            val g = ground(line, x, marks).let { if (it == none) palette[Palette.BACKGROUND] else it }
            val key = (g.toLong() shl 25) or (c.toLong() shl 1) or (if (dim) 1 else 0)
            if (contrasts.size > 4096) contrasts.clear()
            val better = contrasts.getOrPut(key) { Contrast.ensure(g, c, if (dim) MIN_CONTRAST / 2 else MIN_CONTRAST) }
            if (better != c) return OPAQUE or better
        }
        return if (dim) HALF or c else OPAQUE or c
    }
    /** Linien, Blöcke und Pfeilspitzen gehören zum Bild, nicht zum Text: Sie behalten ihre Farbe */
    private fun ownColour(code: Int): Boolean = code in 0x2500..0x259F || code in 0xE0A4..0xE0D6

    // Zeichen

    private fun letter(canvas: Canvas, x: Int, c: Char, style: Int, color: Int) {
        if (runLength > 0 && (c != ' ' && (style != runStyle || color != runColor) || runLength == run.size)) flush(canvas)
        if (runLength == 0) { if (c == ' ') return; runAt = x; runStyle = style; runColor = color }
        run[runLength++] = c
    }
    private fun flush(canvas: Canvas) {
        while (runLength > 0 && run[runLength - 1] == ' ') runLength--
        if (runLength == 0) return
        val p = text[runStyle]
        p.color = runColor
        canvas.drawText(run, 0, runLength, runAt * cw.toFloat(), metrics.baseline.toFloat(), p)
        runLength = 0
    }

    private fun glyph(canvas: Canvas, line: Line, x: Int, width: Int, code: Int, combined: Boolean, style: Int, color: Int) {
        val left = x * cw
        if (!combined && drawn(canvas, code, left, color)) return
        val s = line.text(x)
        val p = text[style]
        p.color = color
        val fit = fits[style].getOrPut(s) { fit(s, width, p) }
        if (fit.scale == 1f) { canvas.drawText(s, left + fit.x, metrics.baseline.toFloat(), p); return }
        // Verkleinert wird um die Mitte der Großbuchstaben, sonst säße das Zeichen zu tief
        val middle = metrics.baseline - metrics.textSize * 0.35f
        canvas.withTranslation(left + fit.x, middle) { scale(fit.scale, fit.scale); drawText(s, 0f, metrics.baseline - middle, p) }
    }
    /** Die Breite legt der Emulator fest, nicht die Schrift. Entscheidend ist, was man sieht, nicht der Vorschub. */
    private fun fit(s: String, width: Int, p: Paint): Fit {
        val room = (width * cw).toFloat()
        val advance = p.measureText(s)
        if (kotlin.math.abs(advance - room) < 1f) return Fit(1f, 0f)
        p.getTextBounds(s, 0, s.length, bounds)
        val wide = maxOf(1, bounds.width()).toFloat()
        val scale = minOf(1f, room * 1.06f / wide, ch * 0.96f / maxOf(1, bounds.height()))
        return Fit(scale, room / 2 - (bounds.left + wide / 2) * scale)
    }

    private fun drawn(canvas: Canvas, code: Int, left: Int, color: Int): Boolean {
        if (code in 0x2500..0x259F) {
            fill.color = color
            val shade = Boxes.shade(code)
            if (shade > 0) {
                fill.alpha = (fill.alpha * shade).roundToInt()
                canvas.drawRect(left.toFloat(), 0f, (left + cw).toFloat(), ch.toFloat(), fill)
                return true
            }
            val rects = Boxes.rects(code, cw, ch, metrics.thin)
            if (rects != null) {
                for (i in rects.indices step 4) canvas.drawRect((left + rects[i]).toFloat(), rects[i + 1].toFloat(), (left + rects[i + 2]).toFloat(), rects[i + 3].toFloat(), fill)
                return true
            }
            curve(code, left)
            stroke.color = color; stroke.strokeWidth = metrics.thin.toFloat()
            canvas.withClip(left, 0, left + cw, ch) { drawPath(path, stroke) }
            return true
        }
        if (code in 0x2800..0x28FF) {
            // Blindenschrift dient als Ladeanzeige und für Diagramme: acht Punkte
            fill.color = color
            val r = minOf(cw / 4f, ch / 8f) * 0.72f
            fill.isAntiAlias = true
            for (i in 0 until 8) if (code shr i and 1 != 0) {
                val col = if (i < 6) i / 3 else i - 6
                val row = if (i < 6) i % 3 else 3
                canvas.drawCircle(left + cw * (0.25f + col * 0.5f), ch * (0.125f + row * 0.25f), r, fill)
            }
            fill.isAntiAlias = false
            return true
        }
        if (code in 0xE0B0..0xE0B3) {
            val right = code >= 0xE0B2
            val a = (if (right) left + cw else left).toFloat()
            val b = (if (right) left else left + cw).toFloat()
            path.rewind(); path.moveTo(a, 0f); path.lineTo(b, ch / 2f); path.lineTo(a, ch.toFloat())
            if (code and 1 == 0) { path.close(); fill.color = color; fill.isAntiAlias = true; canvas.drawPath(path, fill); fill.isAntiAlias = false }
            else { stroke.color = color; stroke.strokeWidth = metrics.thin.toFloat(); canvas.drawPath(path, stroke) }
            return true
        }
        return false
    }
    /** Runde Ecken und Schrägen. Die Enden sitzen genau auf den dünnen Linien der Nachbarn. */
    private fun curve(code: Int, left: Int) {
        val t = metrics.thin
        val cx = left + (cw - t) / 2 + t / 2f
        val cy = (ch - t) / 2 + t / 2f
        val r = minOf(cw, ch) / 2f
        path.rewind()
        when (code) {
            0x256D -> { path.moveTo(cx, ch.toFloat()); path.lineTo(cx, cy + r); path.quadTo(cx, cy, cx + r, cy); path.lineTo((left + cw).toFloat(), cy) }
            0x256E -> { path.moveTo(cx, ch.toFloat()); path.lineTo(cx, cy + r); path.quadTo(cx, cy, cx - r, cy); path.lineTo(left.toFloat(), cy) }
            0x256F -> { path.moveTo(cx, 0f); path.lineTo(cx, cy - r); path.quadTo(cx, cy, cx - r, cy); path.lineTo(left.toFloat(), cy) }
            0x2570 -> { path.moveTo(cx, 0f); path.lineTo(cx, cy - r); path.quadTo(cx, cy, cx + r, cy); path.lineTo((left + cw).toFloat(), cy) }
            else -> {
                if (code != 0x2572) { path.moveTo((left + cw).toFloat(), 0f); path.lineTo(left.toFloat(), ch.toFloat()) }
                if (code != 0x2571) { path.moveTo(left.toFloat(), 0f); path.lineTo((left + cw).toFloat(), ch.toFloat()) }
            }
        }
    }

    // Unter-, Durch- und Überstreichen

    private fun lines(canvas: Canvas, line: Line, x: Int, width: Int, color: Int, ground: Int) {
        val left = (x * cw).toFloat()
        val right = ((x + width) * cw).toFloat()
        val t = maxOf(1, cw / 10)
        fill.color = color
        if (line.fg(x) and Fg.STRIKE != 0) { val y = (metrics.baseline - metrics.textSize * 0.28f).roundToInt(); canvas.drawRect(left, y.toFloat(), right, (y + t).toFloat(), fill) }
        if (line.bg(x) and Bg.OVERLINE != 0) canvas.drawRect(left, 0f, right, t.toFloat(), fill)
        if (line.fg(x) and Fg.UNDERLINE == 0) return
        val ext = line.ext(x)
        if (ext.color and Color.MODE != 0) fill.color = OPAQUE or Contrast.ensure(if (ground == none) palette[Palette.BACKGROUND] else ground, plain(ext.color, false, Palette.FOREGROUND), 3.0)
        val y = minOf(metrics.baseline + maxOf(2, (metrics.textSize * 0.1f).roundToInt()), ch - t)
        when (ext.underline) {
            Underline.DOUBLE -> { val lower = minOf(y + 2 * t, ch - t); canvas.drawRect(left, y.toFloat(), right, (y + t).toFloat(), fill); canvas.drawRect(left, lower.toFloat(), right, (lower + t).toFloat(), fill) }
            Underline.DOTTED -> { var a = left; while (a < right) { canvas.drawRect(a, y.toFloat(), minOf(a + t, right), (y + t).toFloat(), fill); a += 2 * t } }
            Underline.DASHED -> for (i in 0 until width) { val a = left + i * cw; canvas.drawRect(a, y.toFloat(), a + cw * 0.6f, (y + t).toFloat(), fill) }
            Underline.CURLY -> {
                val high = maxOf(2f, minOf(cw / 5f, ch - t - y.toFloat() + cw / 10f))
                path.rewind(); path.moveTo(left, y.toFloat())
                for (i in 0 until width) { path.rQuadTo(cw / 4f, high * 1.4f, cw / 2f, 0f); path.rQuadTo(cw / 4f, -high * 1.4f, cw / 2f, 0f) }
                stroke.color = fill.color; stroke.strokeWidth = t.toFloat()
                canvas.drawPath(path, stroke)
            }
            else -> canvas.drawRect(left, y.toFloat(), right, (y + t).toFloat(), fill)
        }
    }

    companion object {
        const val OPAQUE = 0xFF shl 24
        private const val HALF = 0x80 shl 24
        private const val MIN_CONTRAST = 4.5
        private const val DECORATED = Fg.UNDERLINE or Fg.STRIKE
        /** Bis hier hat Cascadia Mono fast alles, und jedes Zeichen ist genau eine Zelle breit */
        private const val SIMPLE = 0x180
    }
}
