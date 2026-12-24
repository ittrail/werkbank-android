package at.ittrail.werkbank.ui

import android.content.ClipData
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Point
import android.net.Uri
import android.view.DragEvent
import android.view.View
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.draganddrop.dragAndDropTarget
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draganddrop.DragAndDropEvent
import androidx.compose.ui.draganddrop.DragAndDropTarget
import androidx.compose.ui.draganddrop.toAndroidDragEvent
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.isPrimaryPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import at.ittrail.werkbank.state.LocalStore
import at.ittrail.werkbank.state.Nav
import at.ittrail.werkbank.state.Place
import at.ittrail.werkbank.state.Store
import at.ittrail.werkbank.state.attach
import at.ittrail.werkbank.state.bring
import at.ittrail.werkbank.state.giveTo
import at.ittrail.werkbank.state.launchHere
import at.ittrail.werkbank.state.phrase
import at.ittrail.werkbank.state.quote
import at.ittrail.werkbank.text.t
import at.ittrail.werkbank.ui.parts.Text

/** Was gerade gezogen wird. Es verlässt die App nicht: Andere Apps sehen nur, dass gezogen wird. */
class Cargo(val name: String, val place: Place)

/** Mit der Maus sofort, mit dem Finger nach dem Halten: Bis dahin steht das Menü da, beim Wegziehen verschwindet es. */
@Composable
fun Modifier.cargo(what: Cargo?, lifted: () -> Unit): Modifier {
  if (what == null) return this
  val view = LocalView.current; val c = LocalColors.current; val latest by rememberUpdatedState(what); val up by rememberUpdatedState(lifted)
  return pointerInput(view) {
    awaitEachGesture {
      val down = awaitFirstDown(false, PointerEventPass.Initial); val mouse = down.type == PointerType.Mouse
      if (mouse && !currentEvent.buttons.isPrimaryPressed) return@awaitEachGesture
      while (true) {
        val x = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == down.id } ?: break; if (!x.pressed) break
        val far = (x.position - down.position).getDistance() > viewConfiguration.touchSlop
        if (far && (mouse || x.uptimeMillis - down.uptimeMillis > viewConfiguration.longPressTimeoutMillis)) {
          up(); view.startDragAndDrop(ClipData.newPlainText("Werkbank", ""), Plate(view, latest.name, c), latest, 0); break
        }
        if (far) break
      }
    }
  }
}
/** Hängt als Schild am Finger */
private class Plate(view: View, name: String, c: Colors) : View.DragShadowBuilder(view) {
  private val d = view.resources.displayMetrics; private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = c.onLacquer.toArgb(); textSize = 15 * d.density * view.resources.configuration.fontScale; isFakeBoldText = true }
  private val said = if (name.length > 34) name.take(33) + "…" else name; private val back = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = c.lacquerLow.toArgb() }; private val pad = 14 * d.density
  private val w = text.measureText(said) + 2 * pad; private val h = text.fontSpacing + 1.4f * pad
  override fun onProvideShadowMetrics(size: Point, touch: Point) { size.set(w.toInt(), h.toInt()); touch.set(pad.toInt(), (h * 1.3f).toInt()) }
  override fun onDrawShadow(canvas: Canvas) { canvas.drawRoundRect(0f, 0f, w, h, 7 * d.density, 7 * d.density, back); canvas.drawText(said, pad, h / 2 - (text.ascent() + text.descent()) / 2, text) }
}

private enum class Side { Here, Beside }
/**
 * Nimmt an, was über einer Ansicht losgelassen wird: Sitzungen und Projekte öffnen sich dort oder daneben, ein Asset geht an den Agent, der dort offen ist,
 * Dateien aus anderen Apps kommen ins Projekt.
 */
@Composable
fun DropZone(nav: Nav, place: Place, open: (Place, Boolean) -> Unit, split: Boolean, modifier: Modifier = Modifier, content: @Composable BoxScope.() -> Unit) {
  val store = LocalStore.current; val activity = LocalActivity.current; var width by remember { mutableIntStateOf(1) }; var left by remember { mutableFloatStateOf(0f) }; var said by remember { mutableStateOf<Pair<String, Side>?>(null) }
  val at by rememberUpdatedState(place); val may by rememberUpdatedState(split); val go by rememberUpdatedState(open)
  val target = remember(store, nav) {
    object : DragAndDropTarget {
      override fun onEntered(event: DragAndDropEvent) = onMoved(event)
      override fun onMoved(event: DragAndDropEvent) { said = plan(event.toAndroidDragEvent()) }
      override fun onExited(event: DragAndDropEvent) { said = null }
      override fun onEnded(event: DragAndDropEvent) { said = null }
      override fun onDrop(event: DragAndDropEvent): Boolean {
        val e = event.toAndroidDragEvent(); val plan = plan(e) ?: return false; said = null
        val c = e.localState as? Cargo
        if (c == null) return take(e)
        val s = (at as? Place.OfSession)?.let { store.client?.session(it.id) }; val asset = (c.place as? Place.OfAsset)?.id
        if (plan.second == Side.Here && s != null && asset != null) store.scope.launchHere { store.ask { assetPath(asset, s.id) }?.let { store.giveTo(nav, s, quote(it)) } } else go(c.place, plan.second == Side.Beside)
        return true
      }
      private fun plan(e: DragEvent): Pair<String, Side>? {
        val c = e.localState as? Cargo; val p = at; val work = when (p) { is Place.OfSession -> store.client?.rights(p.id)?.work; is Place.OfProject -> store.client?.rights(p.id)?.work; else -> null } == true
        if (c == null) return if (!work) null else (if (p is Place.OfSession) "android.dropAgent" else "android.dropProject") to Side.Here
        if (c.place == p) return null
        if (may && e.x - left > width * .55f) return "android.dropBeside" to Side.Beside
        return (if (c.place is Place.OfAsset && p is Place.OfSession && work) "android.dropAgent" else "android.dropHere") to Side.Here
      }
      /** Dateien einer anderen App. Die Erlaubnis, sie zu lesen, gilt, solange das Fenster lebt; gelesen wird gleich. */
      private fun take(e: DragEvent): Boolean {
        activity?.requestDragAndDropPermissions(e); val files = (0 until (e.clipData?.itemCount ?: 0)).mapNotNull { e.clipData.getItemAt(it).uri }.filter { it.scheme == "content" && it.authority != "${store.app.packageName}.dateien" }
        if (files.isEmpty()) return false
        when (val p = at) { is Place.OfSession -> store.client?.session(p.id)?.let { store.attach(it, files) }; is Place.OfProject -> upload(store, p.id, files); else -> return false }
        return true
      }
    }
  }
  Box(modifier.onPlaced { width = it.size.width; left = it.positionInRoot().x }.dragAndDropTarget({ e -> e.toAndroidDragEvent().run { localState is Cargo || clipDescription?.run { hasMimeType("*/*") && !(mimeTypeCount == 1 && getMimeType(0).startsWith("text/")) } == true } }, target)) {
    content()
    said?.let { (text, side) ->
      val c = LocalColors.current
      Box(Modifier.align(if (side == Side.Beside) Alignment.CenterEnd else Alignment.CenterStart).fillMaxHeight().fillMaxWidth(if (side == Side.Beside) .5f else if (may) .55f else 1f).padding(6.dp).background(c.greenLight.copy(alpha = .94f), RoundedCornerShape(8.dp)).border(2.dp, c.green, RoundedCornerShape(8.dp)), Alignment.Center) {
        Text(t(text), Modifier.padding(16.dp), c.ink, style = Type.title, textAlign = TextAlign.Center)
      }
    }
  }
}
private fun upload(store: Store, projectId: String, files: List<Uri>) = store.scope.launchHere { var n = 0; for (f in files) if (store.bring(projectId, f) != null) n++; if (n > 0) store.say(phrase("android.uploaded", "n" to "$n")) }
