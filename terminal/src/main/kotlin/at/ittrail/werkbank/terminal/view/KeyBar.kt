package at.ittrail.werkbank.terminal.view

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import at.ittrail.werkbank.terminal.R
import at.ittrail.werkbank.terminal.TerminalLook
import at.ittrail.werkbank.terminal.TerminalState
import at.ittrail.werkbank.terminal.emu.Key

internal fun rgb(v: Int) = Color(0xFF000000 or v.toLong())

/** Tasten, die Bildschirmtastaturen fehlen. Die Tastatur selbst holt und verbirgt der Knopf rechts, der beim Schieben stehen bleibt. */
@Composable
internal fun KeyBar(state: TerminalState, look: TerminalLook, ctrl: Boolean, onCtrl: (Boolean) -> Unit, keyboard: Boolean, awaiting: Boolean, modifier: Modifier = Modifier) {
    // Ist eine Antwort unterwegs, geht nichts hinaus. Steht die Frage erst einen Augenblick da, gilt das nur für die Tasten, die sie beantworten.
    val shut = state.answering != null; val early = awaiting && !state.ready
    val press = { k: Key, shift: Boolean -> state.view?.typing?.press(k, shift) ?: state.send(k, shift) }
    val scroll = rememberScrollState()
    // Ein weicher Rand sagt, dass es dort weitergeht
    val more = Modifier.drawWithContent {
        drawContent()
        val soft = 28.dp.toPx()
        if (scroll.canScrollForward) drawRect(Brush.horizontalGradient(listOf(rgb(look.bar).copy(alpha = 0f), rgb(look.bar)), size.width - soft, size.width), Offset(size.width - soft, 0f))
        if (scroll.canScrollBackward) drawRect(Brush.horizontalGradient(listOf(rgb(look.bar), rgb(look.bar).copy(alpha = 0f)), 0f, soft), size = Size(soft, size.height))
    }
    Row(modifier.fillMaxWidth().padding(4.dp), Arrangement.spacedBy(4.dp), Alignment.CenterVertically) {
        Row(Modifier.weight(1f).clip(SHAPE).then(more).horizontalScroll(scroll), Arrangement.spacedBy(4.dp)) {
            Cap(look, stringResource(R.string.terminal_say_esc), { press(Key.ESCAPE, false) }, shut = shut, matt = early) { Word(stringResource(R.string.terminal_key_esc), look) }
            Cap(look, stringResource(R.string.terminal_say_tab), { press(Key.TAB, false) }, shut = shut) { Word(stringResource(R.string.terminal_key_tab), look) }
            Cap(look, stringResource(R.string.terminal_say_back_tab), { press(Key.TAB, true) }, shut = shut, matt = early) { Row(verticalAlignment = Alignment.CenterVertically) { Sign(Signs.shift, look, 16); Word(stringResource(R.string.terminal_key_tab), look) } }
            Cap(look, stringResource(R.string.terminal_say_ctrl), { onCtrl(!ctrl) }, latched = ctrl, shut = shut) { Word(stringResource(R.string.terminal_key_ctrl), look, ctrl) }
            // Hoch und runter zuerst: Damit wählt man bei Claude, und am schmalen Handy ist nur der Anfang der Leiste zu sehen
            Cap(look, stringResource(R.string.terminal_say_up), { press(Key.UP, false) }, repeats = true, shut = shut) { Sign(Signs.up, look) }
            Cap(look, stringResource(R.string.terminal_say_down), { press(Key.DOWN, false) }, repeats = true, shut = shut) { Sign(Signs.down, look) }
            Cap(look, stringResource(R.string.terminal_say_left), { press(Key.LEFT, false) }, repeats = true, shut = shut) { Sign(Signs.left, look) }
            Cap(look, stringResource(R.string.terminal_say_right), { press(Key.RIGHT, false) }, repeats = true, shut = shut) { Sign(Signs.right, look) }
            Cap(look, stringResource(R.string.terminal_say_slash), { state.view?.typing?.type("/") ?: state.send("/") }, shut = shut) { Word("/", look) }
            Cap(look, stringResource(R.string.terminal_paste), { state.view?.paste() }, shut = shut) { Sign(Signs.paste, look) }
        }
        Cap(look, stringResource(if (keyboard) R.string.terminal_say_keyboard_hide else R.string.terminal_say_keyboard_show), { state.view?.run { if (keyboard) hideKeyboard() else showKeyboard() } }) { Sign(if (keyboard) Signs.keyboardDown else Signs.keyboard, look) }
    }
}

/**
 * Antwort auf eine Freigabe, ohne die Tastatur zu holen. Das Gelb steht nur für „Claude braucht dich“. Ist eine Antwort unterwegs oder das Bild nicht der Stand am
 * PC, sind alle vier matt: Der nächste Tipp träfe sonst eine Frage, die noch niemand gesehen hat.
 */
@Composable
internal fun Answers(state: TerminalState, look: TerminalLook, modifier: Modifier = Modifier) {
    val haptic = LocalHapticFeedback.current
    val shut = !state.current || state.answering != null
    val tap = { send: () -> Unit -> haptic.performHapticFeedback(HapticFeedbackType.VirtualKey); state.view?.typing?.forget(); send() }
    Row(modifier.widthIn(max = 640.dp).padding(start = 4.dp, end = 4.dp, top = 4.dp), Arrangement.spacedBy(6.dp)) {
        for (n in arrayOf("1", "2", "3")) Answer(look, n, 1f, state.ready, shut, state.answering == n) { tap { state.answer(n) } }
        Answer(look, stringResource(R.string.terminal_key_enter), 1.5f, state.ready, shut, state.answering == "\r") { tap { state.answer("\r") } }
    }
}
/** @param free Sie zählt jetzt. @param shut Gesperrt, solange eine Antwort unterwegs oder der PC weg ist. Die kurze Zeit zum Lesen gehört nicht dazu: TalkBack läse sonst eine Taste als gesperrt vor, die es gleich nicht mehr ist. */
@Composable
private fun RowScope.Answer(look: TerminalLook, text: String, share: Float, free: Boolean, shut: Boolean, gone: Boolean, onClick: () -> Unit) {
    var down by remember { mutableStateOf(false) }
    val say = stringResource(R.string.terminal_say_answer, text)
    val ink = rgb(if (free || gone) look.signInk else look.ink)
    Box(
        Modifier.weight(share).defaultMinSize(minHeight = 56.dp).clip(SHAPE).background(rgb(if (!free && !gone) look.key else if (down && free) look.signDown else look.sign))
            .then(if (free) Modifier.pressing(false, { down = it }, onClick) else Modifier.border(1.dp, rgb(look.line), SHAPE))
            .clearAndSetSemantics { role = Role.Button; contentDescription = say; if (shut) disabled() else onClick { onClick(); true } },
        Alignment.Center,
    ) { if (gone) Turning(ink) else BasicText(text, style = TextStyle(if (free) ink else ink.copy(alpha = .62f), 20.sp, FontWeight.Bold), maxLines = 1) }
}
/** Der offene Kreis dort, wo eben die Ziffer stand: Dieser Tipp ist unterwegs */
@Composable
private fun Turning(ink: Color) {
    val turn by rememberInfiniteTransition(label = "unterwegs").animateFloat(0f, 360f, infiniteRepeatable(tween(1100, easing = LinearEasing)), label = "unterwegs")
    val size = with(LocalDensity.current) { 22.sp.toDp() }.coerceIn(22.dp, 33.dp)
    Canvas(Modifier.size(size)) { val w = 3.dp.toPx(); drawArc(ink, turn, 270f, false, Offset(w / 2, w / 2), Size(this.size.width - w, this.size.height - w), style = Stroke(w, cap = StrokeCap.Round)) }
}

internal val SHAPE = RoundedCornerShape(6.dp)

/** @param shut Bewirkt gerade nichts. @param matt Sieht nur so aus, denn es ist gleich vorbei: TalkBack soll sie dafür nicht als gesperrt vorlesen. */
@Composable
internal fun Cap(look: TerminalLook, say: String, onClick: () -> Unit, modifier: Modifier = Modifier, repeats: Boolean = false, latched: Boolean? = null, shut: Boolean = false, matt: Boolean = false, content: @Composable () -> Unit) {
    var down by remember { mutableStateOf(false) }
    Box(
        modifier.defaultMinSize(48.dp, 48.dp).clip(SHAPE).background(rgb(if (latched == true) look.ink else if (down) look.keyDown else look.key)).border(1.dp, rgb(look.line), SHAPE)
            .pressing(repeats, { down = it }, onClick).padding(horizontal = 8.dp)
            .clearAndSetSemantics { role = Role.Button; contentDescription = say; if (latched != null) toggleableState = ToggleableState(latched); if (shut) disabled() else onClick { onClick(); true } },
        Alignment.Center,
    ) { Box(if (shut || matt) Modifier.alpha(.62f) else Modifier, Alignment.Center) { content() } }
}
@Composable
internal fun Word(text: String, look: TerminalLook, latched: Boolean = false) = BasicText(text, style = TextStyle(rgb(if (latched) look.keyDown else look.ink), 15.sp, FontWeight.Medium), maxLines = 1)
@Composable
internal fun Sign(sign: ImageVector, look: TerminalLook, size: Int = 24) {
    // Wächst mit der Schrift, aber nur so weit, dass die Leiste eine Zeile bleibt
    val grown = with(LocalDensity.current) { size.sp.toDp() }.coerceIn(size.dp, size.dp * 1.5f)
    Image(sign, null, Modifier.size(grown), colorFilter = ColorFilter.tint(rgb(look.ink)))
}

/** Drücken, das beim Schieben der Leiste abbricht. [repeats]: Gehalten wiederholt sich die Taste. */
@Composable
private fun Modifier.pressing(repeats: Boolean, onDown: (Boolean) -> Unit, onClick: () -> Unit): Modifier {
    val click by rememberUpdatedState(onClick)
    return pointerInput(repeats) {
        awaitEachGesture {
            awaitFirstDown()
            onDown(true)
            try {
                if (!repeats) { waitForUpOrCancellation()?.let { it.consume(); click() }; return@awaitEachGesture }
                var wait = 400L
                var fired = false
                while (true) {
                    val end = withTimeoutOrNull(wait) { if (waitForUpOrCancellation() == null) CANCELLED else UP }
                    if (end == UP && !fired) click()
                    if (end != null) break
                    click(); fired = true; wait = 55
                }
            } finally { onDown(false) }
        }
    }
}
private const val UP = 1
private const val CANCELLED = 2

internal object Signs {
    private fun sign(path: String) = ImageVector.Builder(defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f)
        .addPath(addPathNodes(path), stroke = SolidColor(Color.White), strokeLineWidth = 2f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round).build()
    val left by lazy { sign("M19 12H5M11 6L5 12L11 18") }
    val right by lazy { sign("M5 12H19M13 6L19 12L13 18") }
    val up by lazy { sign("M12 19V5M6 11L12 5L18 11") }
    val down by lazy { sign("M12 5V19M6 13L12 19L18 13") }
    val shift by lazy { sign("M12 4L4 12H8.500V19H15.500V12H20Z") }
    val paste by lazy { sign("M9 5H6A1 1 0 0 0 5 6V20A1 1 0 0 0 6 21H18A1 1 0 0 0 19 20V6A1 1 0 0 0 18 5H15M9 3H15V7H9ZM12 11V17M9 14L12 17L15 14") }
    val keyboard by lazy { sign("M4 6H20A1 1 0 0 1 21 7V17A1 1 0 0 1 20 18H4A1 1 0 0 1 3 17V7A1 1 0 0 1 4 6M7 10H7.010M11 10H11.010M15 10H15.010M17.500 10H17.510M8 14H16") }
    val keyboardDown by lazy { sign("M4 3H20A1 1 0 0 1 21 4V13A1 1 0 0 1 20 14H4A1 1 0 0 1 3 13V4A1 1 0 0 1 4 3M7 7H7.010M11 7H11.010M15 7H15.010M17.500 7H17.510M8 10.500H16M9 18L12 21L15 18") }
    val close by lazy { sign("M6 6L18 18M18 6L6 18") }
    val toEnd by lazy { sign("M12 4V15M7 10.500L12 15.500L17 10.500M6 20H18") }
}
