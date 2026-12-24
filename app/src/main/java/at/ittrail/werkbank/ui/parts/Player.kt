package at.ittrail.werkbank.ui.parts

import androidx.annotation.OptIn
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import at.ittrail.werkbank.text.clock
import at.ittrail.werkbank.text.t
import at.ittrail.werkbank.ui.LocalColors
import at.ittrail.werkbank.ui.Type
import kotlinx.coroutines.delay

/** Ein Abspieler und was davon zu sehen ist. Er lebt mit der Ansicht und hält an, wenn sie verschwindet. */
@Stable
class Playing(val player: ExoPlayer) : Player.Listener {
  var on by mutableStateOf(false); private set
  var length by mutableLongStateOf(0L); private set
  var at by mutableLongStateOf(0L); private set
  var failed by mutableStateOf(false); private set
  var ratio by mutableStateOf(0f); private set
  init { player.addListener(this) }
  override fun onEvents(p: Player, events: Player.Events) { on = p.playWhenReady && p.playbackState != Player.STATE_ENDED; length = p.duration.let { if (it == C.TIME_UNSET) 0 else it }; at = p.currentPosition; p.videoSize.run { if (width > 0 && height > 0) ratio = width * pixelWidthHeightRatio / height } }
  override fun onPlayerError(error: PlaybackException) { failed = true }
  fun load(url: String, from: Long) { failed = false; player.setMediaItem(MediaItem.fromUri(url), from); player.prepare() }
  fun tick() { at = player.currentPosition }
  fun toggle() { if (on) player.pause() else { if (player.playbackState == Player.STATE_ENDED) player.seekTo(0); player.play() } }
  fun seek(ms: Long) { at = ms.coerceIn(0, maxOf(0, length)); player.seekTo(at) }
}
/** Adresse eines Mediums. War die App im Hintergrund, kann eine andere inzwischen den Port haben, dann gilt die alte nicht mehr: also nach jeder Rückkehr und nach jedem Fehler neu fragen. Meist kommt dieselbe zurück, dann ändert sich nichts. */
@Composable
fun mediaUrl(vararg keys: Any?, failed: Boolean = false, ask: () -> String): String {
  var seen by remember { mutableIntStateOf(0) }; LifecycleStartEffect(Unit) { seen++; onStopOrDispose { } }
  return remember(*keys, seen, failed) { ask() }
}

@OptIn(UnstableApi::class)
@Composable
fun rememberPlaying(vararg keys: Any?, ask: () -> String): Playing {
  val ctx = LocalContext.current; val x = remember { Playing(ExoPlayer.Builder(ctx).setAudioAttributes(AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(), true).setHandleAudioBecomingNoisy(true).build()) }
  var kept by rememberSaveable { mutableLongStateOf(0L) }
  DisposableEffect(x) { onDispose { x.player.release() } }
  val url = mediaUrl(*keys, failed = x.failed, ask = ask); LaunchedEffect(x, url) { x.load(url, kept) }
  LaunchedEffect(x, x.on) { while (x.on) { x.tick(); kept = x.at; delay(200) } }
  LifecycleStartEffect(x) { onStopOrDispose { x.player.pause() } }
  return x
}

/** Zeitachse zum Ziehen. `marks` zeichnet dahinter, was es dort gibt, etwa Screenshots und wichtige Stellen einer Aufnahme. */
@Composable
fun TimeLine(at: Double, length: Double, seek: (Double) -> Unit, modifier: Modifier = Modifier, color: Color = LocalColors.current.green, marks: DrawScope.() -> Unit = {}) {
  val c = LocalColors.current; val label = t("media.timeline"); val said = "${clock(at)} / ${clock(length)}"
  Canvas(modifier.fillMaxWidth().height(48.dp).semantics { contentDescription = label; stateDescription = said; progressBarRangeInfo = ProgressBarRangeInfo(at.toFloat(), 0f..length.toFloat().coerceAtLeast(.1f)); setProgress { seek(it.toDouble()); true } }
    .pointerInput(length) { awaitEachGesture { val d = awaitFirstDown(); val go = { x: Float -> seek((x / size.width).coerceIn(0f, 1f) * length) }; d.consume(); go(d.position.x); horizontalDrag(d.id) { it.consume(); go(it.position.x) } } }) {
    val y = center.y; val h = 4.dp.toPx(); val x = if (length > 0) (at / length).toFloat().coerceIn(0f, 1f) * size.width else 0f
    drawRoundRect(c.line2, Offset(0f, y - h / 2), Size(size.width, h), CornerRadius(h / 2)); marks(); drawRoundRect(color, Offset(0f, y - h / 2), Size(x, h), CornerRadius(h / 2))
    drawRoundRect(color, Offset(x.coerceIn(3.dp.toPx(), size.width - 3.dp.toPx()) - 3.dp.toPx(), y - 11.dp.toPx()), Size(6.dp.toPx(), 22.dp.toPx()), CornerRadius(2.dp.toPx()))
  }
}
@Composable
fun Controls(x: Playing, modifier: Modifier = Modifier) {
  val c = LocalColors.current
  Row(modifier.fillMaxWidth().padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
    IconButton(if (x.on) "pause" else "play", t(if (x.on) "media.pause" else "media.play"), x::toggle, fill = !x.on, tint = c.ink); TimeLine(x.at / 1000.0, x.length / 1000.0, { x.seek((it * 1000).toLong()) }, Modifier.weight(1f))
    Text("${clock(x.at / 1000.0)} / ${clock(x.length / 1000.0)}", Modifier.padding(horizontal = 10.dp), c.ink2, style = Type.num)
  }
}
val Black = Color(0xFF0B0F0D)
