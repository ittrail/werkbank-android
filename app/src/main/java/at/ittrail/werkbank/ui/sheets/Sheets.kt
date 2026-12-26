package at.ittrail.werkbank.ui.sheets

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import at.ittrail.werkbank.kern.Contact
import at.ittrail.werkbank.kern.Part
import at.ittrail.werkbank.state.LocalNav
import at.ittrail.werkbank.state.LocalStore
import at.ittrail.werkbank.state.Place
import at.ittrail.werkbank.state.Sheet
import at.ittrail.werkbank.state.live
import at.ittrail.werkbank.state.phrase
import at.ittrail.werkbank.state.rights
import at.ittrail.werkbank.text.t
import at.ittrail.werkbank.ui.LocalColors
import at.ittrail.werkbank.ui.SHORTCUTS
import at.ittrail.werkbank.ui.Type
import at.ittrail.werkbank.ui.parts.Button
import at.ittrail.werkbank.ui.parts.Field
import at.ittrail.werkbank.ui.parts.Kind
import at.ittrail.werkbank.ui.parts.SheetFrame
import at.ittrail.werkbank.ui.parts.Text
import at.ittrail.werkbank.ui.parts.TextButton
import at.ittrail.werkbank.ui.parts.bigText
import kotlinx.coroutines.launch

/** Fragen und Formulare. Sie liegen über allem und gehen mit derselben Geste wie jede andere Ansicht. */
@Composable
fun Sheets() {
  val nav = LocalNav.current; val store = LocalStore.current; val x = nav.sheet ?: return; val close = { nav.sheet = null }
  if (store.client == null) return
  androidx.compose.runtime.key(x) {
    when (x) {
      is Sheet.NewAgent -> NewAgent(x, close); is Sheet.Give -> Give(x, close); is Sheet.Shared -> SharedIn(x, close); is Sheet.Attach -> Attach(x.sessionId, close)
      is Sheet.TakeOver -> TakeOver(x, close); is Sheet.Move -> Move(x.sessionId, close); is Sheet.EditProject -> EditProject(x.id, close); Sheet.NewProject -> NewProject(close); Sheet.Hidden -> Hidden(close)
      is Sheet.EditSite -> EditSite(x, close); is Sheet.EditLink -> EditLink(x, close); is Sheet.EditContact -> EditContact(x, close); is Sheet.EditPlan -> EditPlan(x, close); is Sheet.EditPeer -> EditPeer(x.id, close); is Sheet.CutPeer -> CutPeer(x.id, close); is Sheet.ProxyCode -> ProxyCode(x.peerId, close)
      is Sheet.RenameMeeting -> RenameMeeting(x.id, close); is Sheet.BinMeeting -> BinMeeting(x.id, close); Sheet.Keys -> Keys(close)
    }
  }
}

/** Abbrechen und die eine Tat */
@Composable
fun RowScope.Foot(close: () -> Unit, go: String, enabled: Boolean, icon: String? = null, kind: Kind = Kind.Main, cancel: String = t("common.cancel"), run: () -> Unit) { Button(cancel, close, kind = Kind.Quiet); Button(go, run, kind = kind, icon = icon, enabled = enabled) }

/** Führt aus und schließt erst, wenn es geklappt hat: Was jemand eingetippt hat, bleibt bei einem Fehler stehen. */
@Composable
fun saver(close: () -> Unit): Pair<Boolean, (suspend at.ittrail.werkbank.kern.Client.() -> Unit) -> Unit> {
  val store = LocalStore.current; var busy by remember { mutableStateOf(false) }
  return busy to { run -> if (!busy) { busy = true; store.scope.launch { val ok = store.ask { run(); true }; busy = false; if (ok != null) close() } } }
}
private val URL = KeyboardOptions(KeyboardCapitalization.None, autoCorrectEnabled = false, keyboardType = KeyboardType.Uri, imeAction = ImeAction.Next)
private val WORDS = KeyboardOptions(KeyboardCapitalization.Sentences, imeAction = ImeAction.Next)
internal val SECRET = KeyboardOptions(KeyboardCapitalization.None, autoCorrectEnabled = false, keyboardType = KeyboardType.Password, imeAction = ImeAction.Done)

@Composable
private fun EditSite(x: Sheet.EditSite, close: () -> Unit) {
  val old = x.id?.let { id -> live(Part.FINDS, id) { sites(x.projectId).find { it.id == id } } }; val r = rights(x.projectId); val (busy, save) = saver(close)
  var url by rememberSaveable { mutableStateOf(old?.url.orEmpty()) }; var name by rememberSaveable { mutableStateOf(old?.name.orEmpty()) }; var pass by remember { mutableStateOf("") }; var drop by remember { mutableStateOf(false) }
  val go = { if (url.isNotBlank()) save { saveSite(x.projectId, x.id, name.trim(), url.trim(), if (drop) "" else pass.ifEmpty { null }) } }
  SheetFrame(t(if (old == null) "dialogs.siteNew" else "dialogs.siteEdit"), close, { Foot(close, t("common.save"), url.isNotBlank() && !busy, run = go) }) {
    if (old == null || old.manual) Field(url, { url = it }, t("dialogs.address"), placeholder = t("dialogs.siteExample"), keys = URL) else Text(old.url, style = Type.second, color = LocalColors.current.ink2)
    Field(name, { name = it }, t("dialogs.name"), keys = WORDS)
    Field(pass, { pass = it; drop = false }, t("dialogs.sitePassword"), hint = t("app.sitePasswordHint", "name" to r.pc), placeholder = t(if (drop) "dialogs.sitePasswordNone" else if (old?.hasPassword == true) "dialogs.sitePasswordKeep" else "dialogs.sitePasswordNone"), secret = true, keys = SECRET, done = go)
    if (old?.hasPassword == true && !drop && pass.isEmpty()) TextButton(t("android.passwordRemove"), { drop = true }, flush = true)
  }
}
@Composable
private fun EditLink(x: Sheet.EditLink, close: () -> Unit) {
  val old = x.id?.let { id -> live(Part.FINDS, id) { links(x.projectId).find { it.id == id } } }; val (busy, save) = saver(close)
  var url by rememberSaveable { mutableStateOf(old?.url.orEmpty()) }; var title by rememberSaveable { mutableStateOf(old?.title.orEmpty()) }; val go = { if (url.isNotBlank()) save { saveLink(x.projectId, x.id, url.trim(), title.trim()) } }
  SheetFrame(t(if (old == null) "dialogs.linkNew" else "dialogs.linkEdit"), close, { Foot(close, t("common.save"), url.isNotBlank() && !busy, run = go) }) { Field(url, { url = it }, t("dialogs.address"), keys = URL); Field(title, { title = it }, t("dialogs.linkTitle"), keys = WORDS.copy(imeAction = ImeAction.Done), done = go) }
}
@Composable
private fun EditContact(x: Sheet.EditContact, close: () -> Unit) {
  val old = x.id?.let { id -> live(Part.FINDS, id) { contacts(x.projectId).find { it.id == id } } }; val (busy, save) = saver(close)
  var name by rememberSaveable { mutableStateOf(old?.name.orEmpty()) }; var role by rememberSaveable { mutableStateOf(old?.role.orEmpty()) }; var company by rememberSaveable { mutableStateOf(old?.company.orEmpty()) }; var email by rememberSaveable { mutableStateOf(old?.email.orEmpty()) }; var phone by rememberSaveable { mutableStateOf(old?.phone.orEmpty()) }; var note by rememberSaveable { mutableStateOf(old?.note.orEmpty()) }
  SheetFrame(t(if (old == null) "dialogs.contactNew" else "dialogs.contactEdit"), close, { Foot(close, t("common.save"), name.isNotBlank() && !busy) { save { saveContact(Contact(x.id.orEmpty(), x.projectId, name.trim(), role.trim(), company.trim(), email.trim(), phone.trim(), note.trim())) } } }) {
    Field(name, { name = it }, t("dialogs.name"), keys = WORDS.copy(KeyboardCapitalization.Words)); Field(role, { role = it }, t("dialogs.role"), keys = WORDS); Field(company, { company = it }, t("dialogs.company"), keys = WORDS)
    Field(email, { email = it }, t("dialogs.email"), keys = KeyboardOptions(KeyboardCapitalization.None, autoCorrectEnabled = false, keyboardType = KeyboardType.Email, imeAction = ImeAction.Next)); Field(phone, { phone = it }, t("dialogs.phone"), keys = KeyboardOptions(keyboardType = KeyboardType.Phone, imeAction = ImeAction.Next)); Field(note, { note = it }, t("dialogs.note"), lines = 3, keys = KeyboardOptions(KeyboardCapitalization.Sentences))
  }
}

@Composable
private fun EditPeer(id: String, close: () -> Unit) {
  val store = LocalStore.current; val p = live(Part.PEERS, id) { peers().find { it.id == id } } ?: return; var name by rememberSaveable { mutableStateOf(p.name) }
  val go = { if (name.isNotBlank()) { store.client?.updatePeer(id, name.trim(), null); close() } }
  SheetFrame(t("remote.rename", "name" to p.name), close, { Foot(close, t("common.save"), name.isNotBlank(), run = go) }) { Field(name, { name = it }, t("remote.renameField", "name" to p.name), keys = WORDS.copy(KeyboardCapitalization.Words, imeAction = ImeAction.Done), done = go) }
}
@Composable
private fun CutPeer(id: String, close: () -> Unit) {
  val store = LocalStore.current; val nav = LocalNav.current; val p = live(Part.PEERS, id) { peers().find { it.id == id } } ?: return
  SheetFrame(t("remote.cutTitle", "name" to p.name), close, { Foot(close, t("remote.cutGo"), true, kind = Kind.Danger, cancel = t("remote.cutKeep")) { store.client?.removePeer(id); nav.forget(id); close() } }) { Text(t("app.cutText", "name" to p.name)) }
}
/** Der Zugangscode des Proxys. Er steckt sonst im Einladungslink; hier steht er nur, wenn er fehlt oder inzwischen ein anderer gilt. Zu sehen ist er nie. */
@Composable
private fun ProxyCode(id: String, close: () -> Unit) {
  val store = LocalStore.current; val p = live(Part.PEERS, id) { peers().find { it.id == id } } ?: return; var code by remember { mutableStateOf("") }
  val go = { if (code.isNotBlank()) try { store.client?.setProxyCode(p.proxy, code.trim()); close() } catch (e: at.ittrail.werkbank.kern.Fail) { store.say((e as at.ittrail.werkbank.kern.Fail.Failed).phrase, true) } }
  SheetFrame(t("remote.code"), close, { Foot(close, t("common.save"), code.isNotBlank(), run = go) }) { Text(t("app.enterCodeText", "host" to p.proxyHost)); Field(code, { code = it }, t("remote.code"), secret = true, keys = SECRET, done = go) }
}

@Composable
private fun RenameMeeting(id: String, close: () -> Unit) {
  val nav = LocalNav.current; val store = LocalStore.current; val old = remember(id) { nameOfMeeting(store, id) }; var name by rememberSaveable { mutableStateOf(old) }; val (busy, save) = saver(close)
  val go = { if (name.isNotBlank()) save { val now = renameMeeting(id, name.trim()); nav.swap(Place.OfMeeting(id), Place.OfMeeting(now)) } }
  SheetFrame(t("media.rename"), close, { Foot(close, t("common.save"), name.isNotBlank() && !busy, run = go) }) { Field(name, { name = it }, t("media.nameLabel"), keys = WORDS.copy(imeAction = ImeAction.Done), done = go) }
}
@Composable
private fun BinMeeting(id: String, close: () -> Unit) {
  val nav = LocalNav.current; val store = LocalStore.current; val name = remember(id) { nameOfMeeting(store, id) }; val (busy, save) = saver(close)
  SheetFrame(t("app.meetingBin", "name" to name), close, { Foot(close, t("main.trashMeetingYes"), !busy, "trash", Kind.Danger, t("main.trashMeetingNo")) { save { if (removeMeeting(id)) { nav.drop(Place.OfMeeting(id)); store.say(phrase("menus.inBin", "name" to name)) } else throw at.ittrail.werkbank.kern.Fail.Failed(phrase("android.meetingInUse")) } } }) { Text(t("app.meetingBinText")) }
}
private fun nameOfMeeting(store: at.ittrail.werkbank.state.Store, id: String): String = store.client?.run { projects().firstNotNullOfOrNull { p -> meetings(p.id).find { it.id == id } } }?.name.orEmpty()

/** Tasten für alle, die eine Tastatur angeschlossen haben */
@Composable
private fun Keys(close: () -> Unit) = SheetFrame(t("dialogs.keys"), close) {
  val c = LocalColors.current
  for (s in SHORTCUTS) {
    val keys = listOfNotNull(t("common.keyCtrl"), if (s.shift) t("common.keyShift") else null, if ('.' in s.shown) t(s.shown) else s.shown).joinToString("+\u200b") // Wird die Spalte eng, bricht es hinter dem Plus um und nicht mitten im Wort
    if (bigText) Column { Text(keys, style = Type.num); Text(t(s.text), color = c.ink2, style = Type.second) }
    else Row(Modifier.fillMaxWidth().heightIn(min = 32.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) { Text(keys, Modifier.weight(.42f), style = Type.num); Text(t(s.text), Modifier.weight(.58f), c.ink2, style = Type.second) }
  }
  Column { Text(t("android.keysTerminal"), color = c.ink2, style = Type.second) }
}
