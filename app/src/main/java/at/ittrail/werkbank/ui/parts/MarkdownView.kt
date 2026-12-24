package at.ittrail.werkbank.ui.parts

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.DisableSelection
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import at.ittrail.werkbank.state.LocalStore
import at.ittrail.werkbank.text.Align
import at.ittrail.werkbank.text.Block
import at.ittrail.werkbank.text.Run
import at.ittrail.werkbank.text.t
import at.ittrail.werkbank.ui.Colors
import at.ittrail.werkbank.ui.LocalColors
import at.ittrail.werkbank.ui.Mono
import at.ittrail.werkbank.ui.Type

/** Ein Block Markdown. Jeder ist im Verlauf ein eigener Eintrag, damit auch sehr lange Antworten flüssig rollen. */
@Composable
fun BlockView(b: Block, onLink: (String) -> Unit, modifier: Modifier = Modifier) {
  val c = LocalColors.current
  when (b) {
    is Block.Head -> SelectionContainer(modifier.padding(top = 6.dp)) { Words(b.runs, onLink, if (b.level <= 1) Type.title else if (b.level == 2) Type.head else Type.sub.copy(fontSize = Type.body.fontSize), Modifier.semantics { heading() }) }
    is Block.Para -> SelectionContainer(modifier) { Words(b.runs, onLink) }
    is Block.Item -> Row(modifier.padding(start = (b.depth * 18).dp), Arrangement.spacedBy(8.dp)) {
      Text(b.mark, Modifier.widthIn(min = 20.dp), c.ink2, style = Type.read, textAlign = TextAlign.End); SelectionContainer(Modifier.weight(1f)) { Words(b.runs, onLink) }
    }
    is Block.Code -> CodeBox(b, modifier)
    is Block.Quote -> Column(modifier.drawBehind { drawRect(c.line2, size = Size(3.dp.toPx(), size.height)) }.padding(start = 14.dp), Arrangement.spacedBy(8.dp)) { for (x in b.blocks) BlockView(x, onLink) }
    is Block.Table -> TableBox(b, onLink, modifier)
    Block.Rule -> Divider(modifier.padding(vertical = 8.dp))
  }
}

@Composable
private fun CodeBox(b: Block.Code, modifier: Modifier) {
  val c = LocalColors.current; val store = LocalStore.current
  Column(modifier.fillMaxWidth().background(c.table2, RoundedCornerShape(7.dp))) {
    DisableSelection {
      Row(Modifier.fillMaxWidth().padding(start = 14.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(b.lang, Modifier.weight(1f), c.ink2, style = Type.small); IconButton("copy", t("app.copyCode"), { store.copy(b.text) }, tint = c.ink2, size = 18.dp)
      }
    }
    SelectionContainer(Modifier.horizontalScroll(rememberScrollState())) { Text(b.text, Modifier.padding(start = 14.dp, end = 14.dp, bottom = 14.dp), c.ink, style = Type.mono, softWrap = false) }
  }
}

@Composable
fun Words(runs: List<Run>, onLink: (String) -> Unit, style: TextStyle = Type.read, modifier: Modifier = Modifier) {
  val c = LocalColors.current
  Text(remember(runs, c, onLink) { annotate(runs, c, onLink) }, modifier, c.ink, style = style)
}
private fun annotate(runs: List<Run>, c: Colors, onLink: (String) -> Unit): AnnotatedString = buildAnnotatedString {
  for (r in runs) {
    val s = SpanStyle(
      fontWeight = if (r.bold) FontWeight.Bold else null, fontStyle = if (r.italic) FontStyle.Italic else null, textDecoration = if (r.strike) TextDecoration.LineThrough else null,
      fontFamily = if (r.code) Mono else null, fontSize = if (r.code) .88.em else androidx.compose.ui.unit.TextUnit.Unspecified, background = if (r.code) c.table3 else androidx.compose.ui.graphics.Color.Unspecified,
    )
    // Schmale Leerzeichen an den Rändern geben dem Kasten um Code etwas Luft
    val body: AnnotatedString.Builder.() -> Unit = { withStyle(s) { append(if (r.code) "\u2009${r.text}\u2009" else r.text) } }
    val url = r.url
    if (url == null) body() else withLink(LinkAnnotation.Clickable(url, TextLinkStyles(SpanStyle(color = c.green, textDecoration = TextDecoration.Underline))) { onLink(url) }) { body() }
  }
}

/** Tabelle in ihrer natürlichen Breite, waagrecht zu schieben. Lange Zellen brechen um, bevor eine Spalte den Bildschirm füllt. */
@Composable
private fun TableBox(b: Block.Table, onLink: (String) -> Unit, modifier: Modifier) {
  val c = LocalColors.current; val n = b.head.size; val rows = listOf(b.head) + b.rows
  SelectionContainer(modifier) {
    Box(Modifier.horizontalScroll(rememberScrollState())) {
      Layout({
        for ((i, r) in rows.withIndex()) for ((k, cell) in r.withIndex()) Box(Modifier.padding(end = if (k == n - 1) 0.dp else 20.dp, top = 8.dp, bottom = 8.dp), when (b.align.getOrNull(k)) { Align.End -> Alignment.TopEnd; Align.Center -> Alignment.TopCenter; else -> Alignment.TopStart }) { Words(cell, onLink, if (i == 0) Type.sub else Type.body) }
        for (i in rows.indices) Divider(color = if (i == 0) c.line2 else c.line)
      }) { all, room ->
        val cells = all.take(rows.size * n); val most = (280.dp * fontScale.coerceAtLeast(1f)).roundToPx()
        val wide = IntArray(n) { k -> rows.indices.maxOf { cells[it * n + k].maxIntrinsicWidth(Constraints.Infinity) }.coerceAtMost(most) }
        val placed = cells.mapIndexed { i, m -> m.measure(Constraints(minWidth = wide[i % n], maxWidth = wide[i % n])) }
        val high = IntArray(rows.size) { r -> (0 until n).maxOf { placed[r * n + it].height } }; val width = wide.sum().coerceAtLeast(room.minWidth)
        val lines = all.drop(cells.size).map { it.measure(Constraints(minWidth = width, maxWidth = width)) }
        layout(width, high.sum()) { var y = 0; for (r in rows.indices) { var x = 0; for (k in 0 until n) { placed[r * n + k].place(x, y); x += wide[k] }; y += high[r]; lines[r].place(0, y - lines[r].height) } }
      }
    }
  }
}
