package at.ittrail.werkbank.terminal.view

import android.content.ClipDescription
import android.os.Build
import android.os.Bundle
import android.text.InputType
import android.text.Selection
import android.text.SpannableStringBuilder
import android.view.KeyEvent
import android.view.inputmethod.BaseInputConnection
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import android.view.inputmethod.InputContentInfo
import android.view.inputmethod.InputMethodManager
import at.ittrail.werkbank.terminal.TerminalState
import at.ittrail.werkbank.terminal.emu.Edit
import at.ittrail.werkbank.terminal.emu.Key
import at.ittrail.werkbank.terminal.emu.Keys

/**
 * Das Textfeld, das Bildschirmtastaturen brauchen: Wischen, Diktat und Vorschläge bearbeiten Text, statt Tasten zu drücken. Hier steht,
 * was seit dem letzten Enter oder Pfeil geschrieben wurde. Jede Änderung geht sofort als Tasten an das Programm.
 */
internal class Typing(private val view: TerminalView, private val state: TerminalState) {
    private val text = SpannableStringBuilder()
    /** Was das Programm davon schon hat, und wo es die Schreibmarke sieht */
    private var sent = ""
    private var sentAt = 0
    private var batch = 0
    private var connection: InputConnection? = null
    /** Zusammensetzende Tastatur: Erst das fertige Wort geht hinaus, denn die Zwischenstände sind Lautschrift */
    private var composes = false
    private val keyboard get() = view.context.getSystemService(InputMethodManager::class.java)

    /** Strg in der Tastenleiste ist eingerastet */
    var ctrl = false

    /** Was gerade zusammengesetzt wird und das Programm noch nicht kennt */
    val held: String get() {
        if (!composes) return ""
        val a = BaseInputConnection.getComposingSpanStart(text)
        val b = BaseInputConnection.getComposingSpanEnd(text)
        return if (a in 0 until b) text.substring(a, b) else ""
    }

    fun connect(out: EditorInfo): InputConnection {
        out.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS or InputType.TYPE_TEXT_FLAG_MULTI_LINE
        out.imeOptions = EditorInfo.IME_ACTION_NONE or EditorInfo.IME_FLAG_NO_ENTER_ACTION or EditorInfo.IME_FLAG_NO_FULLSCREEN or EditorInfo.IME_FLAG_NO_EXTRACT_UI
        out.initialSelStart = Selection.getSelectionStart(text).coerceAtLeast(0)
        out.initialSelEnd = Selection.getSelectionEnd(text).coerceAtLeast(0)
        if (Build.VERSION.SDK_INT >= 30) out.setInitialSurroundingText(text)
        if (view.outside.takesImages) out.contentMimeTypes = arrayOf("image/png", "image/jpeg", "image/gif", "image/webp")
        composes = keyboard.currentInputMethodSubtype?.languageTag?.substringBefore('-') in COMPOSING
        batch = 0
        return Connection().also { connection = it }
    }

    /** Vergisst, was geschrieben wurde: Danach weiß niemand mehr, was vor der Schreibmarke steht */
    fun forget() {
        if (text.isEmpty() && sent.isEmpty()) return
        text.clear(); text.clearSpans(); Selection.setSelection(text, 0)
        sent = ""; sentAt = 0
        if (connection != null) keyboard.restartInput(view)
    }

    /** Text von einer Taste, einer Tastatur oder der Leiste */
    fun type(s: String) {
        if (ctrl) { sendControl(control(s)); return }
        if (connection == null) { state.send(s); return }
        val a = Selection.getSelectionStart(text).coerceAtLeast(0)
        val b = Selection.getSelectionEnd(text).coerceAtLeast(0)
        text.replace(minOf(a, b), maxOf(a, b), s)
        Selection.setSelection(text, minOf(a, b) + s.length)
        changed()
    }
    private fun control(s: String) = Keys.encode(s.codePointAt(0), alt = false, ctrl = true) ?: s
    private fun sendControl(s: String) { ctrl = false; view.outside.ctrlUsed(); state.send(s) }

    /** Eine Taste ohne Text. Nur Rücktaste und Pfeile lassen sich im Textfeld nachvollziehen. */
    fun press(key: Key, shift: Boolean = false, alt: Boolean = false, ctrl: Boolean = false) {
        val hold = ctrl || this.ctrl
        if (this.ctrl) { this.ctrl = false; view.outside.ctrlUsed() }
        val at = Selection.getSelectionEnd(text)
        if (key == Key.BACKSPACE && !hold && !alt && at > 0 && Selection.getSelectionStart(text) == at) {
            text.delete(Edit.before(text.toString(), at), at)
            changed()
            return
        }
        forget()
        state.send(key, shift, alt, hold)
        view.touched()
    }

    private fun changed() {
        if (batch > 0) return
        val a = BaseInputConnection.getComposingSpanStart(text)
        val b = BaseInputConnection.getComposingSpanEnd(text)
        val open = composes && a in 0 until b
        val next = if (open) text.substring(0, a) + text.substring(b) else text.toString()
        val cursor = if (open) a else Selection.getSelectionEnd(text).coerceAtLeast(0)
        val old = sent
        val steps = Edit.between(old, sentAt, next, cursor)
        // Nach jedem Leeren des Feldes meldet sich die Tastatur von selbst. Getippt hat dann niemand.
        val typed = if (open) text.substring(a, b) else if (steps.insert.isNotEmpty()) steps.insert.takeUnless { ctrl } ?: control(steps.insert) else if (steps.delete > 0) "\u007f" else if (steps != NOTHING) Keys.encode(Key.LEFT) else ""
        if (typed.isNotEmpty() && state.held(typed)) { forget(); return }
        if (ctrl && steps.insert.isNotEmpty()) { text.clear(); sent = ""; sentAt = 0; keyboard.restartInput(view); sendControl(typed); return }
        sent = next; sentAt = cursor
        go(steps.move)
        // Jede Taste für sich: Manche Programme lesen je Stück nur eine
        repeat(steps.delete) { state.send(Key.BACKSPACE) }
        val lines = steps.insert.split('\n')
        when {
            lines.size == 1 -> if (!state.type(steps.insert)) { forget(); view.touched(); return }
            // Ein einzelnes Enter von der Tastatur
            steps.insert == "\n" || lines.size == 2 && lines[1].isEmpty() -> { state.send(lines[0]); state.send(Key.ENTER); forget(); view.touched(); return }
            // Mehrere Zeilen auf einmal kommen aus der Zwischenablage der Tastatur, nicht von Tasten: einfügen, nicht abschicken
            else -> { state.insert(steps.insert); forget(); return }
        }
        go(steps.after)
        if (steps != NOTHING) view.touched()
        keyboard.updateSelection(view, Selection.getSelectionStart(text), Selection.getSelectionEnd(text), a, b)
        if (open) view.invalidate()
        // Endlos soll das Feld nicht wachsen, und wer so lange am Stück schreibt, braucht den Anfang nicht mehr
        if (text.length > MAX_TEXT && a < 0) forget()
    }
    private fun go(n: Int) = repeat(kotlin.math.abs(n)) { state.send(if (n < 0) Key.LEFT else Key.RIGHT) }

    private inner class Connection : BaseInputConnection(view, true) {
        override fun getEditable() = text
        override fun beginBatchEdit(): Boolean { batch++; return true }
        override fun endBatchEdit(): Boolean { if (batch > 0 && --batch == 0) changed(); return batch > 0 }
        private inline fun edit(what: () -> Boolean): Boolean { beginBatchEdit(); return try { what() } finally { endBatchEdit() } }

        override fun commitText(s: CharSequence?, at: Int): Boolean {
            // Ein Stück mit Zeilenende, ohne dass gerade ein Wort entsteht, kommt aus der Zwischenablage der Tastatur. Als Tippen ginge die Zeile gleich mit Enter hinaus.
            if (s != null && s.length > 1 && '\n' in s && !ctrl && BaseInputConnection.getComposingSpanStart(text) < 0) { edit { super.commitText("", at) }; state.insert(s.toString()); return true }
            return edit { super.commitText(s, at) }
        }
        override fun setComposingText(s: CharSequence?, at: Int) = edit { super.setComposingText(s, at) }
        override fun setComposingRegion(start: Int, end: Int) = edit { super.setComposingRegion(start, end) }
        override fun finishComposingText() = edit { super.finishComposingText() }
        override fun setSelection(start: Int, end: Int) = edit { super.setSelection(start, end) }
        override fun deleteSurroundingText(before: Int, after: Int): Boolean {
            val have = Selection.getSelectionStart(text).coerceAtLeast(0)
            edit { super.deleteSurroundingText(minOf(before, have), after) }
            // Was die Tastatur weiter zurück löscht, steht nur im Programm
            repeat((before - have).coerceIn(0, MAX_BLIND)) { state.send(Key.BACKSPACE) }
            return true
        }
        override fun deleteSurroundingTextInCodePoints(before: Int, after: Int): Boolean {
            val have = Character.codePointCount(text, 0, Selection.getSelectionStart(text).coerceAtLeast(0))
            edit { super.deleteSurroundingTextInCodePoints(minOf(before, have), after) }
            repeat((before - have).coerceIn(0, MAX_BLIND)) { state.send(Key.BACKSPACE) }
            return true
        }
        override fun performEditorAction(action: Int): Boolean { press(Key.ENTER); return true }
        override fun performContextMenuAction(id: Int): Boolean {
            when (id) {
                android.R.id.paste, android.R.id.pasteAsPlainText -> view.paste()
                android.R.id.copy -> view.picker.copy()
                android.R.id.selectAll -> { view.picker.all(); view.picker.showBar() }
                else -> return false
            }
            return true
        }
        // Ist die Bildschirmtastatur zu, gibt Gboard das erste Kürzel einer angesteckten Tastatur hierüber zurück. Es gehört dem Fenster, dort hängen die Kürzel der App.
        // Sofort und nicht über Android, das Tasten hinten anstellt: Ein Buchstabe überholte sonst die Rücktaste davor.
        override fun sendKeyEvent(event: KeyEvent): Boolean = (if (event.isCtrlPressed || event.isMetaPressed) view.rootView else view).dispatchKeyEvent(event)
        override fun commitContent(info: InputContentInfo, flags: Int, options: Bundle?): Boolean {
            if (!view.outside.takesImages || !info.description.hasMimeType("image/*") && !info.description.hasMimeType(ClipDescription.MIMETYPE_TEXT_URILIST)) return false
            if (flags and InputConnection.INPUT_CONTENT_GRANT_READ_URI_PERMISSION != 0) try { info.requestPermission() } catch (_: SecurityException) { return false }
            view.outside.image(info.contentUri)
            return true
        }
        override fun closeConnection() { super.closeConnection(); if (connection === this) { connection = null; batch = 0 } }
    }

    private companion object {
        val COMPOSING = setOf("ja", "zh", "ko", "yue", "cmn", "vi", "th", "am", "ti", "hi", "bn", "ta", "te", "mr", "gu", "kn", "ml", "pa", "si", "ne", "km", "lo", "my")
        val NOTHING = Edit.Steps(0, 0, "", 0)
        const val MAX_TEXT = 4000
        const val MAX_BLIND = 200
    }
}
