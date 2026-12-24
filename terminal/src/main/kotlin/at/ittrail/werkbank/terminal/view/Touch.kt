package at.ittrail.werkbank.terminal.view

import android.view.GestureDetector
import android.view.InputDevice
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import at.ittrail.werkbank.terminal.TerminalState
import at.ittrail.werkbank.terminal.emu.Button
import at.ittrail.werkbank.terminal.emu.FoundLink
import at.ittrail.werkbank.terminal.emu.Press
import at.ittrail.werkbank.terminal.emu.Range
import at.ittrail.werkbank.terminal.emu.Spot
import at.ittrail.werkbank.terminal.emu.Text
import kotlin.concurrent.withLock
import kotlin.math.abs

/** Finger und Maus */
internal class Touch(private val view: TerminalView, private val state: TerminalState) {
    private val engine = state.engine
    private var pinching = false
    private var x = 0f
    private var y = 0f
    /** Rollt in diesem Zug das Programm? Bleibt bis zum Loslassen, auch wenn es zwischendurch den Schirm wechselt. */
    private var program = false
    private var rest = 0f
    /** Dieser Zug hat schon den Ausschnitt bewegt */
    private var shifted = false
    /** Dieser Zug begann auf einem Griff. Die Gestenerkennung weiß dann nichts davon und hielte das Loslassen für einen Tipper. */
    private var onHandle = false

    private val scale = ScaleGestureDetector(view.context, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
        override fun onScaleBegin(d: ScaleGestureDetector): Boolean { pinching = true; view.picker.clear(); view.parent?.requestDisallowInterceptTouchEvent(true); return true }
        override fun onScale(d: ScaleGestureDetector): Boolean { view.pinched(d.scaleFactor, d.focusX); return true }
        override fun onScaleEnd(d: ScaleGestureDetector) = view.pinchDone()
    }).apply { isQuickScaleEnabled = false }

    private val gestures = GestureDetector(view.context, object : GestureDetector.SimpleOnGestureListener() {
        private var stopped = false
        override fun onDown(e: MotionEvent): Boolean {
            stopped = view.stopFling()
            program = view.programScrolls; rest = 0f; shifted = false
            return true
        }
        override fun onSingleTapUp(e: MotionEvent): Boolean {
            // Der Tipper hat nur den Schwung angehalten
            if (!stopped) tap(e.x, e.y)
            return true
        }
        override fun onScroll(e1: MotionEvent?, e2: MotionEvent, dx: Float, dy: Float): Boolean {
            if (pinching) return false
            // Quer gehört der Zug der App, außer ein breiteres Bild lässt sich noch schieben
            val moved = view.panBy(dx)
            if (moved || abs(dy) > abs(dx)) view.parent?.requestDisallowInterceptTouchEvent(true)
            dragged(-dy)
            return true
        }
        override fun onFling(e1: MotionEvent?, e2: MotionEvent, vx: Float, vy: Float): Boolean {
            if (!pinching && abs(vy) > abs(vx)) view.fling(vy)
            return true
        }
        override fun onLongPress(e: MotionEvent) {
            if (pinching) return
            val word = engine.lock.withLock { Text.word(engine.emu.screen, view.spotAt(e.x, e.y, engine.emu.screen, engine.emu.cols)) } ?: return
            view.parent?.requestDisallowInterceptTouchEvent(true)
            view.picker.select(word); view.picker.extendFrom(word)
        }
    })

    /** Finger oder Schwung um [dy] Punkte nach unten. `false`: Es geht nicht weiter. */
    fun dragged(dy: Float): Boolean {
        if (!program) { val could = if (dy > 0) view.canScrollUp else view.canScrollDown; view.scrollBy(dy / (if (view.linePixels > 0) view.scaleNow else 1f)); return could || dy == 0f }
        if (view.shift(dy)) { shifted = true; return true }
        // Am Rand des Ausschnitts ist Schluss: Erst ein neuer Zug rollt das Programm, sonst bekäme es den Rest des Schwungs ab
        if (shifted) return false
        rest += dy
        val step = view.linePixels * 2
        var n = 0
        // Je Bild höchstens ein paar, sonst staut sich beim Schwung mehr, als das Programm zeichnen kann
        while (abs(rest) >= step && n++ < 4) { view.wheel(rest > 0, x, y); rest -= if (rest > 0) step else -step }
        if (n >= 4) rest = 0f
        return true
    }

    private fun linkAt(x: Float, y: Float): FoundLink? = engine.lock.withLock {
        val emu = engine.emu
        val spot = view.spotAt(x, y, emu.screen, emu.cols)
        // Rechts vom Text gibt es nichts anzutippen
        val row = emu.screen.lines.getOrNull((spot.line - emu.screen.lines.trimmed).toInt()) ?: return null
        if (spot.col >= row.trimmedLength()) null else Text.link(emu.screen, spot)
    }

    private fun tap(x: Float, y: Float) {
        if (view.picker.range != null) { view.picker.clear(); return }
        linkAt(x, y)?.let { view.outside.link(it.uri); return }
        // Will das Programm die Maus, gehört ihm der Tipper. Die Tastatur holt dann der Knopf in der Leiste.
        if (view.report(Button.LEFT, Press.DOWN, x, y)) { view.report(Button.LEFT, Press.UP, x, y); view.requestFocus(); return }
        if (!view.stray) view.showKeyboard()
    }

    private val edge = object : Runnable {
        override fun run() {
            if (!view.picker.dragging) return
            val zone = view.linePixels * 1.5f
            val over = if (y < zone) (zone - y) else if (y > view.height - zone) (view.height - zone - y) else 0f
            if (over != 0f) { view.scrollBy(over / 4); view.picker.drag(x, y) }
            view.postOnAnimation(this)
        }
    }

    fun event(e: MotionEvent): Boolean {
        x = e.x; y = e.y
        if (e.isFromSource(InputDevice.SOURCE_MOUSE) && e.getToolType(0) == MotionEvent.TOOL_TYPE_MOUSE) return mouse(e)
        if (e.actionMasked == MotionEvent.ACTION_DOWN) {
            pinching = false
            onHandle = view.picker.grab(x, y)
            if (onHandle) { view.parent?.requestDisallowInterceptTouchEvent(true); view.postOnAnimation(edge); return true }
        }
        if (view.picker.dragging) {
            when (e.actionMasked) {
                MotionEvent.ACTION_MOVE -> { view.picker.drag(x, y); view.removeCallbacks(edge); view.postOnAnimation(edge) }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> { view.removeCallbacks(edge); view.picker.drop(); if (!onHandle) gestures.onTouchEvent(e) }
            }
            return true
        }
        scale.onTouchEvent(e)
        gestures.onTouchEvent(e)
        return true
    }

    // Maus: wie am Desktop. Ziehen wählt aus, rechts kopiert oder fügt ein, mit Umschalt auch dann, wenn das Programm die Maus will.

    private var reported: Button? = null
    private var anchor: Spot? = null
    private var clicks = 0
    private var clickedAt = 0L
    private var clickedOn: Spot? = null

    private fun mouse(e: MotionEvent): Boolean {
        val shift = e.metaState and android.view.KeyEvent.META_SHIFT_ON != 0
        val alt = e.metaState and android.view.KeyEvent.META_ALT_ON != 0
        val ctrl = e.metaState and android.view.KeyEvent.META_CTRL_ON != 0
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                view.stopFling(); view.requestFocus()
                view.parent?.requestDisallowInterceptTouchEvent(true)
                val button = when { e.buttonState and MotionEvent.BUTTON_SECONDARY != 0 -> Button.RIGHT; e.buttonState and MotionEvent.BUTTON_TERTIARY != 0 -> Button.MIDDLE; else -> Button.LEFT }
                if (!shift && view.report(button, Press.DOWN, x, y, false, alt, ctrl)) { reported = button; return true }
                reported = null
                if (button == Button.RIGHT) { if (view.picker.range != null) view.picker.copy() else view.paste(); return true }
                if (button == Button.LEFT) press(e.eventTime)
            }
            MotionEvent.ACTION_MOVE -> {
                val b = reported
                if (b != null) { view.report(b, Press.MOVE, x, y, shift, alt, ctrl); return true }
                val from = anchor ?: return true
                engine.lock.withLock {
                    val to = view.spotAt(x, y, engine.emu.screen, engine.emu.cols)
                    val wide = maxOf(1, engine.emu.screen.lines[(to.line - engine.emu.screen.lines.trimmed).toInt()].width(to.col))
                    if (to != from || view.picker.range != null) view.picker.select(if (to < from) Range(to, Spot(from.line, from.col + 1)) else Range(from, Spot(to.line, to.col + wide)), handles = false)
                }
                val zone = view.linePixels
                if (y < zone) view.scrollBy(view.linePixels) else if (y > view.height - zone) view.scrollBy(-view.linePixels)
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                val b = reported
                if (b != null) { view.report(b, Press.UP, x, y, shift, alt, ctrl); reported = null; return true }
                if (anchor != null && clicks == 1 && view.picker.range == null && e.actionMasked == MotionEvent.ACTION_UP) linkAt(x, y)?.let { view.outside.link(it.uri) }
                anchor = null
            }
        }
        return true
    }
    private fun press(time: Long) = engine.lock.withLock {
        val s = engine.emu.screen
        val spot = view.spotAt(x, y, s, engine.emu.cols)
        clicks = if (time - clickedAt < 400 && spot == clickedOn) clicks % 3 + 1 else 1
        clickedAt = time; clickedOn = spot
        view.picker.clear()
        anchor = if (clicks == 1) spot else null
        when (clicks) { 2 -> view.picker.select(Text.word(s, spot), handles = false); 3 -> view.picker.select(Text.line(s, spot.line), handles = false) }
    }

    private var overAt: Spot? = null
    private var over = false
    fun overLink(px: Float, py: Float): Boolean = engine.lock.withLock {
        val spot = view.spotAt(px, py, engine.emu.screen, engine.emu.cols)
        if (spot != overAt) { overAt = spot; over = linkAt(px, py) != null }
        over
    }

    /** Mausrad und Schweben */
    fun pointer(e: MotionEvent): Boolean {
        x = e.x; y = e.y
        when (e.actionMasked) {
            MotionEvent.ACTION_SCROLL -> {
                val v = e.getAxisValue(MotionEvent.AXIS_VSCROLL); val h = e.getAxisValue(MotionEvent.AXIS_HSCROLL)
                if (h != 0f && view.panBy(h * 3 * view.linePixels)) return true
                if (v == 0f) return false
                val shift = e.metaState and android.view.KeyEvent.META_SHIFT_ON != 0
                if (shift || !view.programScrolls) view.scrollBy(v * 3 * view.linePixels / view.scaleNow)
                else if (!view.shift(v * 3 * view.linePixels)) repeat(abs(v).toInt().coerceIn(1, 5)) { view.wheel(v > 0, x, y) }
                return true
            }
            MotionEvent.ACTION_HOVER_MOVE -> { view.report(Button.NONE, Press.MOVE, x, y); return true }
        }
        return false
    }
}
