package at.ittrail.werkbank.ui.parts

import android.text.format.DateFormat
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DisplayMode
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.TimeInput
import androidx.compose.material3.TimePicker
import androidx.compose.material3.TimePickerLayoutType
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import at.ittrail.werkbank.text.clockOf
import at.ittrail.werkbank.text.shortDay
import at.ittrail.werkbank.text.t
import at.ittrail.werkbank.text.timeOf
import at.ittrail.werkbank.ui.LocalColors
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset

/* Tag und Uhrzeit wählen, mit Kalender und Uhr von Material. Am Knopf steht, was gerade gilt. */

/** Ein Tag aus dem Kalender. may: welche zur Wahl stehen. Der Kalender rechnet in UTC, hier zählt der Tag am Ort: Mittag liegt in jeder Zeitzone sicher darin. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DayButton(label: String, at: Long, may: (LocalDate) -> Boolean, set: (Long) -> Unit) {
  val res = LocalResources.current; val zone = ZoneId.systemDefault(); var open by rememberSaveable { mutableStateOf(false) }
  Button("$label: ${res.shortDay(at, year = true)}", { open = true }, icon = "down")
  if (!open) return
  fun day(utc: Long) = Instant.ofEpochMilli(utc).atZone(ZoneOffset.UTC).toLocalDate()
  val low = short; val here = Instant.ofEpochMilli(at).atZone(zone).toLocalDate().atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
  val state = rememberDatePickerState(here, initialDisplayMode = if (low) DisplayMode.Input else DisplayMode.Picker, selectableDates = object : SelectableDates { override fun isSelectableDate(utcTimeMillis: Long) = may(day(utcTimeMillis)) })
  Picking(360.dp, low, { open = false }, { state.selectedDateMillis?.let { set(day(it).atTime(12, 0).atZone(zone).toInstant().toEpochMilli()) } }) { if (low) DatePicker(state, title = null, headline = null, showModeToggle = false) else DatePicker(state) }
}

/** „HH:MM“ von der Uhr. In einem niedrigen Fenster hat das Zifferblatt keinen Platz, und bei großer Schrift liegen seine Zahlen übereinander: Dort stehen gleich die Felder zum Tippen. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TimeButton(label: String, time: String, set: (String) -> Unit) {
  val res = LocalResources.current; var open by rememberSaveable { mutableStateOf(false) }
  Button("$label: ${res.clockOf(time)}", { open = true }, icon = "down")
  if (!open) return
  val now = timeOf(time) ?: LocalTime.of(7, 0); val state = rememberTimePickerState(now.hour, now.minute, DateFormat.is24HourFormat(LocalContext.current)); val low = short; val typed = low || bigText || LocalWindowInfo.current.containerDpSize.height < 640.dp
  Picking(340.dp, low, { open = false }, { set("%02d:%02d".format(java.util.Locale.ROOT, state.hour, state.minute)) }) {
    if (low) Box(Modifier.padding(start = 20.dp, top = 14.dp)) { TimeInput(state) }
    else Column(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 22.dp), Arrangement.spacedBy(16.dp), Alignment.CenterHorizontally) { Heading(label, Modifier.fillMaxWidth()); if (typed) TimeInput(state) else TimePicker(state, layoutType = TimePickerLayoutType.Vertical) }
  }
}

/**
 * Das Fenster um beide. Der Kalender ist fest 360 dp breit: Ein schmalerer Schirm schnitte ihn an beiden Seiten ab, darum wird dort alles zusammen kleiner.
 * low: „OK“ steht daneben, denn darunter läge es am quer gehaltenen Handy hinter der Tastatur.
 */
@Composable
private fun Picking(wide: Dp, low: Boolean, close: () -> Unit, set: () -> Unit, content: @Composable () -> Unit) {
  val c = LocalColors.current; val all = if (low) wide + 90.dp else wide; val fits = minOf(1f, (LocalWindowInfo.current.containerDpSize.width - 16.dp) / all)
  Dialog(close, DialogProperties(usePlatformDefaultWidth = false)) {
    val d = LocalDensity.current; val box = Modifier.width(all).clip(RoundedCornerShape(28.dp)).background(c.table); val ok = @Composable { m: Modifier -> Button(t("usage.ok"), { set(); close() }, m) }
    CompositionLocalProvider(LocalDensity provides Density(d.density * fits, d.fontScale)) {
      if (low) Row(box, verticalAlignment = Alignment.CenterVertically) { Box(Modifier.weight(1f)) { content() }; ok(Modifier.padding(end = 20.dp)) }
      else Column(box) { Box(Modifier.weight(1f, false)) { content() }; ok(Modifier.align(Alignment.End).padding(end = 18.dp, top = 8.dp, bottom = 16.dp)) }
    }
  }
}
