package at.ittrail.werkbank.ui.screens

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Intent
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import at.ittrail.werkbank.BuildConfig
import at.ittrail.werkbank.device.LinkService
import at.ittrail.werkbank.kern.Part
import at.ittrail.werkbank.state.LocalNav
import at.ittrail.werkbank.state.LocalStore
import at.ittrail.werkbank.state.Place
import at.ittrail.werkbank.state.Sheet
import at.ittrail.werkbank.state.Theme
import at.ittrail.werkbank.state.live
import at.ittrail.werkbank.state.phrase
import at.ittrail.werkbank.text.bytes
import at.ittrail.werkbank.text.t
import at.ittrail.werkbank.ui.LocalColors
import at.ittrail.werkbank.ui.OnTheWeb
import at.ittrail.werkbank.ui.Type
import at.ittrail.werkbank.ui.openOutside
import at.ittrail.werkbank.ui.parts.Beside
import at.ittrail.werkbank.ui.parts.Button
import at.ittrail.werkbank.ui.parts.Field
import at.ittrail.werkbank.ui.parts.IconButton
import at.ittrail.werkbank.ui.parts.Note
import at.ittrail.werkbank.ui.parts.Page
import at.ittrail.werkbank.ui.parts.Segments
import at.ittrail.werkbank.ui.parts.SheetFrame
import at.ittrail.werkbank.ui.parts.SwitchRow
import at.ittrail.werkbank.ui.parts.Text
import at.ittrail.werkbank.ui.parts.TextButton
import at.ittrail.werkbank.ui.parts.pageInsets
import at.ittrail.werkbank.ui.sheets.Foot
import at.ittrail.werkbank.werkbank
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private val SIDE = Modifier.padding(horizontal = 18.dp)

/** Einstellungen dieses Geräts. Was am PC eingestellt wird, steht nur dort. */
@Composable
fun SettingsScreen() {
  val store = LocalStore.current; val nav = LocalNav.current; val prefs = store.prefs; val ctx = LocalContext.current; val app = ctx.werkbank; val res = LocalResources.current; val activity = LocalActivity.current; val c = LocalColors.current; val client = store.client ?: return
  var seen by remember { mutableIntStateOf(0) }; LifecycleResumeEffect(Unit) { seen++; onPauseOrDispose { } }
  Page(t("common.settings")) {
    Column(Modifier.fillMaxSize().imePadding().verticalScroll(rememberScrollState()).windowInsetsPadding(pageInsets).widthIn(max = 640.dp).padding(bottom = 32.dp)) {
      Group(t("app.thisDevice")) { DeviceName() }

      Group(t("app.lookGroup")) {
        Choice(t("dialogs.theme"), listOf(Theme.Auto to t("app.themeAuto"), Theme.Day to t("dialogs.themeDay"), Theme.Night to t("dialogs.themeNight")), prefs.theme) { prefs.theme = it }
        Choice(t("dialogs.language"), listOf("" to t("app.themeAuto"), "de" to "Deutsch", "en" to "English"), prefs.language) { prefs.language = it; if (Build.VERSION.SDK_INT < 33) activity?.recreate() }
        val size = prefs.fontSize.toInt()
        Row(SIDE.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) { Column(Modifier.weight(1f)) { Text(t("dialogs.fontSize")); Text(t("android.fontHint"), color = c.ink2, style = Type.small) }; IconButton("minus", t("android.fontSmaller"), { prefs.fontSize = maxOf(7f, size - 1f) }, enabled = size > 7); Text("$size", style = Type.num); IconButton("plus", t("android.fontLarger"), { prefs.fontSize = minOf(28f, size + 1f) }, enabled = size < 28) }
        SwitchRow(t("app.speakTerm"), prefs.speakTerminal, { prefs.speakTerminal = it }, hint = t("android.speakTermHint"))
      }

      Group(t("app.notifyGroup")) {
        val turn = { on: Boolean -> prefs.background = on; if (on) { app.notices.channels(); LinkService.start(ctx) } else LinkService.stop(ctx) }
        // Gefragt wird erst hier, wo zu sehen ist, wofür
        val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { turn(true); seen++ }
        SwitchRow(t("android.stay"), prefs.background, { on -> if (on && Build.VERSION.SDK_INT >= 33 && !app.notices.allowed) ask.launch(Manifest.permission.POST_NOTIFICATIONS) else turn(on) }, hint = t("android.stayHint"), enabled = !prefs.demo)
        if (prefs.background) {
          val allowed = remember(seen) { app.notices.allowed }; val awake = remember(seen) { ctx.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(ctx.packageName) }
          if (!allowed) Note(t("app.notifyDenied"), SIDE, trail = { TextButton(t("android.allow"), { ctx.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, ctx.packageName)) }) })
          SwitchRow(t("app.notifyNames"), !prefs.discreet, { prefs.discreet = !it }, hint = t("app.notifyNamesHint"))
          if (!awake) Note(t("android.battery"), SIDE.padding(top = 4.dp), trail = { TextButton(t("android.batteryGo"), { try { ctx.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) } catch (_: ActivityNotFoundException) { store.say(phrase("android.noAppFor"), true) } }) })
        }
      }

      Group(t("app.lockGroup")) {
        var off by remember { mutableStateOf(false) }; val possible = remember(seen) { app.lock.possible }
        SwitchRow(t("android.lock"), possible && store.locks, { on -> if (on) { prefs.lock = true } else if (store.mayWork) off = true else prefs.lock = false }, hint = t(if (possible) "app.lockHint" else "android.lockImpossible"), enabled = possible)
        if (possible && store.locks) Choice(t("app.lockAfter"), listOf(0 to t("app.lockNow"), 60 to t("app.lockMinutes", "n" to 1), 300 to t("app.lockMinutes", "n" to 5), 3600 to t("app.lockHours", "n" to 1)), prefs.lockAfter) { prefs.lockAfter = it }
        SwitchRow(t("android.hide"), prefs.hideInRecents, { prefs.hideInRecents = it }, hint = t("android.hideHint"))
        SwitchRow(t("android.screenshots"), prefs.screenshots, { prefs.screenshots = it }, hint = t("android.screenshotsHint"))
        Text(t("app.lost"), SIDE.padding(top = 6.dp), c.ink2, style = Type.second)
        if (off) SheetFrame(t("app.lockOffTitle"), { off = false }, { Foot({ off = false }, t("app.lockOffGo"), true, cancel = t("app.lockKeep")) { prefs.lock = false; off = false } }) { Text(t("app.lockOffText")) }
      }

      Group(t("app.dataGroup")) {
        SwitchRow(t("app.saveData"), prefs.saveData, { prefs.saveData = it }, hint = t("android.saveDataHint"))
        var cleared by remember { mutableIntStateOf(0) }; val size by produceState<Long?>(null, cleared) { value = withContext(Dispatchers.IO) { client.cacheSize().toLong() } }
        Line(t("app.cache"), size?.let { t("app.cacheSize", "size" to res.bytes(it)) }) { Button(t("app.cacheClear"), { store.act({ cleared++ }) { withContext(Dispatchers.IO) { clearCache() } } }, enabled = (size ?: 0) > 0) }
        Opens(t("usage.title"), t("usage.settingsHint")) { nav.open(Place.Usage) }
        if (!prefs.demo) Opens(t("app.demoOpen"), t("app.demoOpenHint")) { nav.reset(); store.demo(true) }
        val hidden = live(Part.SESSIONS) { projects().count { it.hidden } }; if (hidden > 0) Line(t("dialogs.hiddenProjects"), null) { Button(t("sidebar.showAll", "n" to hidden), { nav.sheet = Sheet.Hidden }) }
      }

      Group(t("app.aboutGroup")) {
        Line(t("app.version"), null) { Text(BuildConfig.VERSION_NAME, color = c.ink2) }
        Opens(t("android.privacy"), icon = "external") { openOutside(store, ctx, OnTheWeb.privacy(res)) }
        Opens(t("android.help"), icon = "external") { openOutside(store, ctx, OnTheWeb.help(res)) }
        Opens(t("app.licences")) { nav.open(Place.Licences) }
      }
    }
  }
}
@Composable private fun Group(title: String, content: @Composable ColumnScope.() -> Unit) { SectionHead(title, Modifier.padding(start = 2.dp)); Column(verticalArrangement = Arrangement.spacedBy(8.dp), content = content) }
@Composable
private fun <T> Choice(title: String, options: List<Pair<T, String>>, value: T, pick: (T) -> Unit) = Column(SIDE.padding(top = 4.dp, bottom = 10.dp)) { Text(title, Modifier.padding(bottom = 7.dp)); Segments(options, value, pick) }
@Composable
private fun Line(title: String, sub: String?, trail: @Composable () -> Unit) = Beside(SIDE.fillMaxWidth().heightIn(min = 52.dp), 14.dp, trail) { Column(it) { Text(title); if (sub != null) Text(sub, color = LocalColors.current.ink2, style = Type.small) } }

/** Der Knopf heißt überall gleich. Wer nur ihn hört, erfährt dazu, was er öffnet. */
@Composable
private fun Opens(title: String, sub: String? = null, icon: String? = null, go: () -> Unit) { val open = t("android.open"); Line(title, sub) { Button(open, go, Modifier.semantics { contentDescription = "$title, $open" }, icon = icon) } }

/** So heißt das Gerät am PC. Gespeichert wird, wenn man fertig ist, nicht bei jedem Buchstaben. */
@Composable
private fun DeviceName() {
  val store = LocalStore.current; val focus = LocalFocusManager.current; val now = live(Part.SETTINGS) { device().name }; var name by rememberSaveable(now) { mutableStateOf(now) }; val save by androidx.compose.runtime.rememberUpdatedState { if (name.trim() != now) try { store.client?.setDeviceName(name.trim()) } catch (e: at.ittrail.werkbank.kern.Fail) { store.say((e as at.ittrail.werkbank.kern.Fail.Failed).phrase, true) } }
  DisposableEffect(Unit) { onDispose { save() } }
  Text(t("remote.deviceName"), SIDE)
  Field(name, { name = it }, t("remote.deviceName"), SIDE, showLabel = false, hint = t("app.deviceNameHint"), keys = KeyboardOptions(KeyboardCapitalization.Words, imeAction = ImeAction.Done), done = { save(); focus.clearFocus() })
}
