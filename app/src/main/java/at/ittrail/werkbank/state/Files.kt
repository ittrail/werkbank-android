package at.ittrail.werkbank.state

import android.content.ContentResolver
import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import at.ittrail.werkbank.text.t
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import java.io.File
import java.io.IOException
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.UUID

/** Hier liegt, was gerade auf den PC wandert, auch ein eben aufgenommenes Foto. Unverschlüsselt, darum nur so lange. */
fun onTheWay(ctx: Context) = File(ctx.cacheDir, "unterwegs").apply { mkdirs() }

fun CoroutineScope.launchHere(run: suspend CoroutineScope.() -> Unit) { launch(block = run) }

class Prepared(val name: String, val file: File)
private val READABLE = setOf("image/png", "image/jpeg", "image/webp", "image/gif")

/** Kopie einer geteilten oder gewählten Datei, so wie sie auf den PC soll. */
fun prepare(ctx: Context, uri: Uri): Prepared {
  val r = ctx.contentResolver; val type = r.getType(uri) ?: MimeTypeMap.getSingleton().getMimeTypeFromExtension(MimeTypeMap.getFileExtensionFromUrl(uri.toString()).lowercase()).orEmpty()
  val out = File(onTheWay(ctx), UUID.randomUUID().toString())
  val image = type.startsWith("image/") && type !in READABLE && type != "image/svg+xml"
  var name = nameOf(r, uri) ?: "${ctx.resources.t(if (type.startsWith("image/")) "app.photoName" else "app.file")} ${LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH.mm.ss"))}"
  try { if (image) {
    val b = ImageDecoder.decodeBitmap(ImageDecoder.createSource(r, uri)) { d, _, _ -> d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE }
    out.outputStream().use { if (!b.compress(Bitmap.CompressFormat.JPEG, 92, it)) throw IOException("jpeg") }
    b.recycle(); name = name.substringBeforeLast('.') + ".jpg"
  } else {
    (r.openInputStream(uri) ?: throw IOException("leer")).use { i -> out.outputStream().use { i.copyTo(it) } }
    if ('.' !in name) MimeTypeMap.getSingleton().getExtensionFromMimeType(type)?.let { name = "$name.$it" }
  } } catch (e: Exception) { out.delete(); throw e }
  return Prepared(name, out)
}
private fun nameOf(r: ContentResolver, uri: Uri): String? = if (uri.scheme == "file") uri.lastPathSegment else r.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null }?.substringAfterLast('/')
