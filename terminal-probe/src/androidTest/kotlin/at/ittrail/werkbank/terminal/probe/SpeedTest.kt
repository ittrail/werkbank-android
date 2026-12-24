package at.ittrail.werkbank.terminal.probe

import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.Debug
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.os.SystemClock
import android.view.FrameMetrics
import android.view.InputDevice
import android.view.MotionEvent
import android.view.Window
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import java.util.Collections
import java.util.Locale
import kotlin.concurrent.thread
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Messungen. Aussagekräftig nur im Auslieferungsbau: `./bau.sh … -Pprobe=release`. Die Zahlen stehen in der Ausgabe des Laufs. */
class SpeedTest {
    private val tools = InstrumentationRegistry.getInstrumentation()
    private val device = UiDevice.getInstance(tools)
    private lateinit var app: ProbeActivity
    /** Je Bild: eigene Arbeit, Zeit über der Frist, Beginn */
    private class Frame(val work: Long, val late: Long, val at: Long)
    private val frames: MutableList<Frame> = Collections.synchronizedList(ArrayList())
    private val watcher = HandlerThread("bilder").apply { start() }
    private val listener = Window.OnFrameMetricsAvailableListener { _, m, _ -> 
        if (m.getMetric(FrameMetrics.FIRST_DRAW_FRAME) == 0L) {
            // Die Gesamtdauer enthält das Warten auf den Bildschirmtakt. Ob ein Bild zu spät kam, sagt die Frist von Android.
            val work = intArrayOf(FrameMetrics.INPUT_HANDLING_DURATION, FrameMetrics.ANIMATION_DURATION, FrameMetrics.LAYOUT_MEASURE_DURATION, FrameMetrics.DRAW_DURATION, FrameMetrics.SYNC_DURATION, FrameMetrics.COMMAND_ISSUE_DURATION).sumOf { m.getMetric(it) }
            val limit = if (Build.VERSION.SDK_INT >= 31) m.getMetric(FrameMetrics.DEADLINE) else 33_000_000
            frames.add(Frame(work, m.getMetric(FrameMetrics.TOTAL_DURATION) - limit, m.getMetric(FrameMetrics.INTENDED_VSYNC_TIMESTAMP)))
        }
    }

    private fun start() {
        app = tools.startActivitySync(Intent(tools.targetContext, ProbeActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK).putExtra("szene", "")) as ProbeActivity
        assertTrue(device.wait(Until.hasObject(By.desc("Terminal")), 10_000))
        SystemClock.sleep(1000)
        tools.runOnMainSync { app.window.addOnFrameMetricsAvailableListener(listener, Handler(watcher.looper)) }
    }
    @After fun stop() { watcher.quitSafely(); tools.runOnMainSync { app.finish() }; tools.waitForIdleSync() }

    private fun say(text: String) = tools.sendStatus(0, Bundle().apply { putString("stream", "\n    $text\n") })
    private fun ms(ns: Long) = String.format(Locale.ROOT, "%.1f ms", ns / 1e6)
    private fun report(what: String) {
        val all = synchronized(frames) { frames.toList() }
        if (all.isEmpty()) { say("$what: kein Bild"); return }
        val f = all.map { it.work }.sorted()
        // Lücken zwischen zwei Bildern, solange durchgehend gezeichnet wird
        val gaps = all.zipWithNext { a, b -> b.at - a.at }.filter { it < 200_000_000 }
        say("$what: ${f.size} Bilder, Arbeit je Bild: Mitte ${ms(f[f.size / 2])}, 90 % unter ${ms(f[f.size * 9 / 10])}, 99 % unter ${ms(f[f.size * 99 / 100])}, längstes ${ms(f.last())}; über der Frist ${all.count { it.late > 0 }}, ausgelassene Takte ${gaps.count { it > 25_000_000 }} von ${gaps.size}")
    }
    private val line = "\u001b[32m✓\u001b[0m test/alarm/group.test.ts \u001b[2m(12 tests)\u001b[0m \u001b[38;2;175;135;255mStörung an Stütze 4\u001b[0m 38ms\r\n".encodeToByteArray()
    /** Schickt alles wie der Kern in Stücken von einem eigenen Thread und wartet, bis es verarbeitet ist */
    private fun send(size: Int): Long {
        val end = "E${SystemClock.uptimeMillis()}"
        val t = SystemClock.uptimeMillis()
        thread { for (i in 0 until size step 65_536) app.state.data(ByteArray(minOf(65_536, size - i)) { line[(i + it) % line.size] }); app.state.data("\u001b]2;$end\u0007".encodeToByteArray()) }
        while (app.state.title != end) { SystemClock.sleep(5); assertTrue("hängt", SystemClock.uptimeMillis() - t < 60_000) }
        return SystemClock.uptimeMillis() - t
    }

    /** Fünf Megabyte am Stück: Der Hauptthread bleibt ansprechbar */
    @Test fun flood() {
        start()
        val main = Handler(Looper.getMainLooper())
        var worst = 0L
        var beats = 0
        val beat = object : Runnable { var due = 0L; override fun run() { val now = SystemClock.uptimeMillis(); if (due != 0L) worst = maxOf(worst, now - due); beats++; due = now + 5; main.postDelayed(this, 5) } }
        main.post(beat)
        frames.clear()
        val took = send(5 shl 20)
        main.removeCallbacks(beat)
        say("5 MB in $took ms, der Hauptthread war höchstens $worst ms beschäftigt ($beats Schläge)")
        report("Bilder dabei")
        assertTrue("Hauptthread stand $worst ms", worst < 500)
    }
    @Test fun scrolling() {
        start(); send(3 shl 20); SystemClock.sleep(500)
        frames.clear()
        val x = device.displayWidth / 2
        val a = device.displayHeight / 3
        for (i in 0 until 6) { val up = i < 3; drag(x.toFloat(), if (up) a else 2 * a, if (up) 2 * a else a); SystemClock.sleep(1200) }
        report("Rollen mit Schwung")
        assertTrue("${frames.size} Bilder", frames.size > 100)
    }
    /** Ein Finger, der alle 8 ms einen Punkt meldet wie ein echter Schirm. `UiDevice.swipe` wartet nach jedem Punkt auf das Bild und misst dann sich selbst. */
    private fun drag(x: Float, from: Int, to: Int) {
        val down = SystemClock.uptimeMillis()
        val steps = 40
        for (i in 0..steps) {
            val at = down + i * 8L
            SystemClock.sleep(maxOf(0, at - SystemClock.uptimeMillis()))
            val e = MotionEvent.obtain(down, at, when (i) { 0 -> MotionEvent.ACTION_DOWN; steps -> MotionEvent.ACTION_UP; else -> MotionEvent.ACTION_MOVE }, x, from + (to - from) * i / steps.toFloat(), 0)
            e.source = InputDevice.SOURCE_TOUCHSCREEN
            tools.uiAutomation.injectInputEvent(e, false); e.recycle()
        }
    }
    /** Der Verlauf ist voll, danach darf nichts mehr wachsen */
    @Test fun memory() {
        start()
        fun used(): Long { repeat(3) { Runtime.getRuntime().gc(); System.runFinalization(); SystemClock.sleep(150) }; val r = Runtime.getRuntime(); return r.totalMemory() - r.freeMemory() + Debug.getNativeHeapAllocatedSize() }
        val empty = used()
        send(3 shl 20); val full = used()
        send(20 shl 20); val later = used()
        say("Speicher: voller Verlauf ${(full - empty) / 1024} KB, nach 20 MB weiteren ${(later - empty) / 1024} KB")
        assertTrue("${(full - empty) shr 20} MB", full - empty < 40 shl 20)
        assertTrue("wächst um ${(later - full) / 1024} KB", later - full < 4 shl 20)
    }
    /** Claude arbeitet, niemand schaut zu: kein einziges Bild */
    @Test fun nothingWhenHidden() {
        start(); device.pressHome(); SystemClock.sleep(1500)
        frames.clear()
        repeat(60) { app.state.data("\r\u001b[2K✻ Denke nach ($it s)".encodeToByteArray()); SystemClock.sleep(50) }
        assertEquals(0, frames.size)
        say("Verdeckt: 60 Ausgaben, ${frames.size} Bilder")
    }
    /** Sichtbar, aber es kommt nichts: Auch dann ist Ruhe */
    @Test fun nothingWhenIdle() {
        start(); app.state.data("\u001b[?25l".encodeToByteArray()); SystemClock.sleep(500)
        frames.clear(); SystemClock.sleep(3000)
        say("Leerlauf: ${frames.size} Bilder in 3 s")
        assertTrue("${frames.size}", frames.size <= 1)
    }
}
