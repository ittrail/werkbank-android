package at.ittrail.werkbank.terminal.view

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.content.res.Configuration
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RenderNode
import android.net.Uri
import android.os.SystemClock
import android.util.TypedValue
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.PointerIcon
import android.view.View
import android.view.accessibility.AccessibilityNodeProvider
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import android.view.inputmethod.InputMethodManager
import android.widget.OverScroller
import androidx.core.graphics.withTranslation
import at.ittrail.werkbank.terminal.TerminalLook
import at.ittrail.werkbank.terminal.TerminalState
import at.ittrail.werkbank.terminal.emu.Button
import at.ittrail.werkbank.terminal.emu.Cell
import at.ittrail.werkbank.terminal.emu.CursorShape
import at.ittrail.werkbank.terminal.emu.Emulator
import at.ittrail.werkbank.terminal.emu.Key
import at.ittrail.werkbank.terminal.emu.Line
import at.ittrail.werkbank.terminal.emu.Mouse
import at.ittrail.werkbank.terminal.emu.MouseReport
import at.ittrail.werkbank.terminal.emu.Palette
import at.ittrail.werkbank.terminal.emu.Press
import at.ittrail.werkbank.terminal.emu.Question
import at.ittrail.werkbank.terminal.emu.Range
import at.ittrail.werkbank.terminal.emu.Screen
import at.ittrail.werkbank.terminal.emu.Spot
import at.ittrail.werkbank.terminal.emu.Text
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.withLock
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt

/** Was die Ansicht nach außen meldet */
internal interface Outside {
    fun link(uri: String)
    fun image(uri: Uri)
    val takesImages: Boolean
    fun fontSize(size: Float)
    /** Strg der Tastenleiste ist verbraucht */
    fun ctrlUsed()
    /** Rollstand hat sich geändert */
    fun scrolled(away: Boolean)
}

/**
 * Zeigt ein Terminal und nimmt Eingaben an.
 *
 * Alles rechnet in Bildpunkten des unverkleinerten Inhalts: Zeile n des Puffers liegt bei n mal Zeilenhöhe. Zu sehen ist das untere Ende,
 * [scroll] sagt, wie weit darüber. Jede Zeile ist einmal aufgezeichnet und wird nur neu gezeichnet, wenn sich an ihr etwas ändert.
 */
@SuppressLint("ViewConstructor")
internal class TerminalView(context: Context, private val state: TerminalState, internal var outside: Outside) : View(context) {
    private val engine = state.engine
    private val density = resources.displayMetrics.density
    private val pad = (6 * density).roundToInt()

    private var look = TerminalLook.day()
    /** Eingestellte Schriftgröße, wie die App sie kennt */
    private var fontSize = 0f
    private var metrics = Metrics(20f)
    private var painter: Painter? = null

    internal val typing = Typing(this, state)
    internal val picker = Picker(this, state)
    private val touch = Touch(this, state)
    private val reader = Reader(this, state)

    init {
        isFocusable = true
        isFocusableInTouchMode = true
        defaultFocusHighlightEnabled = false
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_YES
        importantForAutofill = IMPORTANT_FOR_AUTOFILL_NO
        isVerticalScrollBarEnabled = false
    }

    fun setup(look: TerminalLook, size: Float) {
        val fresh = look !== this.look || painter == null
        this.look = look
        if (fresh) engine.lock.withLock { engine.emu.palette.theme(look.ansi, look.foreground, look.background, look.cursor) }
        if (size != fontSize || fresh) { fontSize = size; measureFont() }
    }
    private fun measureFont() {
        metrics = Metrics(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, fontSize, resources.displayMetrics))
        painter = Painter(resources, metrics, engine.emu.palette, look)
        rows.clear(); shown.clear()
        fitNow()
        invalidate()
    }
    override fun onConfigurationChanged(newConfig: Configuration) { super.onConfigurationChanged(newConfig); measureFont() }

    override fun onAttachedToWindow() { super.onAttachedToWindow(); state.view = this }
    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        if (state.view === this) state.view = null
        removeCallbacks(blink); removeCallbacks(refit); removeCallbacks(redraw); reader.stop()
        picker.clear()
        rows.values.forEach { it.node.discardDisplayList() }
        rows.clear(); shown.clear()
    }

    // Größe

    private val room: Int get() = width - 2 * pad
    private var fitted = false
    private val refit = Runnable(::fitNow)

    override fun onSizeChanged(w: Int, h: Int, oldW: Int, oldH: Int) {
        super.onSizeChanged(w, h, oldW, oldH)
        removeCallbacks(refit)
        // Geht die Tastatur auf, ändert sich die Höhe mit jedem Bild. Solange rückt der Inhalt nur mit, neu eingepasst wird danach.
        if (!fitted || w != oldW) fitNow() else postDelayed(refit, SETTLE)
        picker.moved()
    }
    private fun fitNow() {
        if (room < metrics.cellW * 2 || height < metrics.cellH * 2) return
        val cols = room / metrics.cellW
        val rows = height / metrics.cellH
        val (hadCols, hadRows) = engine.lock.withLock { engine.emu.cols to engine.emu.rows }
        if (fitted && !state.isForeign && cols == hadCols && rows != hadRows) { heldUntil = now() + HOLD; heldOutputs = engine.outputs }
        fitted = true
        state.fit(cols, rows)
    }
    /** Jemand anderes bestimmt die Größe, oder nicht mehr */
    fun sizeChanged() { zoom = 1f; chosen = false; panX = 0f; follow = !asking; invalidate() }

    /** Claude fragt etwas. Steht das Bild eines anderen Geräts dafür zu klein da, ist es solange in der eingestellten Schrift zu sehen, von links an und unten bei der Frage. */
    var asking = false
        set(on) { if (on == field) return; field = on; if (!on) askedUntil = now(); if (!chosen) { panX = 0f; follow = !on && writing }; invalidate() }
    private var askedUntil = 0L
    /** Eben standen hier noch die Antworttasten. Der nächste ungeduldige Tipp gilt ihnen und soll nicht die Tastatur aufmachen. */
    val stray: Boolean get() = now() - askedUntil < STRAY
    /** Die Tastatur steht offen. Auch dann gilt die eingestellte Schrift, sonst läse man kaum, was man tippt; zu sehen ist die Stelle um die Schreibmarke. */
    var writing = false
        set(on) { if (on == field) return; field = on; if (!chosen && !asking) { panX = 0f; follow = on }; invalidate() }
    /** Wer selbst eine Größe wählt, behält sie */
    private var chosen = false

    /** Verkleinerung, bis das Bild eines anderen Geräts in die Breite passt, bei Programmen über den ganzen Schirm auch in die Höhe. Unlesbar klein wird es dabei nie: Was dann übersteht, lässt sich schieben. */
    private fun shrink(emu: Emulator): Float {
        if (!state.isForeign) return 1f
        val wide = room / (emu.cols * metrics.cellW).toFloat()
        val high = if (emu.onAlternate) height / (emu.rows * metrics.cellH).toFloat() else 1f
        return maxOf(minOf(1f, wide, high), minOf(1f, MIN_FONT / fontSize))
    }

    // Bild

    /** Eine gezeichnete Zeile und wofür sie gilt */
    private class Row { val node = RenderNode("zeile"); var line: Line? = null; var version = 0; var cols = 0; var palette = 0; var marks: Marks? = null }
    private class Shown(val row: Row, val y: Float)

    private val rows = HashMap<Long, Row>()
    private val shown = ArrayList<Shown>()
    private var pending = AtomicBoolean()

    /** Punkte über dem unteren Ende */
    var scroll = 0f
        private set
    private var maxScroll = 0f
    private var lastEnd = 0L
    private var lastLayout = 0
    /** Oberer Rand des sichtbaren Ausschnitts */
    private var top = 0f
    /** In Ruhe am Ende steht oben keine angeschnittene Zeile, dort bleibt ein Rest frei. Beim Rollen gehört das Anschneiden dazu. */
    private val spare: Float get() { val over = top % metrics.cellH; return if (scroll > 0 || over < 1) 0f else metrics.cellH - over }
    /** Zeile des Puffers [y] Punkte unter dem oberen Rand. Der kleine Zuschlag fängt Rundungsreste bei verkleinerten Bildern ab. */
    private fun rowAt(y: Float) = floor((maxOf(y, spare) + top) / metrics.cellH + 0.01f).toInt()
    private var scale = 1f
    /** Zwei Finger vergrößern ein fremdes Bild wieder. Ist es breiter als die Ansicht, lässt es sich seitlich schieben. */
    private var zoom = 1f
    private var panX = 0f
    /** Beim nächsten Bild muss die Schreibmarke zu sehen sein: Es wurde getippt */
    private var follow = false
    /** So viele Punkte des fremden Bildschirms liegen über unserem Rand */
    private var hidden = 0f
    /** Während die Finger die Schriftgröße ziehen, wird das Bild nur gestreckt */
    private var pinch = 1f

    private var heldUntil = 0L
    private var heldOutputs = 0
    private var halfSince = 0L
    private var halfFrame = -1
    private val redraw = Runnable(::invalidate)

    private fun now() = SystemClock.uptimeMillis()
    val reducedMotion: Boolean get() = !ValueAnimator.areAnimatorsEnabled()

    /** Kommt vom Arbeiter. Mehrere Stücke bis zum nächsten Bild ergeben eine Zeichnung. */
    fun outputChanged() { if (isShownNow && !pending.getAndSet(true)) postInvalidateOnAnimation() }
    fun marksChanged() = invalidate()
    @Volatile private var isShownNow = false
    override fun onVisibilityAggregated(isVisible: Boolean) {
        super.onVisibilityAggregated(isVisible)
        isShownNow = isVisible
        if (isVisible) { invalidate(); state.visible() } else { scroller.forceFinished(true); removeCallbacks(redraw) }
        restartBlink()
    }

    /** Halb Gezeichnetes bleibt verborgen: Solange das Programm ein Bild aufbaut oder nach einem Größenwechsel neu zeichnet, steht das letzte. */
    private fun holding(emu: Emulator, recorded: Boolean): Boolean {
        if (shown.isEmpty() || recorded && shown.any { !it.row.node.hasDisplayList() }) return false
        val t = now()
        if (t < heldUntil) {
            if (engine.outputs == heldOutputs || t - engine.outputAt < 40 && engine.outputAt != 0L) { later(30); return true }
            heldUntil = 0
        }
        if (!emu.synchronized) return false
        if (halfFrame != engine.frames) { halfFrame = engine.frames; halfSince = t }
        if (t - halfSince >= MAX_HALF) return false
        engine.wantFrame(); later(MAX_HALF)
        return true
    }
    private fun later(ms: Long) { removeCallbacks(redraw); postDelayed(redraw, ms) }

    override fun onDraw(canvas: Canvas) {
        pending.set(false)
        // Nicht drawColor: In Compose ist die Fläche nicht auf die Ansicht begrenzt
        fill.style = Paint.Style.FILL; fill.color = Painter.OPAQUE or engine.emu.palette[Palette.BACKGROUND]
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), fill)
        val painter = painter ?: return
        engine.lock.withLock {
            val emu = engine.emu
            val hold = engine.catchingUp || holding(emu, canvas.isHardwareAccelerated)
            if (!hold) arrange(emu, painter, canvas.isHardwareAccelerated)
            val k = scale * pinch
            canvas.save()
            canvas.translate(pad - panX, 0f)
            if (pinch != 1f) canvas.scale(pinch, pinch, 0f, height.toFloat())
            canvas.scale(scale, scale)
            // Gehalten wird vom unteren Rand aus, denn dort schreibt das Programm
            val shift = if (hold) height / scale - heldHeight else 0f
            if (shift != 0f) canvas.translate(0f, shift)
            for (s in shown) {
                canvas.withTranslation(0f, s.y) { if (isHardwareAccelerated) drawRenderNode(s.row.node) else s.row.line?.let { painter.row(this, it, emu.cols, s.row.marks) } }
            }
            if (!hold) { cursor(canvas, emu, painter); engine.painted() }
            canvas.restore()
            if (!hold && k > 0) picker.draw(canvas)
            if (!hold && asked != engine.outputs) { asked = engine.outputs; state.painted(Question.of(emu)) }
            if (!hold) { announce(emu); state.blank = blank(emu) }
        }
    }
    /** So viele Bildpunkte sind unter der letzten beschriebenen Zeile frei */
    private fun blank(emu: Emulator): Int {
        val s = emu.screen; var y = emu.rows - 1
        while (y > s.y && s.line(y).trimmedLength() == 0) y--
        return (height - ((s.base + y + 1) * metrics.cellH - top) * scale).toInt().coerceAtLeast(0)
    }
    private var heldHeight = 0f
    /** Bis zu dieser Ausgabe ist nachgesehen, welche Frage dasteht */
    private var asked = -1

    /** Ordnet an, was zu sehen ist, und zeichnet geänderte Zeilen neu auf */
    private fun arrange(emu: Emulator, painter: Painter, record: Boolean) {
        val s = emu.screen
        val ch = metrics.cellH
        scale = shrink(emu).let { if (chosen) minOf(maxOf(1f, it), it * zoom) else if ((asking || writing) && it * fontSize < READABLE) 1f else it }
        val cw = metrics.cellW * scale; val at = s.x * cw
        if (follow) { follow = false; if (!emu.cursorHidden && (at < panX || at > panX + room - 4 * cw)) panX = at - room * 0.6f }
        panX = panX.coerceIn(0f, maxOf(0f, emu.cols * cw - room))
        val seen = height / scale
        var end = (s.base + emu.rows) * ch.toFloat()
        // Wird die Ansicht niedriger, bevor neu eingepasst ist, fallen zuerst leere Zeilen unter der Schreibmarke weg, wie danach auch.
        // Bestimmt der PC die Größe, ist sein Bildschirm oft höher als unserer: Eine Frage darin soll dastehen und nicht das Leere darunter.
        end -= (emu.rows * ch - seen).coerceIn(0f, (if (state.isForeign) s.freeBelow() else (emu.rows - 1 - s.y).coerceAtLeast(0)) * ch.toFloat())

        val was = maxScroll
        maxScroll = maxOf(0f, end - seen)
        hidden = if (state.isForeign) maxOf(0f, end - seen - s.base * ch) else 0f
        val endLine = s.lines.trimmed + s.base
        if (emu.layout != lastLayout) { scroll = if (was > 0) scroll / was * maxScroll else 0f; lastLayout = emu.layout; picker.layoutChanged() }
        // Wer oben liest, dem läuft der Text nicht davon
        else if (scroll > 0 && endLine != lastEnd) scroll += (endLine - lastEnd) * ch
        lastEnd = endLine
        scroll = scroll.coerceIn(0f, maxScroll)
        top = maxOf(0f, end - seen - scroll)

        shown.clear()
        heldHeight = seen
        val first = rowAt(0f)
        val last = minOf(ceil((top + seen) / ch).toInt(), s.lines.size) - 1
        for (i in first..last) {
            val n = i + s.lines.trimmed
            val line = s.lines[i]
            val row = rows.getOrPut(n) { Row() }
            val marks = picker.marks(n, emu.cols)
            // Android wirft die Aufzeichnung weg, sobald eine Zeile in einem Bild nicht vorkommt oder die App in den Hintergrund geht
            val stale = !row.node.hasDisplayList() || row.line !== line || row.version != line.version || row.cols != emu.cols || row.palette != emu.palette.version || row.marks != marks
            row.line = line; row.marks = marks
            if (record && stale) {
                row.version = line.version; row.cols = emu.cols; row.palette = emu.palette.version
                row.node.setPosition(0, 0, emu.cols * metrics.cellW, ch)
                val c = row.node.beginRecording()
                try { painter.row(c, line, emu.cols, marks) } finally { row.node.endRecording() }
            } else if (stale) row.version = -1
            shown.add(Shown(row, i * ch - top))
        }
        if (rows.size > shown.size * 3 + 8) {
            val from = first + s.lines.trimmed - shown.size
            val to = last + s.lines.trimmed + shown.size
            rows.entries.removeAll { (n, row) -> (n < from || n > to).also { if (it) row.node.discardDisplayList() } }
        }
        val up = scroll > ch
        if (up != wasUp) { wasUp = up; post { outside.scrolled(up) } }
    }
    private var wasUp = false

    // Schreibmarke

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private var blinkOn = true
    private var typedAt = 0L
    private val blink = object : Runnable { override fun run() { blinkOn = !blinkOn; invalidate(); if (now() - typedAt < BLINK_FOR) postDelayed(this, BLINK) else blinkOn = true } }
    /** Blinkt nur, solange jemand davor sitzt: Sonst weckte die Marke das Gerät zweimal in der Sekunde */
    private fun restartBlink() {
        removeCallbacks(blink); blinkOn = true
        if (isShownNow && isFocused && hasWindowFocus() && !reducedMotion && engine.emu.cursorBlink && !engine.emu.cursorHidden) postDelayed(blink, BLINK)
    }
    /** Es wurde getippt */
    fun touched() { typedAt = now(); follow = true; restartBlink() }

    private fun cursor(canvas: Canvas, emu: Emulator, painter: Painter) {
        val s = emu.screen
        val x = minOf(s.x, emu.cols - 1)
        val cw = metrics.cellW.toFloat()
        val ch = metrics.cellH.toFloat()
        val left = x * cw
        val y = (s.base + s.y) * ch - top
        val held = typing.held
        if (held.isNotEmpty()) { pending(canvas, held, left, y, emu.cols * cw); return }
        if (emu.cursorHidden || state.endCode != null) return
        val line = s.line(s.y)
        val color = Painter.OPAQUE or emu.palette[Palette.CURSOR]
        val wide = if (line.width(x) == 2) 2 * cw else cw
        val thin = maxOf(1f, 1.5f * density)
        fill.color = color
        if (!isFocused || !hasWindowFocus()) {
            fill.style = Paint.Style.STROKE; fill.strokeWidth = thin
            canvas.drawRect(left + thin / 2, y + thin / 2, left + wide - thin / 2, y + ch - thin / 2, fill)
            fill.style = Paint.Style.FILL
            return
        }
        if (!blinkOn && emu.cursorBlink) return
        when (emu.cursorShape) {
            CursorShape.BAR -> canvas.drawRect(left, y, left + thin * 1.4f, y + ch, fill)
            CursorShape.UNDERLINE -> canvas.drawRect(left, y + ch - thin * 1.4f, left + wide, y + ch, fill)
            CursorShape.BLOCK -> {
                canvas.drawRect(left, y, left + wide, y + ch, fill)
                canvas.withTranslation(0f, y) { painter.single(this, line, x, look.background) }
            }
        }
    }
    /** Zeichen, die die Tastatur noch zusammensetzt (Japanisch, Chinesisch): Sie stehen an der Schreibmarke, das Programm weiß noch nichts davon */
    private fun pending(canvas: Canvas, text: String, left: Float, y: Float, end: Float) {
        fill.typeface = Fonts.faces(resources)[0]; fill.textSize = metrics.textSize
        val wide = fill.measureText(text)
        val x = minOf(left, maxOf(0f, end - wide))
        fill.color = Painter.OPAQUE or look.selection
        canvas.drawRect(x, y, x + wide, y + metrics.cellH, fill)
        fill.color = Painter.OPAQUE or look.foreground
        canvas.drawText(text, x, y + metrics.baseline, fill)
        canvas.drawRect(x, y + metrics.cellH - metrics.thin, x + wide, y + metrics.cellH.toFloat(), fill)
    }

    // Rollen

    private val scroller = OverScroller(context)
    private var flungTo = 0

    fun scrollBy(dy: Float) {
        val next = (scroll + dy).coerceIn(0f, maxScroll)
        if (next == scroll) return
        // Den Ausschnitt gleich mitführen: Vor dem nächsten Bild kann schon der nächste Sprung kommen
        top -= next - scroll
        scroll = next
        picker.moved(); invalidate(); reader.scrolled()
    }
    fun toEnd() { if (scroll != 0f) { scroller.forceFinished(true); top += scroll; scroll = 0f; picker.moved(); invalidate() } }
    fun page(up: Boolean) = scrollBy((if (up) 1 else -1) * (height / scale - 2 * metrics.cellH))
    val canScrollUp: Boolean get() = scroll < maxScroll
    val canScrollDown: Boolean get() = scroll > 0
    /** Rollt sonst das Programm, ist der Rest eines fremden Bildschirms nur zu erreichen, indem sich zuerst der Ausschnitt bewegt. `false`: Da ist nichts mehr. */
    fun shift(dy: Float): Boolean {
        val left = if (dy > 0) hidden - scroll else scroll
        if (hidden == 0f || dy == 0f || left <= 0f) return false
        scrollBy((dy / scale).coerceIn(-left, left)); return true
    }
    val linePixels: Float get() = metrics.cellH * scale
    val scaleNow: Float get() = scale

    /** Wer rollt: das Programm oder der Verlauf hier */
    val programScrolls: Boolean get() = engine.lock.withLock { engine.emu.onAlternate || engine.emu.mouse != Mouse.NONE && engine.emu.mouse != Mouse.X10 }

    fun fling(velocity: Float) {
        scroller.forceFinished(true)
        flungTo = 0
        // Ohne Grenzen, weil Programme nicht sagen, wie weit es geht; der Verlauf endet in scrollBy von selbst
        scroller.fling(0, 0, 0, velocity.roundToInt(), 0, 0, -1_000_000, 1_000_000)
        postInvalidateOnAnimation()
    }
    fun stopFling(): Boolean { val was = !scroller.isFinished; scroller.forceFinished(true); return was }
    override fun computeScroll() {
        if (!scroller.computeScrollOffset()) return
        val d = scroller.currY - flungTo
        flungTo = scroller.currY
        if (!touch.dragged(d.toFloat()) ) scroller.forceFinished(true)
        postInvalidateOnAnimation()
    }

    /** Rollt so, dass der Fund in der Mitte steht */
    fun reveal(range: Range) {
        val row = engine.lock.withLock { (range.from.line - engine.emu.screen.lines.trimmed).toFloat() }
        val y = row * metrics.cellH
        val seen = height / scale
        if (y < top || y + metrics.cellH > top + seen) scrollBy(top - (y - seen / 2))
        invalidate()
    }

    // Zwei Finger

    /** [k] seit dem letzten Mal */
    fun pinched(k: Float, focusX: Float) {
        if (state.isForeign) {
            val small = engine.lock.withLock { shrink(engine.emu) }; val most = 1f / minOf(1f, small)
            if (!chosen) { chosen = true; zoom = scale / small }
            val before = zoom
            zoom = (zoom * k).coerceIn(1f, maxOf(1f, most))
            panX = (panX + focusX) * (zoom / before) - focusX
        } else pinch = (pinch * k).coerceIn(MIN_FONT / fontSize, MAX_FONT / fontSize)
        invalidate()
    }
    fun pinchDone() {
        if (pinch == 1f) return
        val size = (fontSize * pinch * 2).roundToInt() / 2f
        pinch = 1f
        if (size != fontSize) { fontSize = size; measureFont(); outside.fontSize(size) }
        invalidate()
    }
    fun panBy(dx: Float): Boolean {
        val most = maxOf(0f, engine.emu.cols * metrics.cellW * scale - room)
        val next = (panX + dx).coerceIn(0f, most)
        if (next == panX) return false
        panX = next; picker.moved(); invalidate()
        return true
    }

    // Stellen

    /** Welche Zelle unter dem Punkt liegt. Außerhalb die nächste. Nur unter der Sperre. */
    fun spotAt(px: Float, py: Float, s: Screen, cols: Int): Spot {
        val row = rowAt(py / scale).coerceIn(0, maxOf(0, s.lines.size - 1))
        var col = ((px - pad + panX) / scale / metrics.cellW).let { floor(it).toInt() }.coerceIn(0, cols - 1)
        if (col > 0 && s.lines[row].width(col) == 0 && s.lines[row].width(col - 1) == 2) col--
        return Spot(row + s.lines.trimmed, col)
    }
    /** Linke obere Ecke einer Zelle in der Ansicht */
    fun place(spot: Spot, trimmed: Long, into: Rect) {
        val x = pad - panX + spot.col * metrics.cellW * scale
        val y = ((spot.line - trimmed) * metrics.cellH - top) * scale
        into.set(x.roundToInt(), y.roundToInt(), (x + metrics.cellW * scale).roundToInt(), (y + metrics.cellH * scale).roundToInt())
    }

    // Tasten

    /**
     * Escape einer angesteckten Tastatur kommt hier an, bevor die Bildschirmtastatur es sieht: Gboard klappte damit nur sich selbst zu, und Claude arbeitete weiter.
     * Setzt sie gerade ein Wort zusammen, gehört ihr die Taste, denn sie bricht das Wort ab.
     */
    override fun onKeyPreIme(keyCode: Int, event: KeyEvent): Boolean =
        if (keyCode != KeyEvent.KEYCODE_ESCAPE || typing.held.isNotEmpty()) super.onKeyPreIme(keyCode, event)
        else if (event.action == KeyEvent.ACTION_DOWN) keys(keyCode, event) else state.open
    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean = keys(keyCode, event) || super.onKeyDown(keyCode, event)
    override fun onKeyUp(keyCode: Int, event: KeyEvent): Boolean = Hardware.owns(keyCode, event) || super.onKeyUp(keyCode, event)
    @Deprecated("Kommt nur noch von alten Tastaturen")
    override fun onKeyMultiple(keyCode: Int, repeatCount: Int, event: KeyEvent): Boolean {
        @Suppress("DEPRECATION") val text = event.characters
        if (text.isNullOrEmpty()) return super.onKeyMultiple(keyCode, repeatCount, event)
        typing.type(text)
        return true
    }
    private val hardware = Hardware(this, state)
    private fun keys(keyCode: Int, event: KeyEvent): Boolean = hardware.down(keyCode, event)

    override fun onCheckIsTextEditor(): Boolean = state.open
    override fun onCreateInputConnection(out: EditorInfo): InputConnection? = if (state.open) typing.connect(out) else null
    override fun onFocusChanged(gained: Boolean, direction: Int, previous: Rect?) { super.onFocusChanged(gained, direction, previous); focusTold() }
    override fun onWindowFocusChanged(has: Boolean) { super.onWindowFocusChanged(has); focusTold() }
    private var toldFocus = false
    private fun focusTold() {
        val has = isFocused && hasWindowFocus()
        if (has) typedAt = now()
        restartBlink(); invalidate()
        if (has == toldFocus) return
        toldFocus = has
        if (engine.lock.withLock { engine.emu.sendFocus } && state.open && !state.isForeign) state.port.write((if (has) "\u001b[I" else "\u001b[O").encodeToByteArray())
    }

    private val keyboard get() = context.getSystemService(InputMethodManager::class.java)
    fun showKeyboard() { if (state.open) { requestFocus(); keyboard.showSoftInput(this, 0) } }
    fun hideKeyboard() { keyboard.hideSoftInputFromWindow(windowToken, 0) }

    // Zwischenablage

    fun copy(text: String) { if (text.isNotEmpty()) context.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("", text)) }
    fun paste() {
        val clip = context.getSystemService(ClipboardManager::class.java).primaryClip ?: return
        if (clip.itemCount == 0) return
        val item = clip.getItemAt(0)
        val uri = item.uri
        if (uri != null && clip.description.hasMimeType("image/*") && outside.takesImages) { outside.image(uri); return }
        if (uri != null && !clip.description.hasMimeType(ClipDescription.MIMETYPE_TEXT_PLAIN) && item.text == null) return
        item.coerceToText(context)?.let { state.insert(it.toString()) }
    }

    // Finger, Maus

    @SuppressLint("ClickableViewAccessibility") // TalkBack klickt über den Reader
    override fun onTouchEvent(event: MotionEvent): Boolean = touch.event(event)
    override fun onGenericMotionEvent(event: MotionEvent): Boolean = event.isFromSource(InputDevice.SOURCE_CLASS_POINTER) && touch.pointer(event) || super.onGenericMotionEvent(event)
    override fun onResolvePointerIcon(event: MotionEvent, pointerIndex: Int): PointerIcon? =
        if (event.isFromSource(InputDevice.SOURCE_MOUSE)) PointerIcon.getSystemIcon(context, if (touch.overLink(event.x, event.y)) PointerIcon.TYPE_HAND else PointerIcon.TYPE_TEXT) else super.onResolvePointerIcon(event, pointerIndex)

    private var reported = ""
    /** Das Programm weiß von einer gedrückten Maustaste */
    private var down = false
    /** Meldet dem Programm die Maus. `false`: Es will das nicht wissen. */
    fun report(button: Button, press: Press, x: Float, y: Float, shift: Boolean = false, alt: Boolean = false, ctrl: Boolean = false): Boolean {
        if (!state.open) return false
        var click = false
        val text = engine.lock.withLock {
            val emu = engine.emu
            if (emu.mouse == Mouse.NONE) return false
            // Auch ein Klick beantwortet eine Frage. Die Taste drückt er erst, wenn er hinausdarf, sonst bliebe sie am PC unten.
            if (press == Press.UP && !down && button.code < 3) return true
            if (state.answering != null || state.awaiting && !state.ready) { down = false; return true }
            if (press != Press.MOVE) down = press == Press.DOWN && emu.mouse != Mouse.X10
            click = button.code < 3 && (press == Press.UP || press == Press.DOWN && emu.mouse == Mouse.X10)
            val spot = spotAt(x, y, emu.screen, emu.cols)
            val row = (spot.line - emu.screen.lines.trimmed - emu.screen.base).toInt().coerceIn(0, emu.rows - 1)
            val px = ((x - pad + panX) / scale).toInt().coerceAtLeast(0)
            val py = (y / scale + top - emu.screen.base * metrics.cellH).toInt().coerceAtLeast(0)
            MouseReport.encode(emu.mouse, emu.mouseCoding, button, press, spot.col, row, px, py, shift, alt, ctrl)
        } ?: return true
        // Solange die Maus in derselben Zelle bleibt, gibt es nichts Neues. Das Programm zeichnete sonst für jeden Bildpunkt.
        if (press == Press.MOVE && text == reported) return true
        reported = text
        // Nicht über send: Eine Mausmeldung ist kein Tippen und rollt nicht ans Ende
        if (click && state.awaiting) state.answer(text) else state.port.write(text.encodeToByteArray())
        return true
    }
    /** Rollen in einem Programm, das selbst rollt: Mausrad, wenn es die Maus kennt, sonst Pfeile */
    fun wheel(up: Boolean, x: Float, y: Float) {
        if (engine.lock.withLock { engine.emu.mouse != Mouse.NONE && engine.emu.mouse != Mouse.X10 }) report(if (up) Button.WHEEL_UP else Button.WHEEL_DOWN, Press.DOWN, x, y)
        else if (state.answering == null) state.send(if (up) Key.UP else Key.DOWN)
    }

    // Vorlesen

    override fun getAccessibilityNodeProvider(): AccessibilityNodeProvider = reader
    override fun dispatchHoverEvent(event: MotionEvent): Boolean = reader.hover(event) || super.dispatchHoverEvent(event)
    var announcing = false
        set(value) { field = value; reader.forget() }
    private fun announce(emu: Emulator) { if (announcing || reader.watched) reader.changed(emu) }

    private companion object {
        /** So lange steht die Höhe still, bevor neu eingepasst wird */
        const val SETTLE = 120L
        /** So lange bleibt nach einem Größenwechsel das alte Bild, falls das Programm nicht vorher neu gezeichnet hat */
        const val HOLD = 300L
        /** Länger lässt kein Terminal ein halbes Bild verborgen */
        const val MAX_HALF = 1000L
        const val BLINK = 600L
        const val STRAY = 600L
        const val BLINK_FOR = 20_000L
        const val MIN_FONT = 6f
        /** Darunter liest niemand gern einen Befehl, den er erlauben soll */
        const val READABLE = 11f
        const val MAX_FONT = 32f
    }
}
