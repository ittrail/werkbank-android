package at.ittrail.werkbank.ui.screens

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import androidx.annotation.OptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.compose.PlayerSurface
import at.ittrail.werkbank.kern.Asset
import at.ittrail.werkbank.kern.AssetKind
import at.ittrail.werkbank.kern.Author
import at.ittrail.werkbank.kern.Fail
import at.ittrail.werkbank.kern.FileKind
import at.ittrail.werkbank.kern.Part
import at.ittrail.werkbank.kern.Phrase
import at.ittrail.werkbank.kern.Rights
import at.ittrail.werkbank.state.FETCH
import at.ittrail.werkbank.state.LocalNav
import at.ittrail.werkbank.state.LocalStore
import at.ittrail.werkbank.state.Store
import at.ittrail.werkbank.state.give
import at.ittrail.werkbank.state.live
import at.ittrail.werkbank.state.phrase
import at.ittrail.werkbank.state.rights
import at.ittrail.werkbank.state.tried
import at.ittrail.werkbank.text.LocalNow
import at.ittrail.werkbank.text.Markdown
import at.ittrail.werkbank.text.age
import at.ittrail.werkbank.text.bytes
import at.ittrail.werkbank.text.csv
import at.ittrail.werkbank.text.t
import at.ittrail.werkbank.ui.LocalColors
import at.ittrail.werkbank.ui.Type
import at.ittrail.werkbank.ui.openLink
import at.ittrail.werkbank.ui.parts.Black
import at.ittrail.werkbank.ui.parts.BlockView
import at.ittrail.werkbank.ui.parts.Button
import at.ittrail.werkbank.ui.parts.Controls
import at.ittrail.werkbank.ui.parts.Divider
import at.ittrail.werkbank.ui.parts.Empty
import at.ittrail.werkbank.ui.parts.HeadText
import at.ittrail.werkbank.ui.parts.Icon
import at.ittrail.werkbank.ui.parts.IconButton
import at.ittrail.werkbank.ui.parts.Menu
import at.ittrail.werkbank.ui.parts.Page
import at.ittrail.werkbank.ui.parts.PdfPages
import at.ittrail.werkbank.ui.parts.Playing
import at.ittrail.werkbank.ui.parts.Text
import at.ittrail.werkbank.ui.parts.ZoomImage
import at.ittrail.werkbank.ui.parts.mediaUrl
import at.ittrail.werkbank.ui.parts.pageInsets
import at.ittrail.werkbank.ui.parts.readable
import at.ittrail.werkbank.ui.parts.rememberPlaying
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Was beim Holen herauskam: noch nichts, der Inhalt oder der Satz, warum nicht */
sealed interface Got<out T> { data object Wait : Got<Nothing>; data class Yes<T>(val value: T) : Got<T>; data class No(val why: Phrase) : Got<Nothing> }
@Composable
fun <T> fetch(vararg keys: Any?, on: Boolean = true, get: suspend () -> T): Got<T> {
  val x by produceState<Got<T>>(Got.Wait, *keys, on) { if (on) value = tried { get() }.fold({ Got.Yes(it) }, { Got.No((it as Fail).phrase(FETCH)) }) }
  return x
}
@Composable
fun <T> Got<T>.Show(content: @Composable (T) -> Unit) = when (this) {
  Got.Wait -> Text(t("media.reading"), Modifier.padding(20.dp), LocalColors.current.ink2); is Got.No -> Text(t(why), Modifier.padding(20.dp)); is Got.Yes -> content(value)
}

/** Ein Asset im Ganzen. Der Kopf bleibt: weitergeben und einem Agent geben sind die häufigsten Handgriffe. */
@Composable
fun AssetScreen(id: String) {
  val store = LocalStore.current; val nav = LocalNav.current; val res = LocalResources.current; val ctx = LocalContext.current; val c = LocalColors.current; val now = LocalNow.current
  val a = live(Part.FINDS, id) { asset(id) }; val r = rights(id)
  if (a == null) { Page(null, head = { Box(Modifier.weight(1f)) }) { if (r.online) Empty(t("media.assetGone"), t("media.assetGoneText")) else Missing(r, t("remote.farAwayTitle", "name" to r.pc), t("media.farFile")) }; return }
  var menu by remember { mutableStateOf(false) }; val acts = acts(a, r)
  Page(null, head = {
    HeadText(a.name, listOf(t(if (a.by == Author.YOU) "media.fromYou" else "media.fromClaude"), if (a.size > 0uL) res.bytes(a.size.toLong()) else "", res.age(a.at, now)).filter { it.isNotEmpty() }.joinToString())
  }, actions = {
    if (r.online) IconButton("give", t("media.giveAgent"), { store.give(nav, a) }); Box { IconButton("dots", t("common.moreAbout", "name" to a.name), { menu = true }); Menu(menu, { menu = false }, acts) }
  }) { Box(Modifier.fillMaxSize()) { if (r.online) Content(a, r) else Missing(r, t("remote.farAwayTitle", "name" to r.pc), t("media.farFile")) } }
}

@Composable
private fun Content(a: Asset, r: Rights) {
  val store = LocalStore.current; val nav = LocalNav.current; val ctx = LocalContext.current; val client = store.client ?: return; val c = LocalColors.current
  var anyway by remember(a.id) { mutableStateOf(false) }
  if (!store.mayLoad && !anyway && (a.kind == AssetKind.VIDEO || a.size > 5_000_000uL)) { Empty(t("android.savingTitle"), t("android.savingText")) { Button(t("android.loadAnyway"), { anyway = true }) }; return }
  when (a.kind) {
    AssetKind.IMAGE -> fetch(a.id, a.at) { client.file(FileKind.ASSET, a.id, null) }.Show { path -> val img by produceState<Got<androidx.compose.ui.graphics.ImageBitmap>>(Got.Wait, path) { value = Pictures.load(path, 4096)?.let { Got.Yes(it) } ?: Got.No(phrase("android.imageUnreadable")) }; img.Show { Box(Modifier.fillMaxSize().background(c.table2)) { ZoomImage(it, a.name) } } }
    AssetKind.PDF -> fetch(a.id, a.at) { client.file(FileKind.ASSET, a.id, null) }.Show { path -> var bad by remember(path) { mutableStateOf(false) }; if (bad) Other(a, "android.pdfUnreadable") else PdfPages(File(path), { bad = true }, Modifier.background(c.table3)) }
    AssetKind.VIDEO, AssetKind.AUDIO -> Film(rememberPlaying(a.id, r.online) { client.mediaUrl(FileKind.ASSET, a.id, null) }, a.kind == AssetKind.AUDIO)
    AssetKind.HTML -> SealedPage(mediaUrl(a.id, r.online) { client.mediaUrl(FileKind.ASSET, a.id, null) })
    AssetKind.MARKDOWN -> fetch(a.id, a.at) { val s = client.assetText(a.id); withContext(Dispatchers.Default) { Markdown.parse(s) } }.Show { blocks ->
      LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(top = 14.dp, bottom = 40.dp), horizontalAlignment = Alignment.CenterHorizontally) { itemsIndexed(blocks) { _, b -> BlockView(b, { openLink(store, nav, ctx, a.projectId, it) }, Modifier.fillMaxWidth().readable().padding(horizontal = 18.dp).padding(top = 10.dp)) } }
    }
    AssetKind.TABLE -> fetch(a.id, a.at) { val s = client.assetText(a.id); withContext(Dispatchers.Default) { csv(s) } }.Show { Sheet(it) }
    AssetKind.TEXT -> fetch(a.id, a.at) { val s = client.assetText(a.id); withContext(Dispatchers.Default) { s.lines().chunked(80).map { it.joinToString("\n") } } }.Show { parts ->
      Box(Modifier.fillMaxSize().horizontalScroll(rememberScrollState())) { LazyColumn(contentPadding = PaddingValues(16.dp)) { itemsIndexed(parts) { _, s -> SelectionContainer { Text(s, style = Type.mono, softWrap = false) } } } }
    }
    AssetKind.OFFICE, AssetKind.MODEL, AssetKind.OTHER -> Other(a, "android.noPreview")
  }
}

/** Kann die App nicht zeigen: Dann hilft eine andere auf dem Gerät. */
@Composable
private fun Other(a: Asset, why: String) {
  val store = LocalStore.current; val ctx = LocalContext.current; val save = LocalSaver.current
  Empty(a.name, t(why)) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
      Button(t("android.openWith"), { openWith(store, ctx, a) }, icon = "external"); Button(t("app.share"), { shareAsset(store, ctx, a) }); Button(t("android.save"), { save(a) })
    }
  }
}
private fun openWith(store: Store, ctx: Context, a: Asset) = store.act(lost = FETCH) {
  val path = file(FileKind.ASSET, a.id, null); val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.dateien", File(path), a.name)
  try { ctx.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri, mime(a.name) ?: "*/*").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)) } catch (_: ActivityNotFoundException) { store.say(phrase("android.noAppFor"), true) }
}

@OptIn(UnstableApi::class)
@Composable
private fun Film(x: Playing, sound: Boolean) {
  val c = LocalColors.current
  Column(Modifier.fillMaxSize().windowInsetsPadding(pageInsets)) {
    Box(Modifier.weight(1f).fillMaxWidth().background(if (sound) c.table2 else Black), Alignment.Center) {
      if (x.failed) Text(t("android.cannotPlay"), Modifier.padding(24.dp), if (sound) c.ink else androidx.compose.ui.graphics.Color.White)
      else if (sound) Icon("sound", size = 64.dp, tint = c.ink2) else PlayerSurface(x.player, if (x.ratio > 0f) Modifier.aspectRatio(x.ratio) else Modifier.fillMaxSize())
    }
    Controls(x, Modifier.padding(vertical = 6.dp))
  }
}

/** Tabelle aus CSV: Kopfzeile fest, waagrecht und senkrecht zu schieben */
@Composable
private fun Sheet(rows: List<List<String>>) {
  val c = LocalColors.current; if (rows.isEmpty()) return; val d = LocalDensity.current; val n = rows.maxOf { it.size }
  // Breite nach dem, was in den ersten Zeilen steht; niemand will für eine lange Zelle drei Bildschirme schieben
  val widths = remember(rows, d) { List(n) { k -> with(d) { 8.2.sp.toDp() * rows.take(200).maxOf { it.getOrNull(k)?.length ?: 0 }.coerceIn(4, 34) } + 24.dp } }
  Box(Modifier.fillMaxSize().horizontalScroll(rememberScrollState())) {
    Column(Modifier.fillMaxHeight()) {
      val line = @Composable { r: List<String>, head: Boolean -> Row { for (k in 0 until n) Text(r.getOrElse(k) { "" }, Modifier.width(widths[k]).padding(horizontal = 12.dp, vertical = 9.dp), style = if (head) Type.sub else Type.second) } }
      Column(Modifier.background(c.table2)) { line(rows[0], true); Divider(Modifier.width(widths.reduce { a, b -> a + b }), c.line2) }
      LazyColumn { itemsIndexed(rows.drop(1)) { _, r -> SelectionContainer { line(r, false) }; Divider(Modifier.width(widths.reduce { a, b -> a + b })) } }
    }
  }
}
