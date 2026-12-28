package at.ittrail.werkbank.ui.screens

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.ImageDecoder
import android.net.Uri
import android.webkit.MimeTypeMap
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContract
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import at.ittrail.werkbank.MainActivity
import at.ittrail.werkbank.kern.Asset
import at.ittrail.werkbank.kern.AssetKind
import at.ittrail.werkbank.kern.Author
import at.ittrail.werkbank.kern.FileKind
import at.ittrail.werkbank.kern.Rights
import at.ittrail.werkbank.state.FETCH
import at.ittrail.werkbank.state.LocalNav
import at.ittrail.werkbank.state.LocalStore
import at.ittrail.werkbank.state.Place
import at.ittrail.werkbank.state.Store
import at.ittrail.werkbank.state.bring
import at.ittrail.werkbank.state.launchHere
import at.ittrail.werkbank.state.phrase
import at.ittrail.werkbank.state.save
import at.ittrail.werkbank.state.tried
import at.ittrail.werkbank.text.LocalNow
import at.ittrail.werkbank.text.age
import at.ittrail.werkbank.text.bytes
import at.ittrail.werkbank.text.t
import at.ittrail.werkbank.ui.Cargo
import at.ittrail.werkbank.ui.Entry
import at.ittrail.werkbank.ui.LocalColors
import at.ittrail.werkbank.ui.Type
import at.ittrail.werkbank.ui.assetActs
import at.ittrail.werkbank.ui.parts.Ellipsis
import at.ittrail.werkbank.ui.parts.Field
import at.ittrail.werkbank.ui.parts.Icon
import at.ittrail.werkbank.ui.parts.IconButton
import at.ittrail.werkbank.ui.parts.LocalWide
import at.ittrail.werkbank.ui.parts.Segments
import at.ittrail.werkbank.ui.parts.bigText
import java.io.File
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Was sich im Raster mit einem Bild zeigen lässt */
val Asset.visual: Boolean get() = kind == AssetKind.IMAGE || kind == AssetKind.VIDEO
val Asset.icon: String get() = when (kind) { AssetKind.IMAGE -> "assets"; AssetKind.VIDEO -> "video"; AssetKind.AUDIO -> "sound"; AssetKind.HTML -> "sitebin"; else -> "doc" }

/** Zuletzt gezeigte Bilder, höchstens ein Achtel des Speichers der App */
object Pictures {
  private val kept = object : android.util.LruCache<String, ImageBitmap>((Runtime.getRuntime().maxMemory() / 8192).toInt()) { override fun sizeOf(key: String, value: ImageBitmap) = value.width * value.height / 256 }
  /** Liest eine Bilddatei höchstens so groß, wie sie gebraucht wird */
  suspend fun load(path: String, most: Int): ImageBitmap? = kept["$path $most"] ?: withContext(Dispatchers.IO) {
    try {
      ImageDecoder.decodeBitmap(ImageDecoder.createSource(File(path))) { d, info, _ ->
        val big = maxOf(info.size.width, info.size.height); if (big > most) { val k = most.toFloat() / big; d.setTargetSize((info.size.width * k).toInt().coerceAtLeast(1), (info.size.height * k).toInt().coerceAtLeast(1)) }
      }.asImageBitmap()
    } catch (_: IOException) { null }
  }?.also { kept.put("$path $most", it) }
}

/** Darf gerade ohne Nachfragen geladen werden? „Mobilfunk sparen“ lässt Vorschaubilder und Videos nur ohne Volumentarif laufen. */
val Store.mayLoad: Boolean get() = !prefs.saveData || !network.metered

@Composable
fun Thumb(a: Asset, r: Rights, modifier: Modifier = Modifier) {
  val store = LocalStore.current; val c = LocalColors.current; val client = store.client; val may = store.mayLoad
  val img by produceState<ImageBitmap?>(null, a.id, a.at, r.online, may) { if (a.kind == AssetKind.IMAGE && client != null && may) tried { client.file(FileKind.THUMB, a.id, null) }.getOrNull()?.let { value = Pictures.load(it, 640) } }
  Box(modifier.background(c.table3), Alignment.Center) { val i = img; if (i != null) Image(i, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) else Icon(a.icon, size = 26.dp, tint = c.ink2) }
}

fun LazyListScope.assetGrid(list: List<Asset>, columns: Int, r: Rights, key: String) = items(list.chunked(columns), { "$key-${it[0].id}" }, { "tiles" }) { Tiles(it, columns, r, Modifier.padding(horizontal = 16.dp, vertical = 7.dp)) }
/** Wie viele Kacheln nebeneinander Platz haben. Bei großer Schrift braucht jede mehr Breite. */
@Composable
fun columnsIn(wide: Dp): Int = if (bigText) (wide / 260.dp).toInt().coerceIn(1, 4) else (wide / 168.dp).toInt().coerceIn(2, 8)
/** Eine Reihe im Raster. Ist sie nicht voll, bleibt rechts Platz. */
@Composable
fun Tiles(row: List<Asset>, columns: Int, r: Rights, modifier: Modifier = Modifier) = Row(modifier.fillMaxWidth(), Arrangement.spacedBy(14.dp)) { for (a in row) Tile(a, r, Modifier.weight(1f)); repeat(columns - row.size) { Box(Modifier.weight(1f)) } }
@Composable
private fun Tile(a: Asset, r: Rights, modifier: Modifier) {
  val nav = LocalNav.current; val c = LocalColors.current; val res = LocalResources.current; val now = LocalNow.current; val by = t(if (a.by == Author.YOU) "sidebar.fromYou" else "media.fromClaude")
  val sub = listOf(by, res.age(a.at, now)).filter { it.isNotEmpty() }.joinToString()
  Entry("${a.name}, $sub", { nav.open(Place.OfAsset(a.id)) }, modifier, acts(a, r), cargo = Cargo(a.name, Place.OfAsset(a.id))) {
    Column { Thumb(a, r, Modifier.fillMaxWidth().aspectRatio(4 / 3f).clip(RoundedCornerShape(6.dp)).border(1.dp, c.line, RoundedCornerShape(6.dp))); Ellipsis(a.name, Modifier.padding(top = 5.dp), Type.second); Ellipsis(sub, style = Type.small, color = c.ink2) }
  }
}
@Composable
fun FileRow(a: Asset, r: Rights, modifier: Modifier = Modifier, open: (() -> Unit)? = null) {
  val nav = LocalNav.current; val c = LocalColors.current; val res = LocalResources.current; val now = LocalNow.current; val sub = listOf(t(if (a.by == Author.YOU) "sidebar.fromYou" else "media.fromClaude"), if (a.size > 0uL) res.bytes(a.size.toLong()) else "", res.age(a.at, now)).filter { it.isNotEmpty() }.joinToString()
  Entry("${a.name}, $sub", open ?: { nav.open(Place.OfAsset(a.id)) }, modifier, if (open == null) acts(a, r) else emptyList(), cargo = if (open == null) Cargo(a.name, Place.OfAsset(a.id)) else null) {
    Row(Modifier.fillMaxWidth().heightIn(min = 58.dp).padding(horizontal = 16.dp, vertical = 8.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) { Icon(a.icon, size = 20.dp, tint = c.ink2); Column(Modifier.weight(1f)) { Ellipsis(a.name, style = Type.strong); Ellipsis(sub, style = Type.second, color = c.ink2) } }
  }
}
@Composable
fun acts(a: Asset, r: Rights) = run { val store = LocalStore.current; val nav = LocalNav.current; val res = LocalResources.current; val ctx = LocalContext.current; val wide = LocalWide.current; val save = LocalSaver.current; remember(a, r, res, wide, save) { assetActs(store, nav, res, a, r, wide, { shareAsset(store, ctx, a) }) { save(a) } } }

@Composable
fun AssetFilter(q: String, set: (String) -> Unit, by: Int, pick: (Int) -> Unit, add: (() -> Unit)?) = Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp), Arrangement.spacedBy(10.dp)) {
  Row(verticalAlignment = Alignment.CenterVertically) { Field(q, set, t("project.assetsFilterLabel"), Modifier.weight(1f), placeholder = t("project.assetsFilter"), showLabel = false); if (add != null) IconButton("plus", t("project.assetsAdd"), add) }
  Segments(listOf(0 to t("project.originAll"), 1 to t("project.originYou"), 2 to t("project.originClaude")), by, pick)
}

/** Öffnet die Dateiauswahl des Systems und bringt das Gewählte ins Projekt */
@Composable
fun pickFiles(projectId: String): () -> Unit {
  val store = LocalStore.current; val get = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { list -> store.scope.launchHere { for (u in list) if (store.bring(projectId, u) != null && u == list.last()) store.say(phrase("android.uploaded", "n" to "${list.size}")) } }
  return { get.launch(arrayOf("*/*")) }
}

/** Wie `CreateDocument`, nur steht der Typ erst fest, wenn jemand etwas speichert. Der Dialog kommt vom System, darum braucht die App dafür keine Berechtigung. */
private object NewFile : ActivityResultContract<String, Uri?>() {
  override fun createIntent(context: Context, input: String) = Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType(mime(input) ?: "application/octet-stream").putExtra(Intent.EXTRA_TITLE, input)
  override fun parseResult(resultCode: Int, intent: Intent?) = intent?.takeIf { resultCode == Activity.RESULT_OK }?.data
}
val LocalSaver = staticCompositionLocalOf<(Asset) -> Unit> { {} }
/** Fragt, wohin eine Datei vom PC soll. Wohnt ganz oben: Drehen und das Ende des Prozesses übersteht der Dialog, die Zeile, aus der er kam, vielleicht nicht. */
@Composable
fun rememberSaver(): (Asset) -> Unit {
  val store = LocalStore.current; var asked by rememberSaveable { mutableStateOf(listOf("", "")) }
  val ask = rememberLauncherForActivityResult(NewFile) { to -> if (to != null) store.save(asked[0], asked[1], to) }
  return remember(store, ask) { { a -> asked = listOf(a.id, a.name); try { ask.launch(a.name) } catch (_: ActivityNotFoundException) { store.say(phrase("android.noAppFor"), true) } } }
}
fun mime(name: String): String? = MimeTypeMap.getSingleton().getMimeTypeFromExtension(name.substringAfterLast('.', "").lowercase())

/** Reicht eine Kopie an eine andere App weiter. Erst holen, dann fragen, wohin. Werkbank selbst steht nicht zur Wahl, von dort kommt die Datei ja. */
fun shareAsset(store: Store, ctx: Context, a: Asset) = store.scope.launchHere { val path = store.ask(FETCH) { file(FileKind.ASSET, a.id, null) } ?: return@launchHere; sendFile(store, ctx, File(path), a.name) }
fun sendFile(store: Store, ctx: Context, f: File, name: String) {
  try {
    val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.dateien", f, name)
    ctx.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType(mime(name) ?: "application/octet-stream").putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION).apply { clipData = android.content.ClipData.newRawUri(name, uri) }, null).putExtra(Intent.EXTRA_EXCLUDE_COMPONENTS, arrayOf(ComponentName(ctx, MainActivity::class.java))))
  } catch (_: ActivityNotFoundException) { store.say(phrase("android.noAppFor"), true) }
}
