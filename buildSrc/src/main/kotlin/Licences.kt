import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.artifacts.component.ModuleComponentIdentifier
import org.gradle.api.artifacts.result.ResolvedComponentResult
import org.gradle.api.artifacts.result.ResolvedDependencyResult
import org.gradle.api.provider.SetProperty
import org.gradle.api.tasks.CacheableTask
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputFiles
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction
import java.io.File

/** Die Maven-Gruppen von allem, was in die App kommt */
fun groupsOf(root: ResolvedComponentResult): Set<String> {
  val seen = HashSet<ResolvedComponentResult>(); val todo = ArrayDeque(listOf(root))
  while (todo.isNotEmpty()) { val c = todo.removeFirst(); if (seen.add(c)) c.dependencies.filterIsInstance<ResolvedDependencyResult>().forEach { todo += it.selected } }
  return seen.mapNotNull { (it.id as? ModuleComponentIdentifier)?.group }.toSortedSet()
}

/**
 * Sammelt die Lizenzlisten (`liste.tsv`: Name, Lizenz, Datei) samt Wortlaut aus mehreren Ordnern.
 * Der Bau bricht ab, wenn ein Wortlaut fehlt, ein Lizenztext in keiner Liste steht oder eine Abhängigkeit nicht in `pakete.tsv` zugeordnet ist.
 */
@CacheableTask
abstract class LicencesTask : DefaultTask() {
  @get:InputFiles @get:PathSensitive(PathSensitivity.RELATIVE) abstract val sources: ConfigurableFileCollection
  @get:Input abstract val groups: SetProperty<String>
  @get:OutputDirectory abstract val assets: DirectoryProperty

  @TaskAction fun run() {
    val out = File(assets.get().asFile.apply { deleteRecursively() }, "lizenzen"); val dirs = sources.files.filter { it.isDirectory }
    val lines = dirs.map { File(it, "liste.tsv") }.filter { it.exists() }.flatMap { it.readLines() }.filter { it.isNotBlank() }.distinct().sortedBy { it.lowercase() }
    for (l in lines) {
      val name = l.split('\t').getOrNull(2) ?: throw GradleException("Lizenzliste, Zeile ohne Datei: $l")
      val from = dirs.map { File(it, name) }.firstOrNull { it.exists() } ?: throw GradleException("Wortlaut der Lizenz fehlt: $name")
      from.copyTo(File(out, name), overwrite = true)
    }
    val listed = lines.map { it.split('\t')[2] }.toSet()
    dirs.flatMap { d -> d.listFiles { f -> f.extension == "txt" }.orEmpty().toList() }.find { it.name !in listed }?.let { throw GradleException("Dieser Lizenztext steht in keiner Liste und fehlte auf der Lizenzseite: $it") }
    val names = lines.map { it.substringBefore('\t') }.toSet()
    val known = dirs.map { File(it, "pakete.tsv") }.filter { it.exists() }.flatMap { it.readLines() }.filter { it.isNotBlank() && !it.startsWith("#") }.associate { it.substringBefore('\t') to it.substringAfter('\t') }
    for (g in groups.get()) {
      val name = known.filterKeys { g == it || g.startsWith("$it.") }.maxByOrNull { it.key.length }?.value ?: throw GradleException("$g kommt in die App, fehlt aber auf der Lizenzseite. Trag es in lizenzen/pakete.tsv und liste.tsv ein.")
      if (name != "-" && name !in names) throw GradleException("$g ist „$name“ zugeordnet, das steht in keiner Lizenzliste.")
    }
    File(out, "liste.tsv").writeText(lines.joinToString("\n", postfix = "\n"))
  }
}
