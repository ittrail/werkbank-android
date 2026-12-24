package at.ittrail.werkbank.terminal.view

import android.graphics.Bitmap
import android.graphics.Canvas
import android.icu.text.BreakIterator
import android.net.Uri
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import androidx.test.platform.app.InstrumentationRegistry
import at.ittrail.werkbank.terminal.TerminalLook
import at.ittrail.werkbank.terminal.TerminalPort
import at.ittrail.werkbank.terminal.TerminalState
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CompletableDeferred

/** Eine Ansicht ohne Fenster samt allem, was hinausgeht */
internal class Bench(width: Int = 1080, height: Int = 1600, size: Float = 13f, look: TerminalLook = TerminalLook.day(), density: Float? = null) {
    val out = ArrayList<String>()
    val answers = ArrayList<String>()
    var ack: CompletableDeferred<Boolean>? = null
    /** So oft hat es sich neu angehängt */
    var refreshed = 0
    val pasted = ArrayList<String>()
    /** Das Programm führt eingefügte Zeilen sofort aus, wie PowerShell */
    var loose = false
    /** Hält die Auskunft darüber zurück */
    var told: CompletableDeferred<Unit>? = null
    val sizes = ArrayList<Pair<Int, Int>>()
    val links = ArrayList<String>()
    var ctrlUsed = 0
    private val port = object : TerminalPort {
        override fun write(bytes: ByteArray) { out.add(bytes.decodeToString()) }
        /** Geht hinaus und wartet, bis der Test den PC quittieren lässt */
        override suspend fun answer(bytes: ByteArray): Boolean { answers.add(bytes.decodeToString()); return CompletableDeferred<Boolean>().also { ack = it }.await() }
        override fun refresh() { refreshed++ }
        override fun paste(text: String) { pasted.add(text) }
        override suspend fun runsAtOnce(text: String): Int { told?.await(); return if (loose) text.count { it == '\n' } else 0 }
        override fun resize(cols: Int, rows: Int) { sizes.add(cols to rows) }
        override fun takeSize() {}
    }
    private val outside = object : Outside {
        override fun link(uri: String) { links.add(uri) }
        override fun image(uri: Uri) {}
        override val takesImages = true
        override fun fontSize(size: Float) {}
        override fun ctrlUsed() { ctrlUsed++ }
        override fun scrolled(away: Boolean) {}
    }
    lateinit var state: TerminalState
    lateinit var view: TerminalView
    lateinit var keyboard: InputConnection

    init {
        onMain {
            val context = InstrumentationRegistry.getInstrumentation().targetContext.let { c ->
                if (density == null) c else c.createConfigurationContext(android.content.res.Configuration(c.resources.configuration).apply { densityDpi = (density * 160).toInt(); fontScale = 1f })
            }
            state = TerminalState(port)
            view = TerminalView(context, state, outside)
            state.view = view
            view.setup(look, size)
            view.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY))
            view.layout(0, 0, width, height)
            keyboard = view.onCreateInputConnection(EditorInfo())!!
        }
        settle()
    }
    fun onMain(run: () -> Unit) = InstrumentationRegistry.getInstrumentation().runOnMainSync(run)
    /** Alles verarbeitet, auch was der Arbeiter dem Hauptthread schickt */
    fun settle() { val done = CountDownLatch(1); state.engine.then { done.countDown() }; check(done.await(20, TimeUnit.SECONDS)); InstrumentationRegistry.getInstrumentation().waitForIdleSync() }
    fun show(text: String) { state.data(text.encodeToByteArray()); settle() }
    fun type(run: InputConnection.() -> Unit) = onMain { keyboard.run() }
    fun picture(): Bitmap { val b = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888); onMain { view.draw(Canvas(b)) }; return b }

    /** Was ein Programm mit einer Eingabezeile aus den Tasten macht: die Zeile, die Schreibmarke darin als | */
    fun prompt(): String {
        val line = ArrayList<String>()
        var at = 0
        for (s in out) when (s) {
            "\u007f" -> if (at > 0) line.removeAt(--at)
            "\u001b[D" -> if (at > 0) at--
            "\u001b[C" -> if (at < line.size) at++
            else -> { val i = BreakIterator.getCharacterInstance(); i.setText(s); var a = i.first(); var b = i.next(); while (b != BreakIterator.DONE) { line.add(at++, s.substring(a, b)); a = b; b = i.next() } }
        }
        return line.take(at).joinToString("") + "|" + line.drop(at).joinToString("")
    }
}
