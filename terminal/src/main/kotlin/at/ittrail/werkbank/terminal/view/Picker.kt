package at.ittrail.werkbank.terminal.view

import android.content.Intent
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.view.ActionMode
import android.view.Menu
import android.view.MenuItem
import android.view.View
import at.ittrail.werkbank.terminal.R
import at.ittrail.werkbank.terminal.TerminalLook
import at.ittrail.werkbank.terminal.TerminalState
import at.ittrail.werkbank.terminal.emu.Range
import at.ittrail.werkbank.terminal.emu.Spot
import at.ittrail.werkbank.terminal.emu.Text
import kotlin.concurrent.withLock
import kotlin.math.hypot

/** Auswahl mit zwei Griffen und der schwebenden Leiste von Android */
internal class Picker(private val view: TerminalView, private val state: TerminalState) {
    private val engine = state.engine
    var range: Range? = null
        private set
    private var layout = 0
    private var bar: ActionMode? = null
    /** Der Griff, der beim Ziehen stehen bleibt */
    private var fixed: Spot? = null
    val dragging: Boolean get() = fixed != null
    private var withHandles = true

    /** Hervorhebungen einer Zeile, `null` wenn keine */
    fun marks(line: Long, cols: Int): Marks? {
        val selected = range?.cols(line, cols)
        val search = state.search
        var found = emptyList<IntRange>()
        var now: IntRange? = null
        if (search != null && search.done && search.hits.isNotEmpty() && search.layout == engine.emu.layout) {
            // Die Funde liegen in der Reihenfolge der Zeilen: den ersten suchen, der hier noch reicht
            var low = 0
            var high = search.hits.size
            while (low < high) { val m = (low + high) / 2; if (search.hits[m].to.line < line) low = m + 1 else high = m }
            var i = low
            while (i < search.hits.size && search.hits[i].from.line <= line) {
                search.hits[i].cols(line, cols)?.let { if (i == search.at) now = it else found = found + listOf(it) }
                i++
            }
        }
        return if (selected == null && now == null && found.isEmpty()) null else Marks(selected, found, now)
    }

    fun select(next: Range?, handles: Boolean = true) {
        range = next
        withHandles = handles
        layout = engine.emu.layout
        if (next == null) clear() else view.invalidate()
    }
    fun clear() {
        val had = range != null
        range = null; fixed = null
        bar?.finish(); bar = null
        if (had) view.invalidate()
    }
    /** Der Text ist umgebrochen, die Stellen stimmen nicht mehr. Kommt mitten im Zeichnen. */
    fun layoutChanged() { if (range != null && layout != engine.emu.layout) { range = null; view.post { clear() } } }

    fun text(): String = engine.lock.withLock { range?.let { Text.copy(engine.emu.screen, it) } }.orEmpty()
    fun copy() { view.copy(text()); clear() }
    fun all() = engine.lock.withLock {
        val s = engine.emu.screen
        var last = s.lines.size - 1
        while (last > 0 && s.lines[last].trimmedLength() == 0) last--
        select(Range(Spot(s.lines.trimmed, 0), Spot(last + s.lines.trimmed, engine.emu.cols)))
    }

    // Griffe

    private val radius = 9 * view.resources.displayMetrics.density
    private val reach = 24 * view.resources.displayMetrics.density
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val path = Path()
    private val cell = Rect()

    /** Mitte des Griffs. Der vordere hängt links unter dem ersten Zeichen, der hintere rechts unter dem letzten. */
    private inline fun <T> handle(end: Boolean, use: (Float, Float) -> T): T? {
        val r = range ?: return null
        val spot = if (end) r.to else r.from
        view.place(spot, engine.emu.screen.lines.trimmed, cell)
        return use(cell.left + (if (end) radius else -radius), cell.bottom + radius)
    }
    fun draw(canvas: Canvas) {
        if (range == null || !withHandles) return
        paint.color = Painter.OPAQUE or TerminalLook.day().handle
        for (end in booleanArrayOf(false, true)) handle(end) { x, y ->
            path.rewind()
            path.addCircle(x, y, radius, Path.Direction.CW)
            // Die Ecke zeigt auf das Zeichen
            if (end) path.addRect(x - radius, y - radius, x, y, Path.Direction.CW) else path.addRect(x, y - radius, x + radius, y, Path.Direction.CW)
            canvas.drawPath(path, paint)
        }
    }

    /** Liegt der Finger auf einem Griff, zieht er ihn ab jetzt */
    fun grab(x: Float, y: Float): Boolean {
        val r = range ?: return false
        if (!withHandles) return false
        fun near(end: Boolean) = engine.lock.withLock { handle(end) { hx, hy -> hypot(hx - x, hy - y) } } ?: Float.MAX_VALUE
        val a = near(false)
        val b = near(true)
        if (minOf(a, b) > reach) return false
        fixed = if (b <= a) r.from else r.to
        lift = view.linePixels / 2 + radius
        nudge = if (b <= a) -radius - cell.width() / 2f else radius + cell.width() / 2f
        bar?.finish(); bar = null
        return true
    }
    /** Der Finger liegt unter dem Zeichen, gemeint ist die Zeile darüber */
    private var lift = 0f
    private var nudge = 0f
    /** Weiterziehen nach langem Drücken: Es bleibt das ganze Wort */
    fun extendFrom(word: Range) { whole = word; fixed = word.from; lift = 0f; nudge = 0f }
    private var whole: Range? = null

    fun drag(x: Float, y: Float) {
        val from = fixed ?: return
        engine.lock.withLock {
            val emu = engine.emu
            val spot = view.spotAt(x + nudge, y - lift, emu.screen, emu.cols)
            val w = whole
            range = if (w != null) {
                if (spot < w.from) Range(spot, w.to) else if (spot >= w.to) Range(w.from, Spot(spot.line, spot.col + 1)) else w
            } else if (spot < from) Range(spot, from) else Range(from, Spot(spot.line, spot.col + 1))
        }
        view.invalidate()
    }
    fun drop() { fixed = null; whole = null; if (range != null) showBar() }

    // Leiste

    fun moved() { bar?.invalidateContentRect() }
    fun showBar() {
        if (range == null) return
        bar?.let { it.invalidate(); it.invalidateContentRect(); return }
        bar = view.startActionMode(object : ActionMode.Callback2() {
            override fun onCreateActionMode(mode: ActionMode, menu: Menu): Boolean {
                fun add(id: Int, text: Int, order: Int) = menu.add(Menu.NONE, id, order, text).setShowAsAction(MenuItem.SHOW_AS_ACTION_IF_ROOM)
                add(COPY, R.string.terminal_copy, 0)
                if (state.open) add(PASTE, R.string.terminal_paste, 1)
                add(ALL, R.string.terminal_select_all, 2)
                add(SHARE, R.string.terminal_share, 3)
                return true
            }
            override fun onPrepareActionMode(mode: ActionMode, menu: Menu): Boolean = false
            override fun onActionItemClicked(mode: ActionMode, item: MenuItem): Boolean {
                when (item.itemId) {
                    COPY -> copy()
                    PASTE -> { clear(); view.paste() }
                    ALL -> { all(); mode.invalidateContentRect() }
                    SHARE -> { val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text()); clear(); view.context.startActivity(Intent.createChooser(send, null)) }
                }
                return true
            }
            override fun onDestroyActionMode(mode: ActionMode) { bar = null }
            override fun onGetContentRect(mode: ActionMode, v: View, out: Rect) {
                val r = range ?: return super.onGetContentRect(mode, v, out)
                engine.lock.withLock {
                    val trimmed = engine.emu.screen.lines.trimmed
                    view.place(r.from, trimmed, out)
                    view.place(r.to, trimmed, cell)
                }
                if (r.from.line != r.to.line) { out.left = 0; out.right = v.width } else { out.right = cell.left }
                out.top = out.top.coerceIn(0, v.height); out.bottom = (cell.bottom + 2 * radius.toInt()).coerceIn(out.top, v.height)
            }
        }, ActionMode.TYPE_FLOATING)
    }

    private companion object { const val COPY = 1; const val PASTE = 2; const val ALL = 3; const val SHARE = 4 }
}
