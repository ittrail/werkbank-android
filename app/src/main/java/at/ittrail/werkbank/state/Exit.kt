package at.ittrail.werkbank.state

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * Der Weg aus einer HTML-Datei oder Web-App hinaus. Solche Seiten schreibt jemand anderes, darum fragt Werkbank vor jeder fremden Adresse nach und zeigt sie ganz.
 * Gleiche Regeln wie auf dem iPhone: nur http und https, nur nach einem Tippen, jedes Tippen erlaubt eine Frage, nie zwei zugleich. Was sonst kommt, fällt weg und wird nicht gereiht.
 */
class Exit(private val clock: () -> Long) {
  private var tap = NEVER
  private var spoken = false
  /** Wonach gerade gefragt wird */
  var asking by mutableStateOf<String?>(null); private set

  /** Der Mensch hat in die Seite getippt, geklickt oder dort die Eingabetaste gedrückt. spoken: Eine Bedienungshilfe hat es für ihn getan */
  fun tapped(spoken: Boolean = false) { tap = clock(); this.spoken = spoken }

  /** Geht dieser Schritt auf ein Tippen zurück? Jedes zählt einmal. gesture ist die Antwort der Webansicht darauf; das Aktivieren durch TalkBack rechnet sie nicht dazu, darum gilt sie dann nicht. */
  fun wanted(gesture: Boolean): Boolean { val ok = (gesture || spoken) && clock() - tap <= FRESH; if (ok) tap = NEVER; return ok }

  fun ask(url: String, gesture: Boolean) { if (asking == null && url.length <= LONGEST && WEB.containsMatchIn(url) && wanted(gesture)) asking = url }
  fun done() { asking = null }

  private companion object {
    const val NEVER = Long.MIN_VALUE / 2
    const val FRESH = 2_000L
    /** Länger ist keine Adresse, die jemand prüfen könnte */
    const val LONGEST = 8_000
    val WEB = Regex("^https?://[^/]", RegexOption.IGNORE_CASE)
  }
}
