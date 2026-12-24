package at.ittrail.werkbank

import at.ittrail.werkbank.ui.parts.folds
import at.ittrail.werkbank.ui.parts.glued
import at.ittrail.werkbank.ui.parts.roomy
import org.junit.Assert.assertEquals
import org.junit.Test

/** Wo Text bei großer Schrift umbrechen darf (|) und wo nicht (~) */
class LaidTest {
  private fun seen(s: String) = s.replace('\u200B', '|').replace('\u00A0', '~').replace("\u2060", "")

  @Test fun pathsBreakAfterTheirSeparators() {
    assertEquals("C:\\|Projects\\|seilbahn-|leitstand", seen(folds("C:\\Projects\\seilbahn-leitstand")))
    assertEquals("https://|leitstand-|muster.|example.|org/", seen(folds("https://leitstand-muster.example.org/")))
    assertEquals("/|srv/|fuhrpark", seen(folds("/srv/fuhrpark")))
  }
  @Test fun unitsStayWithTheirNumber() {
    assertEquals("von Claude, 402~KB, 23~min", seen(roomy("von Claude, 402 KB, 23 min")))
    assertEquals("Name und Farbe~…", seen(roomy("Name und Farbe …")))
    assertEquals("9 Uhr, 3 bis 4", seen(roomy("9 Uhr, 3 bis 4")))
    assertEquals("Di., 22.~Dez., 04:15", seen(roomy("Di., 22. Dez., 04:15")))
    assertEquals("Timer (/\u2060loop)", roomy("Timer (/loop)")); assertEquals("in km/\u2060h und m/\u2060s", glued("in km/h und m/s")); assertEquals("https://example.org/a/preise", glued("https://example.org/a/preise"))
  }
  @Test fun longWordsWithJointsMayBreak() {
    assertEquals("android_|system_|properties", seen(roomy("android_system_properties")))
    assertEquals("Strg+|Umschalt+|Leertaste", seen(roomy("Strg+Umschalt+Leertaste")))
    assertEquals("RS-485, 19200 Baud", seen(roomy("RS-485, 19200 Baud")))
  }
  /** Was schon Bruchstellen hat, bekommt keine zweiten */
  @Test fun foldedStaysAsItIs() { val once = folds("C:\\Projects\\laden"); assertEquals(once, roomy(once)) }
}
