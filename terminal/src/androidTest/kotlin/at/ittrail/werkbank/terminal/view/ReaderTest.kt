package at.ittrail.werkbank.terminal.view

import android.os.SystemClock
import android.view.View
import android.view.accessibility.AccessibilityNodeInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Was TalkBack zu lesen bekommt */
class ReaderTest {
    private val b = Bench(width = 700, height = 900)
    private fun lines(): List<String> {
        val out = ArrayList<String>()
        b.onMain {
            val p = b.view.accessibilityNodeProvider
            val root = p.createAccessibilityNodeInfo(View.NO_ID)!!
            // Die Kinder zählt nur Android selbst auf, die Nummern kommen aus der Zeile
            repeat(root.childCount) { }
            for (id in 0 until 400) p.createAccessibilityNodeInfo(id)?.let { out.add(it.text.toString()) }
        }
        return out
    }
    @Test fun wrappedLinesReadAsOne() {
        b.show("\u001b[32m⏺\u001b[0m Das ist ein langer Satz, der auf diesem schmalen Schirm sicher umbricht.\r\n  ⎿  zweite Zeile\r\n\r\n┌────┐\r\n│ ok │\r\n└────┘")
        b.picture()
        assertEquals(listOf("Das ist ein langer Satz, der auf diesem schmalen Schirm sicher umbricht.", "zweite Zeile", "ok"), lines())
    }
    @Test fun rowsHaveBoundsAndActions() {
        b.show("eins\r\nzwei"); b.picture()
        b.onMain {
            val n = b.view.accessibilityNodeProvider.createAccessibilityNodeInfo(1)!!
            val r = android.graphics.Rect(); n.getBoundsInScreen(r)
            assertTrue("$r", r.top > 0 && r.height() > 10 && r.width() == b.view.width)
            assertTrue(n.actionList.any { it.id == AccessibilityNodeInfo.ACTION_COPY })
        }
    }
    private fun rest(ms: Long) { val end = SystemClock.uptimeMillis() + ms; while (SystemClock.uptimeMillis() < end) { b.settle(); Thread.sleep(20) } }
    /** Neues wird einmal gesagt, die sich drehende Statuszeile nicht dauernd */
    @Test fun announcesNewLinesOnce() {
        b.show("Anfang steht schon da\r\n")
        b.onMain { b.view.announcing = true }
        b.picture(); rest(900)
        assertEquals("", b.state.spoken)
        b.show("Fertig, alle Tests laufen\r\n✻ Denke (1s)"); b.picture(); rest(900)
        assertEquals("Fertig, alle Tests laufen\nDenke (1s)", b.state.spoken)
        b.onMain { b.state.spoken = "" }
        for (i in 2..5) { b.show("\r✶ Denke (${i}s)"); b.picture() }
        rest(900)
        assertEquals("", b.state.spoken)
    }
    /** Auch wenn das Programm nie Ruhe gibt */
    @Test fun announcesWhileBusy() {
        b.onMain { b.view.announcing = true }
        b.show("Start"); b.picture(); rest(900)
        b.show("\r\nNeue Meldung\r\n")
        val until = SystemClock.uptimeMillis() + 5500
        var i = 0
        while (SystemClock.uptimeMillis() < until) { b.show("\r${i++}"); b.picture(); Thread.sleep(60) }
        assertTrue(b.state.spoken, "Neue Meldung" in b.state.spoken)
    }
}
