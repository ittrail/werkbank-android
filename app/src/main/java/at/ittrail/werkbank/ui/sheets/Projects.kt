package at.ittrail.werkbank.ui.sheets

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import at.ittrail.werkbank.kern.Part
import at.ittrail.werkbank.kern.ProjectChange
import at.ittrail.werkbank.state.LocalNav
import at.ittrail.werkbank.state.LocalStore
import at.ittrail.werkbank.state.Place
import at.ittrail.werkbank.state.bare
import at.ittrail.werkbank.state.live
import at.ittrail.werkbank.state.rights
import at.ittrail.werkbank.text.leaf
import at.ittrail.werkbank.text.t
import at.ittrail.werkbank.ui.LocalColors
import at.ittrail.werkbank.ui.Type
import at.ittrail.werkbank.ui.parts.Ellipsis
import at.ittrail.werkbank.ui.parts.Field
import at.ittrail.werkbank.ui.parts.folds
import at.ittrail.werkbank.ui.parts.Note
import at.ittrail.werkbank.ui.parts.RadioRow
import at.ittrail.werkbank.ui.parts.SheetFrame
import at.ittrail.werkbank.ui.parts.Text
import at.ittrail.werkbank.ui.parts.TextButton
import at.ittrail.werkbank.ui.parts.Token
import at.ittrail.werkbank.ui.screens.canCreateOn

/** Namen der zwölf Markenfarben in ihrer Reihenfolge */
private val HUES = listOf("Red", "Orange", "Brown", "Olive", "Green", "Teal", "LightBlue", "Blue", "Violet", "Magenta", "Raspberry", "Slate")

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun EditProject(id: String, close: () -> Unit) {
  val c = LocalColors.current; val p = live(Part.SESSIONS, id) { project(id) } ?: return; val r = rights(id); val (busy, save) = saver(close); var name by rememberSaveable { mutableStateOf(p.name) }; var hue by rememberSaveable { mutableIntStateOf(p.hue.toInt()) }
  SheetFrame(t("dialogs.editProject"), close, { Foot(close, t("common.save"), !busy) { val n = name.trim(); save { updateProject(id, ProjectChange(name = if (r.work && n.isNotEmpty() && n != p.name) n else null, hue = if (hue != p.hue.toInt()) hue.toUByte() else null)) } } }) {
    if (r.work) Field(name, { name = it }, t("dialogs.name"), hint = t("dialogs.farName", "name" to r.pc), keys = KeyboardOptions(KeyboardCapitalization.Sentences)) else Text(p.name, style = Type.strong)
    Column {
      Text(t("dialogs.markColour"), Modifier.padding(bottom = 4.dp), style = Type.button)
      FlowRow(Modifier.selectableGroup()) { HUES.forEachIndexed { i, n -> val label = t("dialogs.hue$n"); Box(Modifier.size(54.dp).clip(CircleShape).selectable(i == hue, role = Role.RadioButton) { hue = i }.semantics { contentDescription = label }.then(if (i == hue) Modifier.border(2.dp, c.ink, CircleShape) else Modifier), Alignment.Center) { Token(remember(p, i) { p.copy(hue = i.toUByte()) }, 40.dp, dot = false) } } }
      Text(t("app.colourHere"), Modifier.padding(top = 4.dp), c.ink2, style = Type.small)
    }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) { Text(t("dialogs.farFolders", "name" to r.pc), style = Type.button); for (d in (listOf(p.root) + p.dirs).map(::bare).distinct()) Text(folds(d), color = c.ink2, style = Type.second) }
  }
}

@Composable
fun NewProject(close: () -> Unit) {
  val c = LocalColors.current; val nav = LocalNav.current; val peers = canCreateOn(live(Part.PEERS) { peers() }); var pc by rememberSaveable { mutableStateOf(peers.firstOrNull()?.id.orEmpty()) }; val (busy, save) = saver(close)
  var root by rememberSaveable { mutableStateOf("") }; var name by rememberSaveable { mutableStateOf("") }; var named by rememberSaveable { mutableStateOf(false) }
  SheetFrame(t("dialogs.newProject"), close, { Foot(close, t("dialogs.create"), root.isNotEmpty() && !busy) { save { val id = createProject(pc, name.trim().ifEmpty { leaf(root) }, root); nav.open(Place.OfProject(id)) } } }) {
    if (peers.isEmpty()) { Note(t("android.noCreate")); return@SheetFrame }
    if (peers.size > 1) Column(Modifier.selectableGroup()) { Text(t("remote.whichPc"), Modifier.padding(bottom = 4.dp), style = Type.button); for (p in peers) RadioRow(p.name, p.id == pc, { pc = p.id; root = "" }) }
    Column { Text(t("dialogs.folder"), Modifier.padding(bottom = 6.dp), style = Type.button); Folders(peer = pc) { root = it; if (!named) name = if (it.isEmpty()) "" else leaf(it) } }
    Field(name, { name = it; named = it.isNotEmpty() }, t("dialogs.name"), keys = KeyboardOptions(KeyboardCapitalization.Sentences)); Text(t("dialogs.projectsAppear"), color = c.ink2, style = Type.small)
  }
}
@Composable
fun Hidden(close: () -> Unit) {
  val store = LocalStore.current; val c = LocalColors.current; val list = live(Part.SESSIONS) { projects().filter { it.hidden } }
  SheetFrame(t("dialogs.hiddenProjects"), close) {
    if (list.isEmpty()) Text(t("android.noHidden"), color = c.ink2)
    for (p in list) Row(Modifier.heightIn(min = 48.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) { Token(p, 32.dp); Ellipsis(p.name, Modifier.weight(1f), Type.strong); TextButton(t("dialogs.unhide"), { store.act { updateProject(p.id, ProjectChange(hidden = false)) } }) }
  }
}
