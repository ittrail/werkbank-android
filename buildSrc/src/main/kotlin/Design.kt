import org.gradle.api.DefaultTask
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.tasks.CacheableTask
import org.gradle.api.tasks.InputDirectory
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction
import java.io.File

/** Holt Schriften und Muster aus dem Client-Kern. Android verlangt für Ressourcen eigene Dateinamen, darum eine Kopie beim Bau. */
@CacheableTask
abstract class DesignTask : DefaultTask() {
  @get:InputDirectory @get:PathSensitive(PathSensitivity.RELATIVE) abstract val source: DirectoryProperty
  @get:OutputDirectory abstract val resources: DirectoryProperty

  @TaskAction fun run() {
    val from = source.get().asFile; val res = resources.get().asFile.apply { deleteRecursively() }
    for ((a, b) in FONTS) File(from, "schriften/$a.ttf").copyTo(File(res, "font/$b.ttf"))
    for (x in listOf("hammerschlag", "lochwand")) File(from, "bilder/$x.png").copyTo(File(res, "drawable-nodpi/$x.png"))
  }
  private companion object {
    val FONTS = mapOf("D-DIN" to "ddin", "D-DIN-Bold" to "ddin_bold", "D-DINCondensed-Bold" to "ddin_condensed_bold", "CascadiaMono-Regular" to "cascadia_mono", "CascadiaMono-Bold" to "cascadia_mono_bold")
  }
}
