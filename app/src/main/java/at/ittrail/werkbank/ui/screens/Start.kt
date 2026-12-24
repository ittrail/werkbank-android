package at.ittrail.werkbank.ui.screens

import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import at.ittrail.werkbank.R
import at.ittrail.werkbank.kern.Phrase
import at.ittrail.werkbank.state.LocalNav
import at.ittrail.werkbank.state.LocalStore
import at.ittrail.werkbank.state.Place
import at.ittrail.werkbank.text.t
import at.ittrail.werkbank.ui.LocalColors
import at.ittrail.werkbank.ui.OnTheWeb
import at.ittrail.werkbank.ui.Type
import at.ittrail.werkbank.ui.openOutside
import at.ittrail.werkbank.ui.parts.Button
import at.ittrail.werkbank.ui.parts.Disc
import at.ittrail.werkbank.ui.parts.Heading
import at.ittrail.werkbank.ui.parts.Icon
import at.ittrail.werkbank.ui.parts.Kind
import at.ittrail.werkbank.ui.parts.OnLacquer
import at.ittrail.werkbank.ui.parts.SheetFrame
import at.ittrail.werkbank.ui.parts.Text
import at.ittrail.werkbank.ui.parts.TextButton
import at.ittrail.werkbank.ui.parts.lacquer
import at.ittrail.werkbank.ui.parts.pegboard
import at.ittrail.werkbank.ui.parts.short
import at.ittrail.werkbank.ui.sheets.Foot
import at.ittrail.werkbank.werkbank

/** Erster Start: ein Satz, was die App tut, und der eine Knopf, der sie in Gang bringt */
@Composable
fun WelcomeScreen() {
  val store = LocalStore.current; val nav = LocalNav.current; val ctx = LocalContext.current; val res = LocalResources.current; val c = LocalColors.current
  OnLacquer {
    Column(Modifier.fillMaxSize().lacquer().verticalScroll(rememberScrollState()), horizontalAlignment = Alignment.CenterHorizontally) {
      Box(Modifier.fillMaxWidth().pegboard().windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)).padding(horizontal = 24.dp, vertical = if (short) 12.dp else 34.dp), Alignment.Center) { Box(Modifier.widthIn(max = 460.dp).fillMaxWidth()) { Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) { for ((hue, mark) in listOf(7 to "SL", 0 to "PK", 3 to "FP")) Disc(hue, mark, 58.dp, hung = true) } } }
      Column(Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal)).padding(24.dp).widthIn(max = 460.dp), Arrangement.spacedBy(18.dp)) {
        Heading("Werkbank", style = Type.huge); Text(t("app.welcome"), style = Type.read)
        Button(t("app.connect"), { nav.open(Place.Join) }, Modifier.fillMaxWidth(), Kind.MainOnLacquer, "scan")
        Column(Modifier.fillMaxWidth().padding(top = 6.dp), Arrangement.spacedBy(9.dp)) { Heading(t("app.whereCode"), style = Type.sub); Way("board", t("app.whereCodePc")); Way("terminal", t("app.whereCodeService")) }
        Column(Modifier.padding(top = 10.dp)) { Button(t("app.lookAround"), { nav.reset(); store.demo(true) }, Modifier.fillMaxWidth(), Kind.OnLacquer); Text(t("app.lookAroundText"), Modifier.padding(top = 8.dp), c.onLacquer2, style = Type.small) }
        // Beides muss zu lesen sein, bevor jemand einen PC verbindet. In die Einstellungen kommt man erst danach.
        FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) { TextButton(t("android.privacy"), { openOutside(store, ctx, OnTheWeb.privacy(res)) }, flush = true); TextButton(t("android.help"), { openOutside(store, ctx, OnTheWeb.help(res)) }) }
      }
    }
  }
}
@Composable private fun Way(icon: String, text: String) = Row(horizontalArrangement = Arrangement.spacedBy(11.dp)) { Icon(icon, Modifier.padding(top = 1.dp), 18.dp, LocalColors.current.onLacquer2); Text(text, style = Type.second) }

/** Verschlossen: nichts vom Inhalt, nur der Weg hinein */
@Composable
fun LockScreen() {
  val activity = LocalActivity.current; val lock = LocalContext.current.werkbank.lock
  LifecycleResumeEffect(Unit) { if (!lock.refused) activity?.let { lock.ask(it) }; onPauseOrDispose { } }
  OnLacquer { Box(Modifier.fillMaxSize().lacquer().windowInsetsPadding(WindowInsets.safeDrawing).padding(24.dp), Alignment.Center) { Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(18.dp)) { Image(painterResource(R.drawable.marke), null, Modifier.size(96.dp)); Heading(t("app.locked"), style = Type.title); Button(t("app.unlock"), { activity?.let { lock.ask(it) } }, kind = Kind.OnLacquer, icon = "lock") } } }
}

/** Der Sicherheitsspeicher gibt nichts her. Meist hilft Entsperren; sonst bleibt nur ein neuer Anfang. */
@Composable
fun BrokenScreen(why: Phrase) {
  val store = LocalStore.current; var sure by remember { mutableStateOf(false) }
  OnLacquer { Box(Modifier.fillMaxSize().lacquer().windowInsetsPadding(WindowInsets.safeDrawing).padding(24.dp), Alignment.Center) { Column(Modifier.widthIn(max = 460.dp), Arrangement.spacedBy(16.dp)) { Text(t(why), style = Type.read); Button(t("session.retry"), store::load, Modifier.fillMaxWidth(), Kind.OnLacquer, "reload"); Button(t("android.startOver"), { sure = true }, Modifier.fillMaxWidth(), Kind.OnLacquer) } } }
  if (sure) SheetFrame(t("android.startOverTitle"), { sure = false }, { Foot({ sure = false }, t("android.startOverGo"), true, kind = Kind.Danger) { sure = false; store.startOver() } }) { Text(t("android.startOverText")) }
}
