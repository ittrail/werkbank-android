package at.ittrail.werkbank.terminal.view

import android.graphics.Rect
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityManager
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction
import android.view.accessibility.AccessibilityNodeProvider
import at.ittrail.werkbank.terminal.R
import at.ittrail.werkbank.terminal.TerminalState
import at.ittrail.werkbank.terminal.emu.Emulator
import at.ittrail.werkbank.terminal.emu.Screen
import at.ittrail.werkbank.terminal.emu.Spot
import kotlin.concurrent.withLock

/** Macht das Terminal für TalkBack lesbar: jede sichtbare Zeile ist ein Element, Umbrochenes gehört zusammen, Linien fallen weg. */
@Suppress("DEPRECATION") // Die Konstruktoren statt obtain() gibt es erst ab Android 11
internal class Reader(private val view: TerminalView, private val state: TerminalState) : AccessibilityNodeProvider() {
    private val engine = state.engine
    private val manager = view.context.getSystemService(AccessibilityManager::class.java)
    /** Eine Bedienhilfe läuft: TalkBack, Schaltersteuerung, Voice Access */
    val watched: Boolean get() = manager.isEnabled

    private class Item(val id: Int, val text: String, val top: Int, val bottom: Int)
    private var focused = NONE
    private var hovered = NONE

    private fun items(): List<Item> = engine.lock.withLock {
        val emu = engine.emu
        val s = emu.screen
        val out = ArrayList<Item>()
        val area = Rect()
        var i = (view.spotAt(0f, 0f, s, emu.cols).line - s.lines.trimmed).toInt()
        while (i > 0 && s.lines[i].wrapped) i--
        while (i < s.lines.size) {
            val first = i
            val text = logical(s, i)
            i = text.second
            view.place(Spot(first + s.lines.trimmed, 0), s.lines.trimmed, area)
            val top = area.top
            if (top >= view.height) break
            view.place(Spot(i - 1 + s.lines.trimmed, 0), s.lines.trimmed, area)
            if (text.first.isNotEmpty()) out.add(Item(((first + s.lines.trimmed) and 0x3FFFFFFF).toInt(), text.first, maxOf(0, top), minOf(view.height, area.bottom)))
        }
        out
    }
    private fun logical(s: Screen, first: Int): Pair<String, Int> {
        val sb = StringBuilder(s.lines[first].toText())
        var i = first + 1
        while (i < s.lines.size && s.lines[i].wrapped) sb.append(s.lines[i++].toText())
        return speakable(sb) to i
    }

    override fun createAccessibilityNodeInfo(id: Int): AccessibilityNodeInfo? {
        if (id == View.NO_ID) {
            val node = AccessibilityNodeInfo.obtain(view)
            view.onInitializeAccessibilityNodeInfo(node)
            node.className = View::class.java.name
            node.contentDescription = view.context.getString(R.string.terminal_name)
            node.isScrollable = view.canScrollUp || view.canScrollDown
            if (view.canScrollUp) { node.addAction(AccessibilityAction.ACTION_SCROLL_BACKWARD); node.addAction(AccessibilityAction.ACTION_SCROLL_UP) }
            if (view.canScrollDown) { node.addAction(AccessibilityAction.ACTION_SCROLL_FORWARD); node.addAction(AccessibilityAction.ACTION_SCROLL_DOWN) }
            if (state.open) node.addAction(AccessibilityAction(AccessibilityNodeInfo.ACTION_CLICK, view.context.getString(R.string.terminal_show_keyboard)))
            for (i in items()) node.addChild(view, i.id)
            return node
        }
        val item = items().firstOrNull { it.id == id } ?: return null
        val node = AccessibilityNodeInfo.obtain(view, id)
        node.packageName = view.context.packageName
        node.className = "android.widget.TextView"
        node.setParent(view)
        node.text = item.text
        val area = Rect(0, item.top, view.width, item.bottom)
        node.setBoundsInParent(area)
        val at = IntArray(2); view.getLocationOnScreen(at); area.offset(at[0], at[1])
        node.setBoundsInScreen(area)
        node.isVisibleToUser = view.isShown
        node.isEnabled = true
        node.isAccessibilityFocused = focused == id
        node.addAction(if (focused == id) AccessibilityAction.ACTION_CLEAR_ACCESSIBILITY_FOCUS else AccessibilityAction.ACTION_ACCESSIBILITY_FOCUS)
        node.addAction(AccessibilityAction(AccessibilityNodeInfo.ACTION_COPY, view.context.getString(R.string.terminal_copy)))
        if (state.open) node.addAction(AccessibilityAction(AccessibilityNodeInfo.ACTION_CLICK, view.context.getString(R.string.terminal_show_keyboard)))
        return node
    }

    override fun performAction(id: Int, action: Int, arguments: Bundle?): Boolean {
        when (action) {
            AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD, AccessibilityAction.ACTION_SCROLL_UP.id -> { view.page(true); return true }
            AccessibilityNodeInfo.ACTION_SCROLL_FORWARD, AccessibilityAction.ACTION_SCROLL_DOWN.id -> { view.page(false); return true }
            AccessibilityNodeInfo.ACTION_CLICK -> { view.showKeyboard(); return true }
        }
        if (id == View.NO_ID) return view.performAccessibilityAction(action, arguments)
        when (action) {
            AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS -> {
                if (focused == id) return false
                val old = focused
                focused = id
                if (old != NONE) tell(old, AccessibilityEvent.TYPE_VIEW_ACCESSIBILITY_FOCUS_CLEARED)
                tell(id, AccessibilityEvent.TYPE_VIEW_ACCESSIBILITY_FOCUSED)
            }
            AccessibilityNodeInfo.ACTION_CLEAR_ACCESSIBILITY_FOCUS -> { if (focused != id) return false; focused = NONE; tell(id, AccessibilityEvent.TYPE_VIEW_ACCESSIBILITY_FOCUS_CLEARED) }
            AccessibilityNodeInfo.ACTION_COPY -> view.copy(items().firstOrNull { it.id == id }?.text.orEmpty())
            else -> return false
        }
        return true
    }
    override fun findFocus(focus: Int): AccessibilityNodeInfo? = if (focus == AccessibilityNodeInfo.FOCUS_ACCESSIBILITY && focused != NONE) createAccessibilityNodeInfo(focused) else null

    private fun tell(id: Int, type: Int) {
        if (!watched) return
        val e = AccessibilityEvent.obtain(type)
        e.packageName = view.context.packageName
        e.className = "android.widget.TextView"
        e.setSource(view, id)
        view.parent?.requestSendAccessibilityEvent(view, e)
    }

    /** TalkBack fährt mit dem Finger über den Schirm: melden, welche Zeile darunter liegt */
    fun hover(e: MotionEvent): Boolean {
        if (!manager.isTouchExplorationEnabled) return false
        val id = if (e.actionMasked == MotionEvent.ACTION_HOVER_EXIT) NONE else items().firstOrNull { e.y >= it.top && e.y < it.bottom }?.id ?: NONE
        if (id != hovered) {
            if (id != NONE) tell(id, AccessibilityEvent.TYPE_VIEW_HOVER_ENTER)
            if (hovered != NONE) tell(hovered, AccessibilityEvent.TYPE_VIEW_HOVER_EXIT)
            hovered = id
        }
        return true
    }

    // Neues

    /** Was schon angesagt ist. Programme wie Claude zeichnen ihre Fußzeile dauernd neu, das ist nichts Neues. */
    private val said = object : LinkedHashMap<String, Unit>() { override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Unit>) = size > 400 }
    private var start = true
    private val timer = Handler(Looper.getMainLooper())
    private val settle = Runnable(::settled)

    fun stop() { timer.removeCallbacks(settle); waitingSince = 0 }
    fun forget() { said.clear(); start = true }
    fun scrolled() { if (watched) { timer.removeCallbacks(settle); timer.postDelayed(settle, 300) } }
    /** Kommt bei jedem Bild unter der Sperre: hier nur vormerken */
    fun changed(@Suppress("UNUSED_PARAMETER") emu: Emulator) {
        val t = SystemClock.uptimeMillis()
        if (waitingSince == 0L) waitingSince = t
        // Claude zeichnet beim Arbeiten ununterbrochen, auf Ruhe allein zu warten hieße schweigen
        timer.removeCallbacks(settle); timer.postDelayed(settle, minOf(QUIET, maxOf(0, waitingSince + LONGEST - t)))
    }
    private var waitingSince = 0L

    private fun settled() {
        waitingSince = 0
        if (watched) { val e = AccessibilityEvent.obtain(AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED); e.contentChangeTypes = AccessibilityEvent.CONTENT_CHANGE_TYPE_SUBTREE; view.onInitializeAccessibilityEvent(e); view.parent?.requestSendAccessibilityEvent(view, e) }
        if (!view.announcing) return
        val fresh = ArrayList<String>()
        engine.lock.withLock {
            val emu = engine.emu
            val s = emu.screen
            var i = maxOf(0, s.base - 20)
            while (i > 0 && s.lines[i].wrapped) i--
            while (i < s.lines.size) {
                val (text, next) = logical(s, i)
                i = next
                // Zahlen und Ladezeichen ändern sich ständig, ohne dass es etwas zu sagen gäbe
                val key = text.filter(Char::isLetter)
                if (key.length > 1 && said.put(key, Unit) == null) fresh.add(text)
            }
        }
        // Beim ersten Mal steht schon alles da, das liest man selbst
        if (start) { start = false; return }
        if (fresh.isNotEmpty()) state.spoken = fresh.takeLast(12).joinToString("\n")
    }

    private companion object {
        const val NONE = Int.MIN_VALUE
        const val QUIET = 700L
        const val LONGEST = 4000L

        /** Ohne Linien, Blöcke, Pfeile und Zierzeichen, die eine Sprachausgabe einzeln aufsagen würde */
        fun speakable(text: CharSequence): String {
            val sb = StringBuilder()
            for (c in text) if (c.code in 0x2190..0x2BFF || c.code in 0xE000..0xF8FF || c == '\u00a0' || c.isWhitespace()) { if (sb.isNotEmpty() && sb.last() != ' ') sb.append(' ') } else sb.append(c)
            return sb.trim().toString()
        }
    }
}
