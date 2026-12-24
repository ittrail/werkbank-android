package at.ittrail.werkbank.ui.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import at.ittrail.werkbank.text.t
import at.ittrail.werkbank.ui.Entry
import at.ittrail.werkbank.ui.LocalColors
import at.ittrail.werkbank.ui.Type
import at.ittrail.werkbank.ui.parts.Page
import at.ittrail.werkbank.ui.parts.Text
import at.ittrail.werkbank.ui.parts.pageInsets
import at.ittrail.werkbank.ui.parts.readable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** name, Lizenz, Datei mit dem Wortlaut */
private class Third(val name: String, val licence: String, val file: String)

/** Was von anderen in der App steckt, mit dem Wortlaut der Lizenz */
@Composable
fun LicencesScreen() {
  val ctx = LocalContext.current; val c = LocalColors.current; var open by rememberSaveable { mutableStateOf("") }
  val list by produceState(emptyList<Third>()) { value = withContext(Dispatchers.IO) { ctx.assets.open("lizenzen/liste.tsv").bufferedReader().useLines { l -> l.filter { it.isNotBlank() }.map { x -> x.split('\t').let { Third(it[0], it[1], it[2]) } }.toList() } } }
  Page(t("app.licences")) {
    LazyColumn(Modifier.fillMaxSize().windowInsetsPadding(pageInsets), contentPadding = PaddingValues(bottom = 24.dp)) {
      item { Text(t("app.licencesIntro"), Modifier.readable().padding(18.dp), c.ink2) }
      items(list, { it.name }) { x ->
        Column {
          Entry("${x.name}, ${x.licence}", { open = if (open == x.name) "" else x.name }) { Column(Modifier.fillMaxWidth().heightIn(min = 54.dp).padding(horizontal = 18.dp, vertical = 8.dp)) { Text(x.name, style = Type.strong); Text(x.licence, color = c.ink2, style = Type.small) } }
          if (open == x.name) { val text by produceState("", x.file) { value = withContext(Dispatchers.IO) { ctx.assets.open("lizenzen/${x.file}").bufferedReader().use { it.readText() } } }; SelectionContainer { Text(text, Modifier.padding(horizontal = 18.dp, vertical = 8.dp), c.ink2, style = Type.small) } }
        }
      }
    }
  }
}
