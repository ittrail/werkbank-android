package at.ittrail.werkbank.ui.screens

import androidx.annotation.OptIn
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.compose.PlayerSurface
import at.ittrail.werkbank.kern.Client
import at.ittrail.werkbank.kern.FileKind
import at.ittrail.werkbank.kern.Meeting
import at.ittrail.werkbank.kern.MeetingShot
import at.ittrail.werkbank.kern.Part
import at.ittrail.werkbank.state.LocalNav
import at.ittrail.werkbank.state.LocalStore
import at.ittrail.werkbank.state.Sheet
import at.ittrail.werkbank.state.give
import at.ittrail.werkbank.state.live
import at.ittrail.werkbank.state.rights
import at.ittrail.werkbank.state.tried
import at.ittrail.werkbank.text.Markdown
import at.ittrail.werkbank.text.clock
import at.ittrail.werkbank.text.dateTime
import at.ittrail.werkbank.text.t
import at.ittrail.werkbank.ui.Entry
import at.ittrail.werkbank.ui.LocalColors
import at.ittrail.werkbank.ui.Type
import at.ittrail.werkbank.ui.openLink
import at.ittrail.werkbank.ui.parts.Act
import at.ittrail.werkbank.ui.parts.Black
import at.ittrail.werkbank.ui.parts.BlockView
import at.ittrail.werkbank.ui.parts.Button
import at.ittrail.werkbank.ui.parts.Ellipsis
import at.ittrail.werkbank.ui.parts.Empty
import at.ittrail.werkbank.ui.parts.HeadText
import at.ittrail.werkbank.ui.parts.IconButton
import at.ittrail.werkbank.ui.parts.Menu
import at.ittrail.werkbank.ui.parts.OnLacquer
import at.ittrail.werkbank.ui.parts.Page
import at.ittrail.werkbank.ui.parts.Segments
import at.ittrail.werkbank.ui.parts.Text
import at.ittrail.werkbank.ui.parts.TimeLine
import at.ittrail.werkbank.ui.parts.ZoomImage
import at.ittrail.werkbank.ui.parts.clean
import at.ittrail.werkbank.ui.parts.lacquer
import at.ittrail.werkbank.ui.parts.pageInsets
import at.ittrail.werkbank.ui.parts.readable
import kotlin.math.abs
import kotlinx.coroutines.delay

/** Die Zeit einer Aufnahme. Lädt gerade eine Spur, steht sie: Liefe sie weiter, sprängen die Spuren danach hinterher, und was dazwischen gesagt wurde, fehlte. */
internal class Tape(private val clock: () -> Long) {
  var at = 0.0; private set
  private var since = 0L
  fun seek(s: Double) { at = s; since = clock() }
  /** lead: Stelle der Spur, die den Takt gibt. Läuft gerade keine, etwa vor dem ersten Ton, zählt die Uhr. */
  fun step(waits: Boolean, lead: Double?): Double { val now = clock(); at = if (waits) at else lead ?: (at + (now - since) / 1000.0); since = now; return at }
}

/** Spielt alle Tonspuren und das gewählte Bildschirmvideo auf einer Zeitachse ab. Die erste Spur gibt den Takt, die anderen folgen ihr. */
@Stable
class Recording(ctx: android.content.Context, client: Client, private val m: Meeting) {
  private class Track(val p: ExoPlayer, val from: Double, val to: Double)
  private fun player(rel: String) = ExoPlayer.Builder(ctx).build().apply {
    val ask = { client.mediaUrl(FileKind.MEETING, m.id, rel) }; var url = ask(); setMediaItem(MediaItem.fromUri(url)); prepare()
    // Nach einer Pause kann eine andere App den Port haben, dann gelten neue Adressen
    addListener(object : Player.Listener { override fun onPlayerError(error: PlaybackException) { val now = ask(); if (now != url) { url = now; setMediaItem(MediaItem.fromUri(now), currentPosition); prepare() } } })
  }
  private val ctx = ctx.applicationContext
  private val client = client
  private val sounds = m.audio.map { a -> Track(player(a.file), a.offsetS, Double.MAX_VALUE) }
  private val films = HashMap<Int, Track>()
  val length = maxOf(m.durationS, m.videos.maxOfOrNull { it.stopS } ?: 0.0, m.shots.maxOfOrNull { it.atS } ?: 0.0)
  var at by mutableDoubleStateOf(0.0); private set
  var on by mutableStateOf(false); private set
  var film by mutableIntStateOf(m.videos.withIndex().maxByOrNull { it.value.stopS - it.value.startS }?.index ?: -1); private set
  private val tape = Tape(android.os.SystemClock::elapsedRealtime)

  fun video(): ExoPlayer? = m.videos.getOrNull(film)?.let { v -> films.getOrPut(film) { Track(player(v.file).apply { volume = 0f }, v.startS, v.stopS) }.p }
  fun pick(i: Int) { films[film]?.p?.pause(); film = i; follow(true) }
  fun toggle() { if (on) pause() else { if (at >= length - .2) at = 0.0; on = true; seek(at) } }
  fun pause() { on = false; (sounds + films.values).forEach { it.p.pause() } }
  fun seek(s: Double) { at = s.coerceIn(0.0, length); tape.seek(at); follow(true) }
  private fun tracks() = sounds + listOfNotNull(films[film])
  private fun end(x: Track) = x.p.duration.let { if (it == C.TIME_UNSET) Double.MAX_VALUE else it / 1000.0 }
  /** Hat die Spur an dieser Stelle etwas zu spielen? */
  private fun due(x: Track) = at - x.from >= 0 && at - x.from < end(x) && at <= x.to
  private fun waits() = tracks().any { due(it) && it.p.playbackState == Player.STATE_BUFFERING }
  /** Einige Male je Sekunde: Zeit weiterdrehen und nachziehen, was mehr als ein Drittel danebenliegt */
  fun tick() {
    if (!on) return
    at = tape.step(waits(), tracks().firstOrNull { it.p.isPlaying }?.let { it.from + it.p.currentPosition / 1000.0 })
    if (at >= length) { pause(); at = length } else follow(false)
  }
  private fun follow(hard: Boolean) {
    video(); val waits = waits()
    for (x in tracks()) {
      val here = at - x.from; val end = end(x)
      if (hard || abs(x.p.currentPosition / 1000.0 - here) > .34) x.p.seekTo((here.coerceIn(0.0, if (end == Double.MAX_VALUE) here.coerceAtLeast(0.0) else end) * 1000).toLong())
      // Alle warten auf die langsamste, geladen wird auch im Stehen
      x.p.playWhenReady = on && due(x) && !waits
    }
  }
  fun close() { (sounds + films.values).forEach { it.p.release() } }
}

@OptIn(UnstableApi::class)
@Composable
fun MeetingScreen(id: String) {
  val store = LocalStore.current; val nav = LocalNav.current; val res = LocalResources.current; val ctx = LocalContext.current; val c = LocalColors.current; val client = store.client ?: return
  val m = live(Part.FINDS, id) { meetingOf(id) }; val r = rights(id)
  if (m == null) { Page(t("common.meeting")) { if (r.online) Empty(t("media.meetingGone"), t("media.meetingGoneText")) else Missing(r, t("remote.farAwayTitle", "name" to r.pc), t("media.farFile")) }; return }
  var menu by remember { mutableStateOf(false) }; var shot by remember { mutableStateOf<MeetingShot?>(null) }; var kept by rememberSaveable { mutableDoubleStateOf(0.0) }; var anyway by remember { mutableStateOf(false) }; val may = store.mayLoad || anyway
  val x = remember(m.id, r.online, may) { if (r.online && may) Recording(ctx, client, m).apply { if (kept > 0) seek(kept) } else null }
  DisposableEffect(x) { onDispose { x?.close() } }; LifecycleStartEffect(x) { onStopOrDispose { x?.pause() } }
  LaunchedEffect(x, x?.on) { while (x?.on == true) { x.tick(); kept = x.at; delay(120) } }
  Page(null, head = {
    HeadText(m.name, listOf(res.dateTime(m.at), if (m.durationS > 0) clock(m.durationS) else t("media.lengthUnknown")).filter { it.isNotEmpty() }.joinToString())
  }, actions = {
    if (r.work) IconButton("give", t("media.giveAgent"), { store.give(nav, m) })
    if (r.work) Box { IconButton("dots", t("media.more"), { menu = true }); Menu(menu, { menu = false }, clean(Act(res.t("media.rename"), "pen") { nav.sheet = Sheet.RenameMeeting(m.id) }, Unit, Act(res.t("media.toBin"), "trash", danger = true) { nav.sheet = Sheet.BinMeeting(m.id) })) }
  }) {
    if (!r.online) { Missing(r, t("remote.farAwayTitle", "name" to r.pc), t("media.farFile")); return@Page }
    if (x == null) { Empty(t("android.savingTitle"), t("android.savingText")) { Button(t("android.loadAnyway"), { anyway = true }) }; return@Page }
    val v = m.videos.getOrNull(x.film)
    if (v != null) key(x.film) {
      Box(Modifier.fillMaxWidth().background(Black).heightIn(max = 420.dp), Alignment.Center) {
        PlayerSurface(x.video()!!, Modifier.aspectRatio(if (v.height > 0u) v.width.toFloat() / v.height.toFloat() else 16 / 9f))
        // Der Hinweis bestimmt die Höhe mit, sonst schnitte ein flaches Bild bei großer Schrift den Knopf ab
        if (x.at < v.startS || x.at > v.stopS) { Box(Modifier.matchParentSize().background(Black)); Column(Modifier.padding(16.dp), Arrangement.spacedBy(14.dp), Alignment.CenterHorizontally) { Text(t(if (x.at < v.startS) "media.videoStarts" else "media.videoEnded", "time" to clock(if (x.at < v.startS) v.startS else v.stopS)), color = c.onLacquer2, style = Type.second, textAlign = TextAlign.Center); Button(t("media.toVideoStart"), { x.seek(v.startS) }, kind = at.ittrail.werkbank.ui.parts.Kind.OnLacquer) } }
      }
    }
    val sound = m.audio.isNotEmpty()
    if (sound || v != null) OnLacquer {
      Column(Modifier.fillMaxWidth().lacquer().padding(horizontal = 6.dp, vertical = 2.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
          IconButton(if (x.on) "pause" else "play", t(if (x.on) "media.pause" else "media.play"), x::toggle, fill = !x.on)
          TimeLine(x.at, x.length, x::seek, Modifier.weight(1f), c.onLacquer) { if (x.length > 0) {
            val y = center.y; val k = size.width / x.length.toFloat()
            // Wichtige Stellen als Streifen über der Achse, Screenshots als Kerben darunter
            for (s in m.attention) drawRect(c.busyOnLacquer, Offset(s.startS.toFloat() * k, y - 12.dp.toPx()), Size(maxOf(3.dp.toPx(), (s.endS - s.startS).toFloat() * k), 4.dp.toPx()))
            for (s in m.shots) drawRect(c.onLacquer, Offset(s.atS.toFloat() * k - 1.dp.toPx(), y + 7.dp.toPx()), Size(2.dp.toPx(), 7.dp.toPx()))
          } }
          Text("${clock(x.at)} / ${clock(x.length)}", Modifier.padding(horizontal = 10.dp), c.onLacquer2, style = Type.num)
        }
      }
    }
    LazyColumn(Modifier.weight(1f).fillMaxWidth().windowInsetsPadding(pageInsets), contentPadding = PaddingValues(bottom = 28.dp), horizontalAlignment = Alignment.CenterHorizontally) {
      if (m.videos.size > 1) item("areas") { Segments(m.videos.indices.map { it to res.t("media.area", "n" to it + 1) }, x.film, x::pick, Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) }
      if (m.attention.isNotEmpty()) item("spans") { Column(Modifier.fillMaxWidth().readable()) { SectionHead(t("media.important")); for (s in m.attention) Entry(t("media.importantRange", "from" to clock(s.startS), "to" to clock(s.endS)), { x.seek(s.startS) }) { Text(t("media.range", "from" to clock(s.startS), "to" to clock(s.endS)), Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(horizontal = 16.dp, vertical = 13.dp)) } } }
      if (m.shots.isNotEmpty()) item("shots") { Column { SectionHead(t("media.screenshots")); LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) { items(m.shots, { it.id }) { s -> ShotTile(m, s) { shot = s; x.seek(s.atS) } } } } }
      item("text") { Column(Modifier.fillMaxWidth().readable()) { SectionHead(t("media.transcript")); if (!m.hasText) Text(t("media.transcriptNone"), Modifier.padding(horizontal = 16.dp), c.ink2) } }
      if (m.hasText) item("words") { val words = fetch(m.id) { Markdown.parse(client.meetingText(m.id)) }; words.Show { list -> Column(Modifier.fillMaxWidth().readable().padding(horizontal = 16.dp), Arrangement.spacedBy(10.dp)) { for (b in list) BlockView(b, { openLink(store, nav, ctx, m.projectId, it) }) } } }
    }
  }
  shot?.let { s -> ShotView(m, s) { shot = null } }
}
/** Der Kern kennt Aufnahmen je Projekt; die Kennung allein genügt hier. */
private fun Client.meetingOf(id: String): Meeting? = projects().firstNotNullOfOrNull { p -> if (at.ittrail.werkbank.state.peerOf(p.id) == at.ittrail.werkbank.state.peerOf(id)) meetings(p.id).find { it.id == id } else null }

@Composable
private fun shotImage(m: Meeting, s: MeetingShot, most: Int): ImageBitmap? {
  val client = LocalStore.current.client; val img by produceState<ImageBitmap?>(null, m.id, s.id) { value = tried { client?.file(FileKind.MEETING, m.id, s.annotated.ifEmpty { s.file }) }.getOrNull()?.let { Pictures.load(it, most) } }
  return img
}
@Composable
private fun ShotTile(m: Meeting, s: MeetingShot, open: () -> Unit) {
  val c = LocalColors.current; val said = s.description.ifBlank { t("media.noCaption") }
  Entry("${t("media.screenshotAt", "time" to clock(s.atS))}, $said", open, Modifier.width(220.dp)) {
    Column { Box(Modifier.fillMaxWidth().height(130.dp).clip(RoundedCornerShape(6.dp)).background(c.table3).border(1.dp, c.line, RoundedCornerShape(6.dp))) { shotImage(m, s, 640)?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) } }; Text(clock(s.atS), Modifier.padding(top = 5.dp), style = Type.num); Text(said, color = c.ink2, style = Type.small, maxLines = 3, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis) }
  }
}
@Composable
private fun ShotView(m: Meeting, s: MeetingShot, close: () -> Unit) = Dialog(close, DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
  val c = LocalColors.current
  Column(Modifier.fillMaxSize().background(c.table)) {
    OnLacquer { Row(Modifier.fillMaxWidth().lacquer().windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)).padding(start = 16.dp, end = 4.dp, top = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) { Text(s.description.ifBlank { t("media.screenshotAt", "time" to clock(s.atS)) }, Modifier.weight(1f), style = Type.strong); IconButton("close", t("common.close"), close) } }
    Box(Modifier.weight(1f)) { shotImage(m, s, 4096)?.let { ZoomImage(it, s.description.ifBlank { t("media.screenshot") }) } }
  }
}
