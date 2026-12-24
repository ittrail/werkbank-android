package at.ittrail.werkbank.terminal

import android.content.res.Configuration
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import at.ittrail.werkbank.terminal.view.Answers
import at.ittrail.werkbank.terminal.view.Cap
import at.ittrail.werkbank.terminal.view.FindBar
import at.ittrail.werkbank.terminal.view.KeyBar
import at.ittrail.werkbank.terminal.view.Outside
import at.ittrail.werkbank.terminal.view.SHAPE
import at.ittrail.werkbank.terminal.view.Sign
import at.ittrail.werkbank.terminal.view.Signs
import at.ittrail.werkbank.terminal.view.TerminalView
import at.ittrail.werkbank.terminal.view.Word
import at.ittrail.werkbank.terminal.view.rgb

/**
 * Das Terminal samt Tastenleiste. Den Platz für die Bildschirmtastatur nimmt es sich selbst.
 *
 * @param fontSize Schriftgröße in sp. Zwei Finger verstellen sie, [onFontSize] meldet den neuen Wert zum Merken.
 * @param readOnly Nur ansehen: keine Eingaben, die Größe bleibt, wie sie ist
 * @param awaiting Claude wartet auf eine Freigabe: 1, 2, 3 und Enter stehen groß bereit, und die Frage ist auch dann zu lesen, wenn ein anderes Gerät die Größe bestimmt
 * @param announce Neue Zeilen ansagen, für TalkBack
 * @param onLink Ein Verweis wurde angetippt. Er stammt aus der Ausgabe eines Programms, also von irgendwem.
 * @param onImage Ein Bild aus Zwischenablage oder Tastatur. Der Zugriff gilt nur kurz, also gleich kopieren. `null`: keine Bilder.
 * @param front Hierher gehört die Tastatur. Stehen zwei Terminals nebeneinander, ist es nur bei einem `true`.
 * @param keyBar `false` lässt die Tastenleiste weg. Mit einer echten Tastatur verschwindet sie von selbst.
 */
@Composable
fun TerminalScreen(
    state: TerminalState,
    modifier: Modifier = Modifier,
    look: TerminalLook = TerminalLook.day(),
    fontSize: Float = 13f,
    onFontSize: (Float) -> Unit = {},
    readOnly: Boolean = false,
    awaiting: Boolean = false,
    announce: Boolean = false,
    onLink: (String) -> Unit = {},
    onImage: ((Uri) -> Unit)? = null,
    keyBar: Boolean = true,
    front: Boolean = true,
) = key(state) {
    var ctrl by remember { mutableStateOf(false) }
    var up by remember { mutableStateOf(false) }
    val link by rememberUpdatedState(onLink)
    val image by rememberUpdatedState(onImage)
    val sized by rememberUpdatedState(onFontSize)
    val outside = remember {
        object : Outside {
            override fun link(uri: String) = link(uri)
            override fun image(uri: Uri) { image?.invoke(uri) }
            override val takesImages get() = image != null
            override fun fontSize(size: Float) = sized(size)
            override fun ctrlUsed() { ctrl = false }
            override fun scrolled(away: Boolean) { up = away }
        }
    }
    SideEffect { state.readOnly = readOnly; state.awaiting = awaiting }
    val ime = WindowInsets.ime
    val density = LocalDensity.current
    val keyboard by remember(ime, density) { derivedStateOf { ime.getBottom(density) > 0 } }
    val real = LocalConfiguration.current.let { it.keyboard != Configuration.KEYBOARD_NOKEYS && it.hardKeyboardHidden == Configuration.HARDKEYBOARDHIDDEN_NO }
    val open = !readOnly && state.endCode == null
    // An einer echten Tastatur schreibt man los, ohne vorher zu tippen. Wechselt die Hälfte, wandert auch die Tastatur auf dem Bildschirm mit, sonst landete die nächste Antwort im falschen Terminal.
    var behind by remember { mutableStateOf(!front) }
    LaunchedEffect(real, open, front) { if (front && open && !state.searching && (real || behind && keyboard)) state.view?.requestFocus(); behind = !front }
    // Zu Ende: Es gibt nichts mehr zu tippen. Reißt nur die Verbindung kurz ab, bleibt die Tastatur stehen.
    LaunchedEffect(state.endCode != null) { if (state.endCode != null && front) state.view?.hideKeyboard() }

    Column(modifier.fillMaxSize().background(rgb(look.bar)).windowInsetsPadding(WindowInsets.ime.union(WindowInsets.navigationBars).only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal))) {
        // Am quer gehaltenen Handy gehört jede Zeile dem Terminal: Der Streifen schrumpft auf seinen Knopf, der darauf liegt. Tippt jemand, weicht auch der, und mit ihm die großen Tasten; Ziffern hat die Tastatur selbst.
        val short = LocalWindowInfo.current.containerDpSize.height < 480.dp
        val elsewhere = state.sizedElsewhere && state.endCode == null && !(keyboard && (short || density.fontScale >= 1.45f))
        val take = if (readOnly) null else state.port::takeSize
        // Mit großer Schrift blieben neben Satz und Knopf nur ein, zwei Zeilen von der Frage
        val bare = short || awaiting && density.fontScale >= 1.45f
        if (elsewhere && !bare) SizedElsewhere(look, take)
        if (state.searching) FindBar(state, look)
        Box(Modifier.weight(1f).fillMaxWidth().clipToBounds().background(rgb(look.background))) {
            // Was verworfen wurde, steht länger da und darf die nächste Frage nicht verdecken. Das Terminal rückt darum hoch, soweit es unten voll ist, statt kleiner zu werden: Eine neue Größe ließe das Programm neu zeichnen.
            val lost = state.refused && open; var above by remember { mutableIntStateOf(0) }
            AndroidView(
                { TerminalView(it, state, outside) }, Modifier.offset { IntOffset(0, if (lost) minOf(0, state.blank - above) else 0) }.fillMaxSize().clipToBounds(),
                update = { v -> v.setup(look, fontSize); v.typing.ctrl = ctrl; v.asking = awaiting; v.writing = keyboard && front && !readOnly; if (v.announcing != announce) v.announcing = announce },
            )
            if (up) Cap(look, stringResource(R.string.terminal_to_end), { state.view?.toEnd() }, Modifier.align(Alignment.BottomEnd).padding(12.dp)) { Sign(Signs.toEnd, look) }
            if (elsewhere && bare && take != null) TakeSize(look, stringResource(R.string.terminal_sized_elsewhere), Modifier.align(Alignment.TopEnd).padding(end = 6.dp), take)
            // Er liegt über der letzten Zeile, statt Platz zu nehmen: Sonst bekäme das Programm mitten in der Antwort eine neue Größe
            // Leer bleibt er stehen: TalkBack sagt nur an, was sich ändert, nicht, was neu dazukommt
            val note = if (lost) R.string.terminal_refused else if (state.slow && awaiting) R.string.terminal_answering else null
            BasicText(note?.let { stringResource(it) }.orEmpty(), Modifier.align(Alignment.BottomStart).then(if (note == null) Modifier else Modifier.fillMaxWidth().background(rgb(look.bar)).onSizeChanged { above = it.height }.padding(horizontal = 14.dp, vertical = 8.dp)).semantics { liveRegion = LiveRegionMode.Polite }, TextStyle(rgb(look.ink), 15.sp))
            if (announce && state.spoken.isNotEmpty()) Box(Modifier.size(1.dp).semantics { liveRegion = LiveRegionMode.Polite; contentDescription = state.spoken })
        }
        if (open && awaiting && !(short && keyboard)) Answers(state, look)
        if (open && keyBar && !(real && !keyboard)) KeyBar(state, look, ctrl, { ctrl = it }, keyboard, awaiting)
        else if (open && awaiting) Box(Modifier.heightIn(min = 4.dp))
    }
}

/** Dass ein anderes Gerät die Größe bestimmt, und der Weg, sie hierher zu holen. Wird es eng, rutscht der Knopf unter den Satz. */
@Composable
private fun SizedElsewhere(look: TerminalLook, take: (() -> Unit)?) = FlowRow(
    Modifier.fillMaxWidth().background(rgb(look.bar)).border(1.dp, rgb(look.line)).heightIn(min = 32.dp).padding(start = 14.dp, end = 8.dp),
    Arrangement.SpaceBetween, Arrangement.Top, Alignment.CenterVertically,
) {
    BasicText(stringResource(R.string.terminal_sized_elsewhere), Modifier.padding(end = 10.dp, top = 4.dp, bottom = 4.dp), TextStyle(rgb(look.ink), 14.sp))
    if (take != null) TakeSize(look, null, Modifier, take)
}
/** Zu treffen ist er auf 48 dp, zu sehen etwas niedriger, damit er im Streifen als Knopf steht. why: gesagt, wo der Satz daneben fehlt */
@Composable
private fun TakeSize(look: TerminalLook, why: String?, modifier: Modifier, take: () -> Unit) = Box(modifier.heightIn(min = 48.dp).clip(SHAPE).clickable(role = Role.Button, onClickLabel = why, onClick = take), Alignment.Center) {
    Box(Modifier.padding(vertical = 4.dp).background(rgb(look.key), SHAPE).border(1.dp, rgb(look.ink).copy(alpha = .7f), SHAPE).padding(horizontal = 14.dp, vertical = 8.dp)) { Word(stringResource(R.string.terminal_take_size), look) }
}
