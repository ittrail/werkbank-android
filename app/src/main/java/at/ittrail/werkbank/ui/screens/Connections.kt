package at.ittrail.werkbank.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.core.graphics.toColorInt
import at.ittrail.werkbank.design.Palette
import at.ittrail.werkbank.kern.Level
import at.ittrail.werkbank.kern.Part
import at.ittrail.werkbank.kern.Peer
import at.ittrail.werkbank.kern.PeerStatus
import at.ittrail.werkbank.kern.Project
import at.ittrail.werkbank.kern.Shared
import at.ittrail.werkbank.state.LocalNav
import at.ittrail.werkbank.state.LocalStore
import at.ittrail.werkbank.state.Nav
import at.ittrail.werkbank.state.Place
import at.ittrail.werkbank.state.Sheet
import at.ittrail.werkbank.state.Store
import at.ittrail.werkbank.state.live
import at.ittrail.werkbank.text.LocalNow
import at.ittrail.werkbank.text.since
import at.ittrail.werkbank.text.t
import at.ittrail.werkbank.ui.LocalColors
import at.ittrail.werkbank.ui.Type
import at.ittrail.werkbank.ui.parts.Button
import at.ittrail.werkbank.ui.parts.Divider
import at.ittrail.werkbank.ui.parts.Empty
import at.ittrail.werkbank.ui.parts.IconButton
import at.ittrail.werkbank.ui.parts.Kind
import at.ittrail.werkbank.ui.parts.LinkMark
import at.ittrail.werkbank.ui.parts.LocalWide
import at.ittrail.werkbank.ui.parts.MetalPlate
import at.ittrail.werkbank.ui.parts.OnLacquer
import at.ittrail.werkbank.ui.parts.Page
import at.ittrail.werkbank.ui.parts.PeerDot
import at.ittrail.werkbank.ui.parts.Text
import at.ittrail.werkbank.ui.parts.Token
import at.ittrail.werkbank.ui.parts.bigText
import at.ittrail.werkbank.ui.parts.lacquer
import at.ittrail.werkbank.ui.parts.pageInsets
import at.ittrail.werkbank.ui.parts.pegboard
import at.ittrail.werkbank.ui.parts.short
import at.ittrail.werkbank.ui.parts.wireOf

/** Öffnet den Scanner. Wer sich noch umsieht, ist mit den Beispielen dann fertig. */
fun connect(store: Store, nav: Nav) { if (store.prefs.demo) { nav.reset(); store.demo(false) }; nav.open(Place.Join) }

/** Dieselben Farben wie am Desktop; leer = keine eigene */
val DOTS = Palette.punkte

/** Die Verbindungen: je PC ein Schild aus Blech, darunter hängen die Marken, die man von dort sieht. */
@Composable
fun ConnectionsScreen() {
  val nav = LocalNav.current; val store = LocalStore.current; val c = LocalColors.current; val wide = LocalWide.current
  val peers = live(Part.PEERS) { peers() }; val projects = live(Part.SESSIONS) { projects() }; val theirs = remember(projects) { projects.groupBy { it.peer } }
  Page(t("remote.title"), actions = { if (short) { if (bigText) IconButton("scan", t("app.connect"), { connect(store, nav) }) else Connect() }; IconButton("gear", t("common.settings"), { nav.open(Place.Settings) }) }) {
    LazyColumn(Modifier.weight(1f).fillMaxWidth(), contentPadding = PaddingValues(14.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
      if (peers.isEmpty()) item("none") { Empty(t("app.noPeers"), t("app.noPeersText")) }
      items(peers, { it.id }) { PeerCard(it, theirs[it.id].orEmpty()) }
    }
    // Quer am Handy steht der Knopf im Kopf, unten nähme er der Liste den Platz
    if (!short) Box(Modifier.fillMaxWidth().background(c.table2)) { Divider(); Box(Modifier.windowInsetsPadding(pageInsets).padding(horizontal = 14.dp, vertical = 9.dp)) { Button(t("app.connect"), { connect(store, nav) }, if (wide) Modifier else Modifier.fillMaxWidth(), Kind.Main, "scan") } }
  }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PeerCard(p: Peer, projects: List<Project>) {
  val c = LocalColors.current; val nav = LocalNav.current; val store = LocalStore.current; val now = LocalNow.current; val res = LocalResources.current; val gone = p.status == PeerStatus.REMOVED
  Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).border(1.dp, c.line, RoundedCornerShape(8.dp)).background(c.table2)) {
    OnLacquer {
      Column(Modifier.fillMaxWidth().lacquer().padding(start = 12.dp, end = 4.dp, top = 10.dp, bottom = 10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
          Box(Modifier.weight(1f)) { MetalPlate(p.status != PeerStatus.CONNECTED) { if (p.color.isNotEmpty()) PeerDot(p.color, 11.dp); Text(p.name, Modifier.weight(1f, false).semantics { this[androidx.compose.ui.semantics.SemanticsProperties.Heading] = Unit }) } }
          if (!gone) IconButton("pen", t("remote.rename", "name" to p.name), { nav.sheet = Sheet.EditPeer(p.id) }, size = 18.dp)
        }
        Row(Modifier.padding(top = 8.dp, start = 2.dp), Arrangement.spacedBy(9.dp), Alignment.CenterVertically) {
          LinkMark(wireOf(p.status))
          Text(if (p.saidRemoved) t("remote.saidRemoved") else when (p.status) { PeerStatus.CONNECTED -> t("remote.on"); PeerStatus.CONNECTING -> t("remote.dialing"); PeerStatus.VERSIONS -> t("remote.versions"); PeerStatus.REMOVED -> t("remote.removed"); PeerStatus.OFFLINE -> if (p.lastSeen > 0) t("remote.offlineSince", "when" to res.since(p.lastSeen, now)) else t("app.offline") }, style = Type.second)
        }
      }
      if (projects.isNotEmpty()) FlowRow(Modifier.fillMaxWidth().pegboard().padding(horizontal = 12.dp, vertical = 10.dp).semantics(mergeDescendants = true) { contentDescription = projects.joinToString { it.name } }, Arrangement.spacedBy(8.dp), Arrangement.spacedBy(8.dp)) { for (x in projects.filter { !it.hidden }.take(24)) Token(x, 38.dp, hung = true, dot = false) }
    }
    Column(Modifier.padding(14.dp), Arrangement.spacedBy(8.dp)) {
      when {
        gone -> { Text(t("remote.removedText", "name" to p.name), style = Type.second); Button(t("remote.dismiss"), { store.client?.removePeer(p.id) }) }
        else -> {
          p.granted?.let { g ->
            val n = projects.size
            Text(when (g.projects) { Shared.ALL -> t("remote.sumAll", "n" to n); Shared.SELECTION -> t("remote.sumSome", "n" to n); Shared.NOTHING -> t("remote.sumNone") }, style = Type.strong)
            Text(t(if (g.level == Level.WORK) "remote.youWork" else "remote.youView"), color = c.ink2, style = Type.second)
          } ?: Text(t("remote.wallUnknown"), color = c.ink2, style = Type.second)
          if (p.saidRemoved) Text(t("remote.saidRemovedText", "name" to p.name), style = Type.second)
          if (p.status == PeerStatus.VERSIONS) Text(t("remote.versionsText"), style = Type.second)
          p.proxyError?.let { Text(t(it), style = Type.second) }
          if (p.proxyLocked) Button(t("app.enterCode"), { nav.sheet = Sheet.ProxyCode(p.id) }, icon = "lock")
          Text(t("remote.viaProxy", "host" to p.proxyHost), color = c.ink2, style = Type.small)
          Text(t("remote.dotColor"), Modifier.padding(top = 4.dp), style = Type.second)
          FlowRow(Modifier.selectableGroup()) { for ((v, name) in DOTS) Dot(v, t(name), p.color.equals(v, true)) { store.client?.updatePeer(p.id, null, v) } }
          Button(t("remote.cut"), { nav.sheet = Sheet.CutPeer(p.id) }, Modifier.padding(top = 4.dp))
        }
      }
    }
  }
}
@Composable
private fun Dot(color: String, name: String, on: Boolean, pick: () -> Unit) {
  val c = LocalColors.current
  Box(Modifier.size(48.dp).clip(CircleShape).selectable(on, role = Role.RadioButton, onClick = pick).semantics { contentDescription = name }, Alignment.Center) {
    if (on) Box(Modifier.size(34.dp).border(2.dp, c.ink, CircleShape))
    Box(Modifier.size(24.dp).background(if (color.isEmpty()) c.table else Color(color.toColorInt()), CircleShape).border(1.5.dp, Color(0xFF131A16).copy(alpha = if (color.isEmpty()) .5f else 1f), CircleShape), Alignment.Center) { if (color.isEmpty()) at.ittrail.werkbank.ui.parts.Icon("close", size = 11.dp, tint = c.ink) }
  }
}
