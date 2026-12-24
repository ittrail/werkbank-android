package at.ittrail.werkbank.state

import android.net.Uri
import at.ittrail.werkbank.kern.Asset
import at.ittrail.werkbank.kern.Contact
import at.ittrail.werkbank.kern.Meeting
import at.ittrail.werkbank.kern.Project
import at.ittrail.werkbank.kern.ProjectChange
import at.ittrail.werkbank.kern.Session
import at.ittrail.werkbank.kern.SessionState
import at.ittrail.werkbank.kern.UploadProgress
import at.ittrail.werkbank.text.t
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/* Was der Mensch tun kann, unabhängig davon, von welcher Ansicht aus. Entsteht dabei ein Terminal, öffnet sich die Ansicht sofort und zeigt den Start. */

fun quote(p: String) = "\"$p\""
fun peerOf(id: String): String = if (id.startsWith("@")) id.substring(1).substringBefore('~') else ""
/** `@k3f9q2mzt1~C:\Projects` → `C:\Projects`: Der Kurzname der Gegenstelle ist nichts für Menschen */
fun bare(id: String): String = if (id.startsWith("@")) id.substringAfter('~') else id

/** Mehrere Sitzungen parken; sagt danach, was damit endete */
fun Store.park(list: List<Session>) = act {
  val apps = list.flatMap { appsOf(it.id) }.map { res.t("common.appPort", "app" to it.title.ifEmpty { it.process }, "port" to it.port.toString()) }
  val n = park(list.map { it.id }).toInt()
  if (n > 0) say(if (apps.isEmpty()) phrase("common.parked", "n" to "$n") else phrase("common.parkedWithApps", "n" to "$n", "apps" to apps.joinToString()))
}
/** Weckt oder schreibt weiter. Läuft sie schon hier, geht die Nachricht in ihr Terminal. */
fun Store.send(s: Session, text: String) {
  // Das Schreibfeld weiß von einer Frage vielleicht einen Augenblick später als der Kern
  (client?.session(s.id) ?: s).held?.let { drafts.add(s.id, text); say(phrase(it)); return }
  histories[s.id].sent(text)
  val pty = s.ptyId
  if (pty != null) { lost.filter { it.id() == pty && it in inField }.forEach(::drop); prompts[pty] = s.id to text.trim(); terminals[pty].send(text); return }
  wake(s.id, text)
}
fun Store.wake(id: String, prompt: String? = null) {
  if (id in starting) return
  starting[id] = System.currentTimeMillis()
  scope.launchHere { val (c, r) = terminals.size; val ok = ask { openSession(id, prompt, c, r) }; starting.remove(id); if (ok == null && prompt != null) { histories[id].failed(prompt); drafts.add(id, prompt) } }
}
fun Store.bringHere(id: String, prompt: String?) {
  if (id in starting) return
  starting[id] = System.currentTimeMillis(); if (prompt != null) histories[id].sent(prompt)
  scope.launchHere { val (c, r) = terminals.size; val ok = ask { bringHere(id, prompt, c, r) }; starting.remove(id); if (ok == null && prompt != null) { histories[id].failed(prompt); drafts.add(id, prompt) } }
}
suspend fun Store.newAgent(nav: Nav, projectId: String, cwd: String, prompt: String): Boolean {
  val (c, r) = terminals.size
  val n = ask { newSession(projectId, cwd, prompt.ifBlank { null }, c, r) } ?: return false
  // Bis der PC die neue Sitzung meldet, steht dort, dass sie startet, statt dass es sie nicht gibt
  starting[n.sessionId] = System.currentTimeMillis(); scope.launch { delay(20_000); starting.remove(n.sessionId) }
  nav.sheet = null; nav.open(Place.OfSession(n.sessionId)); return true
}
fun Store.shell(nav: Nav, projectId: String, cwd: String, command: String? = null, title: String = command ?: cwd.trimEnd('\\', '/').substringAfterLast('\\').substringAfterLast('/')) = scope.launchHere {
  val (c, r) = terminals.size; val pty = ask { openShell(projectId, cwd, command, c, r) } ?: return@launchHere
  nav.open(Place.Shell(projectId, pty, title))
}
fun Store.hide(s: Session) = act({ say(phrase("menus.sessionHidden"), action = phrase("common.undo")) { act { undo(s.id) } } }) { hideSession(s.id) }
fun Store.hide(p: Project) = act({ say(phrase("menus.projectHidden", "name" to p.name), action = phrase("common.undo")) { act { updateProject(p.id, ProjectChange(hidden = false)) } } }) { updateProject(p.id, ProjectChange(hidden = true)) }
fun Store.remove(a: Asset) = act({ if (a.own) say(phrase("menus.inBin", "name" to a.name)) else say(phrase("menus.assetRemoved", "name" to a.name), action = phrase("common.undo")) { act { undo(a.id) } } }) { hideAsset(a.id) }
/** Entfernt etwas, das sich zurückholen lässt */
fun Store.removed(id: String, said: at.ittrail.werkbank.kern.Phrase, run: suspend at.ittrail.werkbank.kern.Client.() -> Unit) = act({ say(said, action = phrase("common.undo")) { act { undo(id) } } }, run = run)

fun Store.give(nav: Nav, a: Asset) { nav.sheet = Sheet.Give(a.projectId, a.name, asset = a.id) }
fun Store.give(nav: Nav, m: Meeting) = scope.launchHere {
  val file = ask(FETCH) { meetingProtocol(m.id) } ?: return@launchHere
  nav.sheet = Sheet.Give(m.projectId, res.t("menus.meetingName", "name" to m.name), res.t("menus.readMeetingFull", "file" to quote(file)), samePc = true)
}
fun contactText(r: android.content.res.Resources, c: Contact): String = r.t("common.contactNote", "details" to listOf(c.name, c.role, c.company, c.email, c.phone, c.note).filter { it.isNotBlank() }.joinToString())
/** Legt etwas in die Eingabe dieses Agents. Abgeschickt wird erst, wenn der Mensch es tut. */
fun Store.giveTo(nav: Nav, s: Session, text: String) { nav.sheet = null; put(s, text); nav.open(Place.OfSession(s.id)) }

/** Etwas wandert gerade auf den PC */
class Upload(val name: String) { var part by mutableFloatStateOf(0f); @Volatile var stopped = false }

/** Löscht ein Foto, das für Werkbank aufgenommen wurde. Dateien anderer Apps rührt das nicht an. */
fun Store.forget(uri: Uri) { if (uri.authority == "${app.packageName}.dateien") uri.lastPathSegment?.let { java.io.File(onTheWay(app), java.io.File(it).name).delete() } }

/** Bringt eine Datei des Geräts ins Projekt und liefert ihren Pfad am PC. Bilder kommen als JPEG oder PNG an, HEIC liest Claude nicht. */
suspend fun Store.bring(projectId: String, uri: Uri): String? {
  val f = try { withContext(Dispatchers.IO) { prepare(app, uri) } } catch (_: java.io.IOException) { null } catch (_: SecurityException) { null }
  // Ein eigenes Foto hat damit ausgedient, die Kopie geht nach dem Hochladen
  forget(uri)
  if (f == null) { say(phrase("app.uploadUnreadable"), true); return null }
  val up = Upload(f.name); uploads.add(up)
  try {
    return ask { upload(projectId, f.name, f.file.path, object : UploadProgress { override fun progress(sent: ULong, total: ULong): Boolean { up.part = if (total == 0uL) 1f else (sent.toDouble() / total.toDouble()).toFloat(); return !up.stopped } }) }
  } finally { uploads.remove(up); withContext(kotlinx.coroutines.NonCancellable + Dispatchers.IO) { f.file.delete() } }
}

/** Im Terminal ist eine Frage offen. Alles, was dort jetzt ankommt, gilt als Antwort: eine Ziffer aus einem Dateinamen genauso wie das Enter hinter einer Nachricht. */
val Session.asking get() = ptyId != null && (state == SessionState.WAITING_PERMISSION || state == SessionState.WAITING_DIALOG)
/** Beim Start fragt Claude vielleicht, ob es dem Ordner trauen darf. Das kennt der Stand nicht als Frage, ein Enter bestätigte es trotzdem. */
val Session.starts get() = ptyId != null && state == SessionState.STARTING
/** Warum gerade kein Enter von hier hinausgeht, als Satz */
val Session.held get() = if (asking) "app.sendAfter" else if (starts) "app.sendAfterStart" else null
/** Legt etwas in die Eingabe: ins Terminal, wenn es gerade zu sehen ist, sonst ins Schreibfeld */
fun Store.put(s: Session, text: String) {
  val now = client?.session(s.id) ?: s; val pty = now.ptyId
  if (now.asking || now.starts) { drafts.add(s.id, text); say(phrase(if (now.asking) "app.giftWaits" else "android.giftStarts")) } else if (pty != null && s.id in inTerminal) terminals[pty].screen.insert("$text ") else drafts.add(s.id, text)
}
/** Bringt Dateien ins Projekt der Sitzung und legt ihre Pfade in die Eingabe. Läuft weiter, wenn die Ansicht wechselt. */
fun Store.attach(s: Session, files: List<Uri>) = scope.launchHere { for (f in files) bring(s.projectId, f)?.let { put(client?.session(s.id) ?: s, quote(it)) } }
