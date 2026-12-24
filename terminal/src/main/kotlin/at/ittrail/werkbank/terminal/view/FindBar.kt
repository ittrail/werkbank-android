package at.ittrail.werkbank.terminal.view

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import at.ittrail.werkbank.terminal.R
import at.ittrail.werkbank.terminal.TerminalLook
import at.ittrail.werkbank.terminal.TerminalState

/** Suche im Verlauf. Enter geht zum früheren Treffer, wie am Desktop. */
@Composable
internal fun FindBar(state: TerminalState, look: TerminalLook, modifier: Modifier = Modifier) {
    val field = rememberTextFieldState()
    val query = field.text.toString()
    val focus = remember { FocusRequester() }
    val label = stringResource(R.string.terminal_find)
    LaunchedEffect(Unit) { focus.requestFocus() }
    LaunchedEffect(query) { state.find(query) }
    DisposableEffect(Unit) { onDispose { state.find("") } }
    val close = { state.searching = false; state.view?.requestFocus(); Unit }
    val ink = TextStyle(rgb(look.ink), 16.sp)
    Row(modifier.fillMaxWidth().background(rgb(look.bar)).padding(4.dp), Arrangement.spacedBy(4.dp), Alignment.CenterVertically) {
        BasicTextField(
            field,
            Modifier.weight(1f).focusRequester(focus).semantics { contentDescription = label }.onPreviewKeyEvent { e ->
                when {
                    e.type != KeyEventType.KeyDown -> false
                    e.key == Key.Enter || e.key == Key.NumPadEnter -> { state.step(back = !e.isShiftPressed); true }
                    e.key == Key.Escape -> { close(); true }
                    else -> false
                }
            },
            textStyle = ink, lineLimits = TextFieldLineLimits.SingleLine, cursorBrush = SolidColor(rgb(look.ink)),
            keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, imeAction = ImeAction.Search), onKeyboardAction = { state.step(back = true) },
            decorator = { inner ->
                Box(Modifier.background(rgb(look.keyDown), RoundedCornerShape(6.dp)).heightIn(min = 48.dp).padding(horizontal = 12.dp), Alignment.CenterStart) {
                    if (query.isEmpty()) BasicText(label, style = ink.copy(rgb(look.ink2)), maxLines = 1)
                    inner()
                }
            },
        )
        val count = state.searchVersion.let { state.search }?.takeIf { it.done }
        if (count != null && query.isNotEmpty()) BasicText(
            if (count.hits.isEmpty()) stringResource(R.string.terminal_find_none) else stringResource(R.string.terminal_find_count, count.at + 1, count.hits.size),
            Modifier.padding(horizontal = 4.dp).semantics { liveRegion = LiveRegionMode.Polite }, ink.copy(rgb(look.ink2), 14.sp),
        )
        Cap(look, stringResource(R.string.terminal_find_previous), { state.step(back = true) }) { Sign(Signs.up, look) }
        Cap(look, stringResource(R.string.terminal_find_next), { state.step(back = false) }) { Sign(Signs.down, look) }
        Cap(look, stringResource(R.string.terminal_find_close), close) { Sign(Signs.close, look) }
    }
}
