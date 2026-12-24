package at.ittrail.werkbank.ui.screens

import android.annotation.SuppressLint
import android.content.ActivityNotFoundException
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.os.Bundle
import android.os.SystemClock
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.ViewGroup
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityNodeProvider
import android.webkit.PermissionRequest
import android.webkit.RenderProcessGoneDetail
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.webkit.ProfileStore
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import at.ittrail.werkbank.BuildConfig
import at.ittrail.werkbank.kern.Fail
import at.ittrail.werkbank.kern.Phrase
import at.ittrail.werkbank.state.Exit
import at.ittrail.werkbank.state.FETCH
import at.ittrail.werkbank.state.LocalNav
import at.ittrail.werkbank.state.LocalStore
import at.ittrail.werkbank.state.Place
import at.ittrail.werkbank.state.Store
import at.ittrail.werkbank.state.peerOf
import at.ittrail.werkbank.state.phrase
import at.ittrail.werkbank.state.rights
import at.ittrail.werkbank.state.tried
import at.ittrail.werkbank.text.t
import at.ittrail.werkbank.ui.LocalColors
import at.ittrail.werkbank.ui.Type
import at.ittrail.werkbank.ui.openOutside
import at.ittrail.werkbank.ui.parts.Act
import at.ittrail.werkbank.ui.parts.Button
import at.ittrail.werkbank.ui.parts.Empty
import at.ittrail.werkbank.ui.parts.HeadText
import at.ittrail.werkbank.ui.parts.IconButton
import at.ittrail.werkbank.ui.parts.LocalWide
import at.ittrail.werkbank.ui.parts.Menu
import at.ittrail.werkbank.ui.parts.Page
import at.ittrail.werkbank.ui.parts.SheetFrame
import at.ittrail.werkbank.ui.parts.Text
import at.ittrail.werkbank.ui.parts.clean
import at.ittrail.werkbank.ui.parts.pageInsets
import at.ittrail.werkbank.ui.sheets.Foot
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Sagt Bescheid, wenn eine Bedienungshilfe in der Seite etwas auslöst. Das kommt weder als Berührung noch als Taste an, nur als Aktion am Knoten. */
private class Heard(ctx: Context) : WebView(ctx) {
  var activated = {}
  private var from: AccessibilityNodeProvider? = null; private var nodes: AccessibilityNodeProvider? = null
  override fun getAccessibilityNodeProvider(): AccessibilityNodeProvider? {
    val p = super.getAccessibilityNodeProvider(); if (p === from) return nodes
    from = p; nodes = p?.let { object : AccessibilityNodeProvider() {
      override fun createAccessibilityNodeInfo(id: Int) = p.createAccessibilityNodeInfo(id)
      override fun findAccessibilityNodeInfosByText(text: String, id: Int) = p.findAccessibilityNodeInfosByText(text, id)
      override fun findFocus(focus: Int) = p.findFocus(focus)
      override fun addExtraDataToAccessibilityNodeInfo(id: Int, info: AccessibilityNodeInfo, key: String, more: Bundle?) = p.addExtraDataToAccessibilityNodeInfo(id, info, key, more)
      override fun performAction(id: Int, action: Int, more: Bundle?): Boolean { if (action == AccessibilityNodeInfo.ACTION_CLICK) activated(); return p.performAction(id, action, more) }
    } }
    return nodes
  }
}

/** Nichts vom Gerät, nichts über Seiten hinweg: Eine Web-App vom PC sieht hier nur sich selbst. */
@SuppressLint("SetJavaScriptEnabled")
private fun sealed(ctx: Context, profile: String?): Heard = Heard(ctx).apply {
  layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
  // Je PC ein eigenes Profil, damit Anmeldungen und Ablagen der Web-Apps einander nicht sehen
  if (profile != null && WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE)) { ProfileStore.getInstance().getOrCreateProfile(profile); WebViewCompat.setProfile(this, profile) }
  settings.run {
    javaScriptEnabled = true; domStorageEnabled = profile != null; allowFileAccess = false; allowContentAccess = false; setGeolocationEnabled(false); setSupportZoom(true); builtInZoomControls = true; displayZoomControls = false
    useWideViewPort = true; loadWithOverviewMode = true; mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW; javaScriptCanOpenWindowsAutomatically = false; setSupportMultipleWindows(false)
    if (WebViewFeature.isFeatureSupported(WebViewFeature.SAFE_BROWSING_ENABLE)) androidx.webkit.WebSettingsCompat.setSafeBrowsingEnabled(this, false) // Fragte sonst bei Google nach Adressen
  }
  android.webkit.CookieManager.getInstance().setAcceptThirdPartyCookies(this, false)
}
/** Fragt vor einer fremden Adresse nach */
@Composable
private fun Asking(exit: Exit) {
  val store = LocalStore.current; val ctx = LocalContext.current; val url = exit.asking ?: return
  SheetFrame(t("app.outsideTitle"), exit::done, { Foot(exit::done, t("app.outsideGo"), true, cancel = t("app.outsideKeep")) { exit.done(); openOutside(store, ctx, url) } }) {
    Text(t("app.outsideText")); SelectionContainer { Text(url, Modifier.fillMaxWidth().background(LocalColors.current.table2, RoundedCornerShape(7.dp)).padding(13.dp), style = Type.mono.copy(lineBreak = LineBreak.Simple)) }
  }
}
@SuppressLint("ClickableViewAccessibility")
private fun Heard.watch(exit: Exit) {
  activated = { exit.tapped(spoken = true) }
  setOnTouchListener { _, e -> if (e.actionMasked == MotionEvent.ACTION_UP) exit.tapped(); false }
  setOnKeyListener { _, k, e -> if (e.action == KeyEvent.ACTION_UP && (k == KeyEvent.KEYCODE_ENTER || k == KeyEvent.KEYCODE_NUMPAD_ENTER || k == KeyEvent.KEYCODE_DPAD_CENTER || k == KeyEvent.KEYCODE_SPACE)) exit.tapped(); false }
}
private fun Exit.ask(q: WebResourceRequest) = ask(q.url.toString(), q.hasGesture())
private fun local(u: Uri) = u.host == "127.0.0.1"
private fun nothing() = WebResourceResponse("text/plain", "utf-8", 403, "Verboten", emptyMap(), "".byteInputStream())

/** Eine HTML-Datei aus dem Projekt. Sie darf rechnen und zeichnen, aber nichts nachladen; Links öffnen im Browser, nach einer Nachfrage. */
@Composable
fun SealedPage(url: String) {
  val c = LocalColors.current; val origin = remember(url) { Uri.parse(url).run { "$scheme://$authority/" } }; val exit = remember { Exit(SystemClock::elapsedRealtime) }; Asking(exit); var fell by remember(url) { mutableStateOf(false) }
  if (fell) Empty(t("browser.failed"), null, Modifier.fillMaxSize()) { Button(t("browser.retry"), { fell = false }, Modifier.padding(top = 18.dp), icon = "reload") }
  else key(url) { AndroidView({ ctx -> sealed(ctx, null).apply {
    watch(exit)
    webViewClient = object : WebViewClient() {
      override fun shouldInterceptRequest(v: WebView, r: WebResourceRequest): WebResourceResponse? = if (r.url.toString().startsWith(origin) || r.url.scheme == "data" || r.url.scheme == "blob") null else nothing()
      override fun shouldOverrideUrlLoading(v: WebView, r: WebResourceRequest): Boolean { if (r.url.toString().startsWith(origin)) return false; exit.ask(r); return true }
      override fun onRenderProcessGone(v: WebView, d: RenderProcessGoneDetail): Boolean { fell = true; return true }
    }
    loadUrl(url)
  } }, Modifier.fillMaxSize().background(c.table).windowInsetsPadding(pageInsets).clipToBounds(), onRelease = { it.destroy() }) }
}

/** Eine aufgeschlagene Web-App und was die Leiste darüber von ihr zeigt */
@Stable
class WebPage internal constructor(internal val place: Place.Web) {
  /** Adresse im Gerät */
  internal var url by mutableStateOf<String?>(null); internal var error by mutableStateOf<Phrase?>(null); internal var title by mutableStateOf(place.title)
  internal var part by mutableFloatStateOf(1f); internal var back by mutableStateOf(false); internal var ahead by mutableStateOf(false)
  internal val exit = Exit(SystemClock::elapsedRealtime)
  internal var view: WebView? = null
  /** So weit ist jemand darin gekommen. Muss die Seite neu geladen werden, geht es dort weiter. */
  internal var at = place.url
  internal var users = 0
  // Diese beiden gehören der Ansicht, die sie gerade zeigt
  internal var open: (Place) -> Unit = {}; internal var pick: (Array<String>) -> Unit = {}
  private var choose: ValueCallback<Array<Uri>>? = null
  /** Antwortet der Seite in jedem Fall, sonst ließe sie keine zweite Auswahl mehr zu */
  internal fun chosen(files: List<Uri>?) { choose?.onReceiveValue(files?.toTypedArray()); choose = null }

  private fun drop() { chosen(null); view?.let { v -> (v.parent as? ViewGroup)?.removeView(v); v.destroy() }; view = null; part = 1f; back = false; ahead = false }
  /** Nimmt die Seite weg. Wird sie noch gezeigt, lädt sie danach neu. */
  internal fun unload() { drop(); url = null; error = null }

  internal fun load(ctx: Context, profile: String?, from: String): WebView = sealed(ctx, profile).apply {
    view = this; watch(exit)
    webViewClient = object : WebViewClient() {
      override fun onPageStarted(v: WebView, u: String, icon: Bitmap?) { part = .05f }
      override fun onPageFinished(v: WebView, u: String) { part = 1f }
      override fun doUpdateVisitedHistory(v: WebView, u: String, again: Boolean) { back = v.canGoBack(); ahead = v.canGoForward(); val x = Uri.parse(u); if (own(x)) at = Uri.parse(place.url).buildUpon().encodedPath(x.encodedPath).encodedQuery(x.encodedQuery).encodedFragment(x.encodedFragment).toString() }
      override fun onReceivedError(v: WebView, q: WebResourceRequest, e: WebResourceError) { if (q.isForMainFrame) { error = phrase(if (Uri.parse(place.url).run { host == "localhost" || local(this) }) "browser.refusedNoApp" else "android.noAnswer", "url" to place.url); this@WebPage.title = place.title } }
      // Stürzt die Seite ab oder braucht Android ihren Speicher, trifft es nur sie und nicht die App
      override fun onRenderProcessGone(v: WebView, d: RenderProcessGoneDetail): Boolean { drop(); error = phrase("browser.failed"); return true }
      // Verweist die Seite auf ihren PC, geht auch das durch den Tunnel; alles Fremde öffnet der Browser
      override fun shouldOverrideUrlLoading(v: WebView, q: WebResourceRequest): Boolean = if (own(q.url)) false else { if (q.url.host == "localhost" || local(q.url)) { if (q.isRedirect || exit.wanted(q.hasGesture())) open(Place.Web(place.projectId, q.url.toString(), this@WebPage.title)) } else exit.ask(q); true }
    }
    webChromeClient = object : WebChromeClient() {
      override fun onProgressChanged(v: WebView, n: Int) { part = n / 100f }
      override fun onReceivedTitle(v: WebView, s: String) { if (error == null && s.isNotBlank() && !s.startsWith("127.0.0.1")) this@WebPage.title = s }
      override fun onPermissionRequest(q: PermissionRequest) = q.deny()
      override fun onShowFileChooser(v: WebView, done: ValueCallback<Array<Uri>>, p: FileChooserParams): Boolean { chosen(null); choose = done; pick(p.acceptTypes.filter { '/' in it }.toTypedArray().ifEmpty { arrayOf("*/*") }); return true }
    }
    loadUrl(from)
  }
  private fun own(u: Uri) = local(u) && u.port == url?.let { Uri.parse(it).port }
}

/**
 * Die offenen Web-Apps. Sie hängen über der Aufteilung in Handy und Tablet: Dreht jemand das Gerät, baut sich darunter alles neu auf, und was in einer Seite
 * schon ausgefüllt ist, wäre sonst weg. Auch wer eine Datei aussucht oder kurz in eine andere App geht, findet sie wieder, wie sie war.
 *
 * Der Port im Gerät ist nur offen, solange eine Seite aufgeschlagen ist, denn andere Apps könnten ihn sonst auch erreichen. Im Hintergrund schließt ihn der Kern
 * nach zwanzig Sekunden, sobald die Verbindung ruht. Bleibt sie auf Wunsch bestehen, endet er hier nach fünf Minuten.
 */
@Stable
class Pages(private val store: Store) {
  /** Quergehalten, weil es jemand am Knopf so wollte */
  var turned by mutableStateOf(false)
  private val all = HashMap<Place.Web, WebPage>(); private var away: Job? = null

  internal fun of(place: Place.Web) = all.getOrPut(place) { WebPage(place) }
  internal fun show(p: WebPage) { p.users++; all[p.place] = p }
  /** Beim Drehen kommt gleich darauf die neue Ansicht dazu. Kommt keine, ist die Seite zu. */
  internal fun hide(p: WebPage) { p.users--; store.scope.launch { delay(500); if (p.users == 0 && all[p.place] === p) { p.unload(); all.remove(p.place); if (all.isEmpty()) store.client?.closeUrls() } } }
  internal fun here() { away?.cancel() }
  internal fun away() { away?.cancel(); away = store.scope.launch { delay(5 * 60_000); if (store.prefs.background) clear() } }
  private fun clear() { all.values.forEach(WebPage::unload); store.client?.closeUrls() }
  internal fun close() { away?.cancel(); clear(); all.clear() }
}
val LocalPages = staticCompositionLocalOf<Pages> { error("Pages fehlt") }

/** Eine laufende Web-App vom PC, durch den Tunnel geholt. */
@Composable
fun WebScreen(place: Place.Web) {
  val store = LocalStore.current; val nav = LocalNav.current; val res = LocalResources.current; val c = LocalColors.current; val r = rights(place.projectId); val client = store.client ?: return; val wide = LocalWide.current; val pages = LocalPages.current; val p = remember(pages, place) { pages.of(place) }
  var menu by remember { mutableStateOf(false) }; var tries by remember { mutableIntStateOf(0) }; val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { p.chosen(it) }
  SideEffect { p.open = { nav.open(it) }; p.pick = { try { pick.launch(it) } catch (_: ActivityNotFoundException) { p.chosen(null); store.say(phrase("android.noAppFor"), true) } } }
  DisposableEffect(p) { pages.show(p); onDispose { p.chosen(null); pages.hide(p) } }
  LifecycleStartEffect(p) { p.view?.onResume(); onStopOrDispose { p.view?.onPause() } }
  // Darf dieses Gerät dort nicht mehr arbeiten, bleibt auch die Seite nicht offen. Ist der PC nur gerade nicht zu erreichen, schon.
  val barred = r.online && !r.work; LaunchedEffect(p, barred) { if (barred) p.unload() }
  LaunchedEffect(p, tries, r.online, r.work, p.url == null) { if (p.url == null && r.work) { p.error = null; tried { client.localUrl(place.projectId, p.at) }.onSuccess { p.url = it }.onFailure { p.error = (it as Fail).phrase(FETCH) } } }
  BackHandler(p.back) { p.view?.goBack() }; Asking(p.exit); val again: () -> Unit = { p.unload(); tries++ }
  Page(null, head = { HeadText(p.title, place.url.substringAfter("://")) }, actions = {
    IconButton("reload", t("browser.reload"), { if (p.error != null || p.url == null) again() else p.view?.reload() })
    if (!wide || pages.turned) IconButton("rotate", t(if (pages.turned) "browser.toPortrait" else "browser.toLandscape"), { pages.turned = !pages.turned })
    Box { IconButton("dots", t("common.moreAbout", "name" to p.title), { menu = true }); Menu(menu, { menu = false }, clean(
      if (p.back) Act(res.t("browser.back"), "back") { p.view?.goBack() } else null, if (p.ahead) Act(res.t("browser.forward"), "forward") { p.view?.goForward() } else null, Unit,
      Act(res.t("project.giveAgentMenu"), "give") { nav.sheet = at.ittrail.werkbank.state.Sheet.Give(place.projectId, p.title, place.url, samePc = true) }, Act(res.t("project.copyAddress"), "copy") { store.copy(place.url) },
      if (r.work) Act(res.t("browser.saveLink"), "links") { store.act({ store.say(phrase("browser.linkSaved")) }) { saveLink(place.projectId, null, place.url, p.title) } } else null,
    )) }
  }) {
    if (p.part < 1f && p.error == null) Box(Modifier.fillMaxWidth(p.part).height(3.dp).background(c.green))
    val url = p.url; val why = p.error ?: r.why.takeIf { !r.work && (url == null || r.online) }
    if (why != null) Empty(t("browser.failed"), t(why).takeIf { why.key != "browser.failed" }) { if (r.work) Button(t("browser.retry"), again, icon = "reload") }
    else if (url != null) {
      if (!r.work) r.why?.let { Text(t(it), Modifier.fillMaxWidth().background(c.table2).padding(horizontal = 16.dp, vertical = 8.dp), c.ink2, style = Type.small) }
      // Der Rahmen gehört der Ansicht, die Seite darin zieht beim Drehen in den nächsten um
      AndroidView({ x -> FrameLayout(x).apply { addView((p.view ?: p.load(x, if (BuildConfig.DEBUG && store.prefs.demo) null else "pc-${peerOf(place.projectId)}", url)).also { (it.parent as? ViewGroup)?.removeView(it) }) } }, Modifier.fillMaxSize().imePadding().windowInsetsPadding(pageInsets).clipToBounds(), onRelease = { it.removeAllViews() })
    }
  }
}
