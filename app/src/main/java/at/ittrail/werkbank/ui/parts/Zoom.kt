package at.ittrail.werkbank.ui.parts

import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import androidx.compose.animation.core.animate
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import at.ittrail.werkbank.text.t
import java.io.File
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

private const val MOST = 8f

/** Ein Bild zum Heranholen: zwei Finger, Doppeltipp oder Mausrad. Es bleibt immer am Rand hängen, statt aus dem Bild zu fallen. */
@Composable
fun ZoomImage(img: ImageBitmap, label: String, modifier: Modifier = Modifier) {
  var scale by remember { mutableFloatStateOf(1f) }; var shift by remember { mutableStateOf(Offset.Zero) }; val scope = rememberCoroutineScope()
  BoxWithConstraints(modifier.fillMaxSize().clipToBounds()) {
    val w = constraints.maxWidth.toFloat(); val h = constraints.maxHeight.toFloat(); val fit = minOf(w / img.width, h / img.height)
    fun held(s: Float, o: Offset): Offset { val x = maxOf(0f, (img.width * fit * s - w) / 2); val y = maxOf(0f, (img.height * fit * s - h) / 2); return Offset(o.x.coerceIn(-x, x), o.y.coerceIn(-y, y)) }
    fun zoom(k: Float, at: Offset, pan: Offset = Offset.Zero) { val next = (scale * k).coerceIn(1f, MOST); val mid = at - Offset(w / 2, h / 2); shift = held(next, (shift - mid) * (next / scale) + mid + pan); scale = next }
    Image(img, label, Modifier.fillMaxSize()
      .pointerInput(img) { detectTapGestures(onDoubleTap = { at -> val to = if (scale > 1.1f) 1f else maxOf(2.5f, 1 / fit).coerceAtMost(MOST); scope.launch { animate(scale, to) { v, _ -> zoom(v / scale, at) } } }) }
      .pointerInput(img) { awaitEachGesture { awaitFirstDown(requireUnconsumed = false); do { val e = awaitPointerEvent(); val z = e.calculateZoom(); val pan = e.calculatePan(); if (z != 1f || (scale > 1f && pan != Offset.Zero)) { zoom(z, e.calculateCentroid(useCurrent = false).let { if (it == Offset.Unspecified) Offset(w / 2, h / 2) else it }, pan); e.changes.forEach { if (it.positionChanged()) it.consume() } } } while (e.changes.any { it.pressed }) } }
      .pointerInput(img) { awaitPointerEventScope { while (true) { val e = awaitPointerEvent(); if (e.type == PointerEventType.Scroll) { val c = e.changes[0]; zoom(if (c.scrollDelta.y > 0) .87f else 1.15f, c.position); c.consume() } } } }
      .graphicsLayer { scaleX = scale; scaleY = scale; translationX = shift.x; translationY = shift.y }, contentScale = ContentScale.Fit)
  }
}

/** Der Leser von Android verträgt immer nur eine offene Seite, darum die Sperre. */
private class Pdf(f: File) {
  private val r = PdfRenderer(ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY)); private val turn = Mutex(); private var shut = false
  val sizes: List<Pair<Int, Int>> = List(r.pageCount) { i -> r.openPage(i).use { it.width to it.height } }
  suspend fun page(i: Int, width: Int): ImageBitmap? = withContext(Dispatchers.Default) { turn.withLock { if (shut) null else r.openPage(i).use { p -> Bitmap.createBitmap(width, maxOf(1, width * p.height / p.width), Bitmap.Config.ARGB_8888).also { it.eraseColor(-1); p.render(it, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY) }.asImageBitmap() } } }
  suspend fun close() = turn.withLock { if (!shut) { shut = true; r.close() } }
}

/** PDF, alle Seiten untereinander, mit zwei Fingern größer zu ziehen */
@Composable
fun PdfPages(file: File, failed: () -> Unit, modifier: Modifier = Modifier) {
  val pdf by produceState<Pdf?>(null, file) { value = withContext(Dispatchers.IO) { try { Pdf(file) } catch (_: IOException) { null } catch (_: SecurityException) { null } }; if (value == null) failed() }
  val scope = rememberCoroutineScope(); val doc = pdf ?: return
  DisposableEffect(doc) { onDispose { kotlinx.coroutines.CoroutineScope(Dispatchers.Default).launch { doc.close() } } }
  var scale by remember { mutableFloatStateOf(1f) }; val list = rememberLazyListState(); val side = rememberScrollState()
  BoxWithConstraints(modifier.fillMaxSize().pointerInput(doc) {
    awaitEachGesture { awaitFirstDown(requireUnconsumed = false); do { val e = awaitPointerEvent(androidx.compose.ui.input.pointer.PointerEventPass.Initial); if (e.changes.count { it.pressed } > 1) { val z = e.calculateZoom(); val at = e.calculateCentroid(); val next = (scale * z).coerceIn(1f, 5f); val k = next / scale; if (k != 1f && at != Offset.Unspecified) { scale = next; scope.launch { side.scrollTo(((side.value + at.x) * k - at.x).toInt()) }; list.dispatchRawDelta((list.firstVisibleItemScrollOffset + at.y) * (k - 1)) }; e.changes.forEach { it.consume() } } } while (e.changes.any { it.pressed }) }
  }) {
    val room = roomWide; val base = minOf(room, 900.dp); val px = with(LocalDensity.current) { base.toPx() }
    Box(Modifier.fillMaxSize().horizontalScroll(side)) {
      LazyColumn(Modifier.width(maxOf(room, base * scale)).fillMaxHeight(), list, PaddingValues(vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(12.dp), horizontalAlignment = androidx.compose.ui.Alignment.CenterHorizontally) {
        items(doc.sizes.indices.toList(), { it }) { i ->
          val (w, h) = doc.sizes[i]; val label = t("android.pdfPage", "n" to i + 1, "of" to doc.sizes.size)
          // Beim Ziehen wird erst gestreckt, dann in Ruhe scharf gezeichnet
          val img by produceState<ImageBitmap?>(null, doc, i, scale) { if (value != null) delay(180); value = doc.page(i, (px * scale).toInt().coerceIn(64, 3200)) }
          Box(Modifier.width(base * scale).aspectRatio(w.toFloat() / h).background(Color.White).semantics { contentDescription = label }) { img?.let { Image(it, null, Modifier.fillMaxWidth(), contentScale = ContentScale.FillWidth) } }
        }
      }
    }
  }
}
