package at.ittrail.werkbank.terminal.emu

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BoxesTest {
    private val sizes = listOf(Triple(20, 45, 3), Triple(11, 25, 1), Triple(8, 18, 1), Triple(16, 37, 2), Triple(33, 75, 4))

    private fun pixels(code: Int, w: Int, h: Int, t: Int): Array<BooleanArray> {
        val out = Array(h) { BooleanArray(w) }
        val r = Boxes.rects(code, w, h, t) ?: error("U+%04X wird nicht gezeichnet".format(code))
        for (i in r.indices step 4) for (y in r[i + 1] until r[i + 3]) for (x in r[i] until r[i + 2]) {
            assertTrue("U+%04X ragt hinaus".format(code), x in 0 until w && y in 0 until h)
            out[y][x] = true
        }
        return out
    }
    /** Die vier Ränder als Muster: An ihnen treffen sich Nachbarn */
    private fun edges(p: Array<BooleanArray>) = listOf(p.map { it.first() }, p.first().toList(), p.map { it.last() }, p.last().toList())
    /** Ohne die Ecken, an denen ein Block zwei Ränder berührt */
    private val name = Regex("(LEFT|UP|RIGHT|DOWN|HORIZONTAL|VERTICAL)")

    /** Jeder Arm endet am Rand, und zwar an derselben Stelle wie der des Nachbarn. Welche Arme ein Zeichen hat, sagt sein Unicode-Name. */
    @Test fun armsMeetTheirNeighbours() {
        for ((w, h, t) in sizes) {
            val horizontal = edges(pixels(0x2500, w, h, t))
            val vertical = edges(pixels(0x2502, w, h, t))
            val heavyH = edges(pixels(0x2501, w, h, t))
            val heavyV = edges(pixels(0x2503, w, h, t))
            val doubleH = edges(pixels(0x2550, w, h, t))
            val doubleV = edges(pixels(0x2551, w, h, t))
            val nothing = listOf(List(h) { false }, List(w) { false }, List(h) { false }, List(w) { false })
            for (code in 0x2500..0x257F) {
                val title = Character.getName(code)!!
                if ("DASH" in title || "ARC" in title || "DIAGONAL" in title) continue
                val at = edges(pixels(code, w, h, t))
                for ((i, dirs) in listOf(listOf("LEFT", "HORIZONTAL"), listOf("UP", "VERTICAL"), listOf("RIGHT", "HORIZONTAL"), listOf("DOWN", "VERTICAL")).withIndex()) {
                    val flat = i % 2 == 0
                    val allowed = if (name.findAll(title).none { it.value in dirs }) listOf(nothing[i])
                    else listOfNotNull(
                        (if (flat) horizontal else vertical)[i].takeIf { "LIGHT" in title || "SINGLE" in title },
                        (if (flat) heavyH else heavyV)[i].takeIf { "HEAVY" in title },
                        (if (flat) doubleH else doubleV)[i].takeIf { "DOUBLE" in title },
                    )
                    assertTrue("$title, Rand $i bei $w×$h", at[i] in allowed)
                }
            }
        }
    }
    /** Alles hängt zusammen: Von jedem Punkt kommt man zu jedem anderen, außer bei doppelten und gestrichelten Linien */
    @Test fun noGapsInTheMiddle() {
        for ((w, h, t) in sizes) for (code in 0x2500..0x257F) {
            val title = Character.getName(code)!!
            if ("DASH" in title || "ARC" in title || "DIAGONAL" in title || "DOUBLE" in title) continue
            val p = pixels(code, w, h, t)
            val todo = ArrayDeque<Pair<Int, Int>>()
            var seen = 0
            loop@ for (y in 0 until h) for (x in 0 until w) if (p[y][x]) { todo.add(x to y); p[y][x] = false; break@loop }
            while (todo.isNotEmpty()) {
                val (x, y) = todo.removeFirst(); seen++
                for ((nx, ny) in listOf(x + 1 to y, x - 1 to y, x to y + 1, x to y - 1)) if (ny in 0 until h && nx in 0 until w && p[ny][nx]) { p[ny][nx] = false; todo.add(nx to ny) }
            }
            assertTrue(title, seen > 0)
            assertEquals("$title hat eine Lücke bei $w×$h", 0, p.sumOf { r -> r.count { it } })
        }
    }
    /** Halbe Blöcke ergänzen sich ohne Lücke und ohne Überlappung */
    @Test fun blocksComplementEachOther() {
        for ((w, h, t) in sizes) for ((a, b) in listOf(0x2580 to 0x2584, 0x258C to 0x2590, 0x2596 to 0x259C, 0x2597 to 0x259B, 0x2598 to 0x259F, 0x259D to 0x2599, 0x259A to 0x259E)) {
            val x = pixels(a, w, h, t); val y = pixels(b, w, h, t)
            for (r in 0 until h) for (c in 0 until w) assertTrue("U+%04X und U+%04X bei $c,$r".format(a, b), x[r][c] != y[r][c])
        }
    }
    @Test fun fullBlockAndShades() {
        assertEquals(listOf(0, 0, 20, 45), Boxes.rects(0x2588, 20, 45, 3)!!.toList())
        assertEquals(listOf(.25f, .5f, .75f, 0f), listOf(0x2591, 0x2592, 0x2593, 0x2588).map(Boxes::shade))
    }
}
