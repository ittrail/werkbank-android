package at.ittrail.werkbank.ui.screens

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.SystemClock
import android.provider.Settings
import android.util.Size
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.compose.CameraXViewfinder
import androidx.camera.core.CameraInfoUnavailableException
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.InitializationException
import androidx.camera.core.Preview
import androidx.camera.core.SurfaceRequest
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.lifecycle.awaitInstance
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import at.ittrail.werkbank.kern.Fail
import at.ittrail.werkbank.kern.PairStep
import at.ittrail.werkbank.kern.Pairing
import at.ittrail.werkbank.kern.Part
import at.ittrail.werkbank.kern.PeerStatus
import at.ittrail.werkbank.kern.Phrase
import at.ittrail.werkbank.state.LocalNav
import at.ittrail.werkbank.state.LocalStore
import at.ittrail.werkbank.state.Place
import at.ittrail.werkbank.state.live
import at.ittrail.werkbank.state.phrase
import at.ittrail.werkbank.state.tried
import at.ittrail.werkbank.text.t
import at.ittrail.werkbank.ui.LocalColors
import at.ittrail.werkbank.ui.Type
import at.ittrail.werkbank.ui.parts.Button
import at.ittrail.werkbank.ui.parts.Field
import at.ittrail.werkbank.ui.parts.Heading
import at.ittrail.werkbank.ui.parts.Kind
import at.ittrail.werkbank.ui.parts.LinkMark
import at.ittrail.werkbank.ui.parts.LocalFrame
import at.ittrail.werkbank.ui.parts.OnLacquer
import at.ittrail.werkbank.ui.parts.Page
import at.ittrail.werkbank.ui.parts.Text
import at.ittrail.werkbank.ui.parts.Wire
import at.ittrail.werkbank.ui.parts.bigText
import at.ittrail.werkbank.ui.parts.pageInsets
import at.ittrail.werkbank.ui.parts.roomHigh
import at.ittrail.werkbank.ui.parts.roomWide
import at.ittrail.werkbank.ui.parts.sign
import at.ittrail.werkbank.ui.sheets.SECRET
import java.util.concurrent.Executors
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import zxingcpp.BarcodeReader

/** Verbinden: Code scannen oder Link einfügen, Ziffern vergleichen, fertig. Der Link enthält ein Geheimnis und kommt darum nie in ein Protokoll. */
@Composable
fun JoinScreen() {
  val store = LocalStore.current; val link = remember { store.invite }; val nav = LocalNav.current; val pairing = live(Part.PAIRING) { pairing() }; val peers = live(Part.PEERS) { peers() }; val scope = rememberCoroutineScope()
  var given by remember { mutableStateOf(link) }; var outside by remember { mutableStateOf(link != null) }; var typing by rememberSaveable { mutableStateOf(false) }; var error by remember { mutableStateOf<Phrase?>(null) }; var busy by remember { mutableStateOf(false) }; val before = remember { peers.map { it.id }.toSet() }
  // Auch ein zweiter Link zählt, während diese Ansicht schon offen ist, nur nicht mitten in einer Kopplung
  LaunchedEffect(store.invite, busy, pairing == null) { store.invite?.let { if (!busy && pairing == null) { given = it; outside = true; error = null; typing = false; store.invite = null } } }
  // Fertig: Die Marken hängen an der Wand, mehr braucht es nicht
  LaunchedEffect(peers, pairing) { if (pairing == null && peers.any { it.id !in before && it.status != PeerStatus.REMOVED }) nav.tab(Place.Board) }
  // Was fehlschlug oder abgebrochen wurde, liegt noch vor der Kamera. Von selbst wählt sie es nicht noch einmal, dafür gibt es den Knopf.
  val seen = remember { Seen() }; var failed by remember { mutableStateOf<String?>(null) }
  val join: (String) -> Unit = { text -> if (!busy) { busy = true; error = null; failed = null; scope.launch { val c = store.client; if (c != null) tried { c.checkLink(text); c.join(text) }.onFailure { val p = (it as Fail).phrase(); error = p; if (p.wantsCode) given = text else if (tried { c.checkLink(text) }.isSuccess) failed = text }; busy = false } } }
  val cancel = { store.client?.cancelPairing(); Unit }
  // Zurück geht einen Schritt zurück, mit der Geste wie mit dem Pfeil. Kam der Link aus einer anderen App, gibt es davor keinen.
  val step: (() -> Unit)? = if (pairing != null || busy) ({ cancel(); busy = false }) else if (given != null && !outside) ({ given = null; error = null }) else if (typing && given == null) ({ typing = false; error = null }) else null
  BackHandler(step != null) { step?.invoke() }; val f = LocalFrame.current
  CompositionLocalProvider(LocalFrame provides if (step == null) f else at.ittrail.werkbank.ui.parts.Frame(step, f.close, f.front, f.other)) { Page(t("app.connect")) {
    when {
      pairing != null && pairing.step != PairStep.CONNECTING -> Digits(pairing, cancel)
      busy || pairing != null -> Waiting(t("remote.joinDialing"), null, cancel)
      given != null -> Invited(given.orEmpty(), error, join) { given = null; outside = false; typing = false; error = null }
      typing -> Paste({ given = it; outside = false }) { error = null; typing = false }
      else -> Scan(error, seen, join, failed?.let { x -> { join(x) } }) { error = null; failed = null; typing = true }
    }
  } }
}

/** Der Proxy will einen Zugangscode: Er fehlt im Link, gilt nicht mehr, oder der mitgelieferte dieser Fassung ist abgelaufen */
private val Phrase.wantsCode get() = key == "remote.relayCodeNeeded" || key == "remote.relayCodeWrong" || key == "remote.relayCodeExpired"

/** Kommt der Link als Nachricht oder will jemand keine Kamera: einfügen. Sobald er vollständig ist, verschwindet er vom Bildschirm; er enthält Geheimnisse. */
@Composable
private fun Paste(take: (String) -> Unit, scan: () -> Unit) {
  val store = LocalStore.current; val client = store.client ?: return; var text by remember { mutableStateOf("") }; var error by remember { mutableStateOf<Phrase?>(null) }
  val field = remember { FocusRequester() }; LaunchedEffect(Unit) { field.requestFocus() }
  // In die Zwischenablage darf nur schauen, wer gerade vorn ist
  val front = LocalWindowInfo.current.isWindowFocused; val clip = remember(front) { front && store.hasClip }
  LaunchedEffect(text) { error = null; val x = text.trim(); if (x.isNotEmpty()) tried { client.checkLink(x) }.onSuccess { take(x) }.onFailure { delay(700); error = (it as Fail).phrase() } }
  Column(Modifier.fillMaxSize().imePadding().verticalScroll(rememberScrollState()).windowInsetsPadding(pageInsets).padding(20.dp).widthIn(max = 560.dp), Arrangement.spacedBy(16.dp)) {
    Text(t("app.pasteHow")); Field(text, { text = it }, t("remote.linkField"), Modifier.focusRequester(field), hint = error?.let { t(it) }, lines = 3, mono = true, bad = error != null)
    if (clip) Button(t("android.paste"), { text = store.clip() }, Modifier.fillMaxWidth(), Kind.Main)
    Button(t("app.backToCamera"), scan, Modifier.fillMaxWidth(), icon = "camera")
  }
}
/** Ein Link liegt vor, aus einer Nachricht oder eingefügt. Verbunden wird erst auf Knopfdruck: Den Link kann jede App geöffnet haben. */
@Composable
private fun Invited(link: String, error: Phrase?, join: (String) -> Unit, drop: () -> Unit) {
  val client = LocalStore.current.client ?: return; val host by produceState<Result<String>?>(null, link) { value = tried { client.checkLink(link).proxyHost } }; val bad = error ?: (host?.exceptionOrNull() as? Fail)?.phrase()
  Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).windowInsetsPadding(pageInsets).padding(20.dp).widthIn(max = 560.dp), Arrangement.spacedBy(16.dp)) {
    if (bad != null) Text(t(bad), Modifier.semantics { liveRegion = LiveRegionMode.Polite }, style = Type.strong)
    host?.getOrNull()?.let { h ->
      if (error?.wantsCode == true) {
        var code by remember(error) { mutableStateOf("") }; var no by remember(error) { mutableStateOf<Phrase?>(null) }
        val go = { if (code.isNotBlank()) try { client.setProxyCode(h, code.trim()); join(link) } catch (e: Fail) { no = e.phrase() } }
        Field(code, { code = it }, t("remote.code"), hint = no?.let { t(it) }, secret = true, keys = SECRET, done = go, bad = no != null)
        Button(t("remote.joinGo"), go, Modifier.fillMaxWidth(), Kind.Main, enabled = code.isNotBlank())
      } else { Text(t("remote.joinVia", "host" to h)); Button(t("remote.joinGo"), { join(link) }, Modifier.fillMaxWidth(), Kind.Main) }
    }
    Button(t("app.backToCamera"), drop, Modifier.fillMaxWidth(), icon = "camera")
  }
}

@Composable
private fun Scan(error: Phrase?, seen: Seen, join: (String) -> Unit, again: (() -> Unit)?, paste: () -> Unit) {
  val ctx = LocalContext.current; val activity = LocalActivity.current; fun has() = ContextCompat.checkSelfPermission(ctx, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
  var may by remember { mutableStateOf(has()) }; var asked by rememberSaveable { mutableStateOf(false) }; val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { may = it; asked = true }
  LifecycleResumeEffect(Unit) { may = has(); onPauseOrDispose { } }
  LaunchedEffect(Unit) { if (!may && !asked) ask.launch(Manifest.permission.CAMERA) }
  var camera by remember { mutableStateOf(ctx.packageManager.hasSystemFeature(PackageManager.FEATURE_CAMERA_ANY)) }
  if (!camera || (!may && asked)) Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).windowInsetsPadding(pageInsets).padding(20.dp).widthIn(max = 560.dp), Arrangement.spacedBy(14.dp)) {
    Text(t(if (camera) "android.cameraDenied" else "android.cameraNone"))
    Button(t("remote.paste"), paste, Modifier.fillMaxWidth(), Kind.Main, "links")
    if (camera) Button(t("android.cameraAllow"), { if (activity?.shouldShowRequestPermissionRationale(Manifest.permission.CAMERA) == true) ask.launch(Manifest.permission.CAMERA) else ctx.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", ctx.packageName, null))) }, Modifier.fillMaxWidth(), icon = "camera")
  } else BoxWithConstraints(Modifier.fillMaxSize().background(Color(0xFF0B0F0D))) {
    val most = roomHigh * .6f
    if (may) Viewfinder(t("app.scanLabel"), seen, { camera = false }, join)
    // Der Rahmen bekommt, was der Text übrig lässt; so liegt auch große Schrift nie darüber. Am quer gehaltenen Handy steht der Text daneben, sonst bliebe dem Rahmen kein Platz.
    val words: @Composable (Modifier, Arrangement.Vertical) -> Unit = { m, set -> Column(m.background(Color(0xCC0F1612)).verticalScroll(rememberScrollState()).windowInsetsPadding(pageInsets).padding(20.dp), set, Alignment.CenterHorizontally) {
      Text(error?.let { t(it) } ?: t("app.scanHow"), Modifier.widthIn(max = 480.dp).semantics { liveRegion = LiveRegionMode.Polite }, Color.White, textAlign = TextAlign.Center); if (again != null) Button(t("session.retry"), again, kind = Kind.OnLacquer, icon = "reload"); Button(t("remote.paste"), paste, kind = Kind.OnLacquer, icon = "links")
    } }
    if (roomHigh < 360.dp && roomWide > roomHigh * 1.5f) Row(Modifier.fillMaxSize()) { Frame(Modifier.weight(1f).fillMaxHeight()); words(Modifier.weight(1f).fillMaxHeight(), Arrangement.spacedBy(14.dp, Alignment.CenterVertically)) }
    else Column(Modifier.fillMaxSize()) { Frame(Modifier.weight(1f)); words(Modifier.fillMaxWidth().heightIn(max = most), Arrangement.spacedBy(14.dp)) }
  }
}

/** Rahmen, in den der Code gehört; außen herum abgedunkelt */
@Composable
private fun Frame(modifier: Modifier) = Canvas(modifier.fillMaxWidth().graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }) {
  val side = minOf(size.width * .72f, size.height * .8f, 340.dp.toPx()); val at = Offset((size.width - side) / 2, (size.height - side) / 2); val r = CornerRadius(14.dp.toPx()); val s = androidx.compose.ui.geometry.Size(side, side)
  drawRect(Color.Black.copy(alpha = .5f)); drawRoundRect(Color.Transparent, at, s, r, blendMode = BlendMode.Clear); drawRoundRect(Color.White, at, s, r, style = Stroke(3.dp.toPx()))
}

/** Welchen Code die Kamera zuletzt las. Er zählt nur einmal, auch wenn das Kamerabild dazwischen weg war; hält ihn jemand nach drei Sekunden ohne Code wieder davor, gilt er neu. */
internal class Seen {
  private var text = ""; private var at = 0L
  @Synchronized fun start(now: Long) { at = now }
  @Synchronized fun fresh(now: Long, code: String?): Boolean {
    if (code.isNullOrEmpty()) { if (now - at > 3_000) text = ""; return false }
    at = now; if (code == text) return false
    text = code; return true
  }
}

/** Kamerabild; gelesen wird auf dem Gerät, ohne Google-Dienste und ohne Netz */
@Composable
private fun Viewfinder(label: String, seen: Seen, none: () -> Unit, found: (String) -> Unit) {
  val ctx = LocalContext.current; val owner = LocalLifecycleOwner.current; val haptic = LocalHapticFeedback.current; val scope = rememberCoroutineScope(); var request by remember { mutableStateOf<SurfaceRequest?>(null) }; val thread = remember { Executors.newSingleThreadExecutor() }
  // Loslassen darf die Kamera nur der Hauptfaden, und der räumt hier auf
  var release by remember { mutableStateOf<(() -> Unit)?>(null) }; DisposableEffect(Unit) { onDispose { release?.invoke(); thread.shutdown() } }
  LaunchedEffect(owner) {
    val provider = try { ProcessCameraProvider.awaitInstance(ctx) } catch (_: InitializationException) { none(); return@LaunchedEffect }; val reader = BarcodeReader(BarcodeReader.Options(formats = setOf(BarcodeReader.Format.QR_CODE), tryHarder = true, tryRotate = true, tryInvert = true)); seen.start(SystemClock.elapsedRealtime())
    val preview = Preview.Builder().build().apply { setSurfaceProvider { request = it } }
    val eye = ImageAnalysis.Builder().setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST).setResolutionSelector(ResolutionSelector.Builder().setResolutionStrategy(ResolutionStrategy(Size(1280, 960), ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER)).build()).build()
    eye.setAnalyzer(thread) { frame -> val text = frame.use { reader.read(it).firstOrNull()?.text }; if (seen.fresh(SystemClock.elapsedRealtime(), text) && text != null) { scope.launch { haptic.performHapticFeedback(HapticFeedbackType.Confirm); found(text) } } }
    // An einem Gerät mit Tastatur steckt vielleicht nur eine am USB, die ist weder vorn noch hinten
    val lens = try { listOf(CameraSelector.DEFAULT_BACK_CAMERA, CameraSelector.DEFAULT_FRONT_CAMERA).firstOrNull(provider::hasCamera) ?: provider.availableCameraInfos.firstOrNull()?.cameraSelector } catch (_: CameraInfoUnavailableException) { null }
    if (lens == null) { none(); return@LaunchedEffect }
    release = { provider.unbind(preview, eye) }; try { provider.bindToLifecycle(owner, lens, preview, eye) } catch (_: IllegalArgumentException) { none() }
  }
  request?.let { CameraXViewfinder(it, Modifier.fillMaxSize().semantics { contentDescription = label }) }
}

/** Sechs Ziffern auf gelbem Schild. Nach der eigenen Antwort verschwindet das Gelb: Jetzt ist die andere Seite dran. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Digits(p: Pairing, cancel: () -> Unit) {
  val store = LocalStore.current; val c = LocalColors.current; val haptic = LocalHapticFeedback.current
  if (p.step == PairStep.WAITING_FOR_OTHER) { Waiting(t("remote.codeWaiting", "name" to p.peerName), t("remote.codeSaid"), cancel); return }
  LaunchedEffect(p.code) { haptic.performHapticFeedback(HapticFeedbackType.LongPress) }
  Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).windowInsetsPadding(pageInsets).padding(16.dp), Arrangement.spacedBy(16.dp), Alignment.CenterHorizontally) {
    Column(Modifier.widthIn(max = 560.dp).fillMaxWidth().sign(10.dp).padding(20.dp), Arrangement.spacedBy(16.dp), Alignment.CenterHorizontally) {
      Heading(t("remote.codeAsk", "name" to p.peerName), style = Type.title.copy(textAlign = TextAlign.Center), color = c.onSign)
      val read = t("remote.codeRead", "code" to p.code.toList().joinToString(" "))
      FlowRow(Modifier.clearAndSetSemantics { contentDescription = read }, Arrangement.spacedBy(26.dp, Alignment.CenterHorizontally)) { for (half in p.code.chunked(3)) Text(half, color = c.onSign, style = Type.huge.copy(fontSize = 58.sp, lineHeight = 64.sp, letterSpacing = .08.em)) }
      val same: @Composable (Modifier) -> Unit = { m -> Button(t("remote.codeSame"), { haptic.performHapticFeedback(HapticFeedbackType.Confirm); store.client?.confirm(true) }, m, Kind.MainOnSign, "check") }
      val differs: @Composable (Modifier) -> Unit = { m -> Button(t("remote.codeDiff"), { haptic.performHapticFeedback(HapticFeedbackType.Reject); store.client?.confirm(false) }, m, Kind.OnSign, "close") }
      BoxWithConstraints(Modifier.fillMaxWidth().padding(top = 4.dp)) {
        if (roomWide >= 420.dp && !bigText) Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) { same(Modifier.weight(1f)); differs(Modifier.weight(1f)) }
        else Column(verticalArrangement = Arrangement.spacedBy(10.dp)) { same(Modifier.fillMaxWidth()); differs(Modifier.fillMaxWidth()) }
      }
    }
    Text(t("remote.codeWhy", "name" to p.peerName), Modifier.widthIn(max = 560.dp).padding(horizontal = 4.dp), c.ink2, style = Type.second)
  }
}
@Composable
private fun Waiting(title: String, text: String?, cancel: () -> Unit) = Column(Modifier.fillMaxSize().windowInsetsPadding(pageInsets).padding(20.dp).widthIn(max = 560.dp), Arrangement.spacedBy(14.dp)) {
  Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) { LinkMark(Wire.Dial, size = 26.dp); Heading(title, Modifier.semantics { liveRegion = LiveRegionMode.Polite }) }
  if (text != null) Text(text, color = LocalColors.current.ink2); Button(t("common.cancel"), cancel)
}
