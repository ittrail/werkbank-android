import groovy.json.JsonSlurper
import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.tasks.CacheableTask
import org.gradle.api.tasks.InputFiles
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction
import java.io.File

/**
 * Macht aus den gemeinsamen Textdateien (`<sprache>/<bereich>.json`, wie `werkbank/src/shared/i18n`) Ressourcen für Android und eine Tabelle
 * vom Schlüssel zur Ressource: Der Kern nennt seine Sätze beim Schlüssel, und `t("home.working")` im Code liest sich wie am Desktop.
 * Platzhalter bleiben als `{name}` stehen, sie werden erst beim Anzeigen gefüllt. Fehlt eine Sprache oder ein Platzhalter, bricht der Bau ab.
 */
@CacheableTask
abstract class TextsTask : DefaultTask() {
  /** Ordner mit je einem Unterordner `de` und `en`. Spätere gewinnen. */
  @get:InputFiles @get:PathSensitive(PathSensitivity.RELATIVE) abstract val sources: ConfigurableFileCollection
  @get:OutputDirectory abstract val resources: DirectoryProperty
  @get:OutputDirectory abstract val code: DirectoryProperty

  @TaskAction fun run() {
    val de = read("de"); val en = read("en")
    if (de.isEmpty()) throw GradleException("Keine Texte gefunden in ${sources.files}")
    val wrong = (de.keys + en.keys).filter { k -> de[k] == null || en[k] == null || de.getValue(k).holes() != en.getValue(k).holes() || (de.getValue(k) is Map<*, *>) != (en.getValue(k) is Map<*, *>) }
    if (wrong.isNotEmpty()) throw GradleException("Texte passen zwischen Deutsch und Englisch nicht zusammen: ${wrong.sorted().joinToString()}")
    val out = resources.get().asFile.apply { deleteRecursively() }
    write(File(out, "values/texts.xml"), en); write(File(out, "values-de/texts.xml"), de)
    table(de)
  }

  private fun read(lang: String): Map<String, Any> {
    val all = sortedMapOf<String, Any>()
    for (root in sources.files) for (f in File(root, lang).listFiles { f -> f.extension == "json" }.orEmpty().sorted()) {
      @Suppress("UNCHECKED_CAST") for ((k, v) in JsonSlurper().parse(f, "UTF-8") as Map<String, Any>) all["${f.nameWithoutExtension}.$k"] = v
    }
    return all
  }
  private fun Any.forms(): Map<String, String> = if (this is Map<*, *>) entries.associate { "${it.key}" to "${it.value}" } else mapOf("other" to toString())
  // Die Einzahl darf auf {n} verzichten: „Eine Sitzung wurde unterbrochen“
  private fun Any.holes(): Set<String> = forms().getValue("other").let { t -> Regex("\\{(\\w+)\\}").findAll(t).map { it.groupValues[1] }.toSet() }

  private fun write(f: File, texts: Map<String, Any>) {
    f.parentFile.mkdirs()
    f.writeText(buildString {
      append("<?xml version=\"1.0\" encoding=\"utf-8\"?>\n<resources>\n")
      for ((k, v) in texts) {
        if (v is Map<*, *>) { append("<plurals name=\"${id(k)}\">"); for ((q, t) in v.forms()) append("<item quantity=\"$q\">${esc(t)}</item>"); append("</plurals>\n") }
        else append("<string name=\"${id(k)}\">${esc(v.toString())}</string>\n")
      }
      append("</resources>\n")
    })
  }
  private fun id(key: String) = key.replace('.', '_')
  private fun esc(t: String): String = "\"" + t.replace("\\", "\\\\").replace("&", "&amp;").replace("<", "&lt;").replace("\"", "\\\"").replace("'", "\\'").replace("\n", "\\n") + "\""

  /** In Stücken: Eine einzige Methode mit allen Einträgen würde der Compiler nur mühsam übersetzen. */
  private fun table(texts: Map<String, Any>) {
    val f = File(code.get().asFile.apply { deleteRecursively() }, "at/ittrail/werkbank/text/TextTable.kt").apply { parentFile.mkdirs() }
    val parts = texts.entries.chunked(120)
    f.writeText(buildString {
      append("package at.ittrail.werkbank.text\n\nimport at.ittrail.werkbank.R\n\n/** Erzeugt aus den Textdateien, siehe buildSrc/Texts.kt. Mehrzahl steht mit negativem Vorzeichen. */\ninternal object TextTable {\n")
      append("  val ids: Map<String, Int> = HashMap<String, Int>(${texts.size * 2}).apply { ${parts.indices.joinToString("; ") { "p$it(this)" }} }\n")
      parts.forEachIndexed { i, l ->
        append("  private fun p$i(m: HashMap<String, Int>) {\n")
        for ((k, v) in l) append("    m[\"$k\"] = ${if (v is Map<*, *>) "-R.plurals." else "R.string."}${id(k)}\n")
        append("  }\n")
      }
      append("}\n")
    })
  }
}
