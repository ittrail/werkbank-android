package at.ittrail.werkbank

import androidx.compose.runtime.saveable.SaverScope
import at.ittrail.werkbank.state.Nav
import at.ittrail.werkbank.state.Place
import at.ittrail.werkbank.state.Sheet
import at.ittrail.werkbank.state.Spot
import org.junit.Assert.assertEquals
import org.junit.Test

/** Was wo offen ist. Zwei Hälften teilen sich nie eine Ansicht, und was in einer geöffnet wird, bleibt in ihr. */
class NavTest {
  private val a = Place.OfSession("a"); private val b = Place.OfSession("b"); private val c = Place.OfSession("c")
  private fun Nav.all() = panes.map { p -> p.stack.map { it.place } }

  @Test fun daneben_stellt_nie_dasselbe_zweimal_hin() {
    val n = Nav(); n.open(a); n.open(a, side = true)
    assertEquals(listOf(listOf(Place.Board), listOf(a)), n.all()); assertEquals(1, n.active)
    n.open(a, side = true); assertEquals(listOf(listOf(Place.Board), listOf(a)), n.all())
    n.active = 0; n.open(a); assertEquals(1, n.active); assertEquals(listOf(listOf(Place.Board), listOf(a)), n.all())
  }
  @Test fun beim_zurueckgehen_kommt_nichts_doppelt_zum_vorschein() {
    val n = Nav(); n.open(a); n.open(b); n.open(c, side = true); n.open(a)
    assertEquals(listOf(listOf(Place.Board, b), listOf(c, a)), n.all())
    n.active = 0; n.back(); assertEquals(listOf(listOf(Place.Board), listOf(c, a)), n.all())
  }
  @Test fun daneben_ruecken_laesst_die_tafel_stehen() { val n = Nav(); n.beside(); assertEquals(1, n.panes.size); n.open(a); n.beside(); assertEquals(listOf(listOf(Place.Board), listOf(a)), n.all()) }
  /** Daran hängt, was in jeder Hälfte aufgeschlagen war. Hießen sie nach dem Ende durch das System anders, stünde dort wieder der Verlauf statt des Terminals. */
  @Test fun nach_dem_neustart_heissen_die_haelften_wie_vorher() {
    val n = Nav(); n.open(a); n.open(b, side = true); val m = checkNotNull(Nav.Keep.restore(checkNotNull(with(Nav.Keep) { SaverScope { true }.save(n) })))
    assertEquals(n.all(), m.all()); assertEquals(n.panes.map { it.id }, m.panes.map { it.id }); assertEquals(1, m.active)
    m.closePane(1); m.open(c, side = true); assertEquals(false, m.panes[1].id in n.panes.map { it.id })
  }
  /** Ein Treffer schlägt eine Sitzung an seiner Stelle auf. Wer sie sonst irgendwo antippt, will ihr Ende. */
  @Test fun treffer_fuehrt_an_die_stelle_und_sonst_nichts() {
    val n = Nav(); val x = Spot(7, 70, "Mast"); n.open(a, spot = x); val first = checkNotNull(n.spots["a"]); assertEquals(x, first.copy(n = x.n)); n.open(a, spot = x); assertEquals(false, n.spots["a"] == first)
    n.open(b); val m = checkNotNull(Nav.Keep.restore(checkNotNull(with(Nav.Keep) { SaverScope { true }.save(n) }))); assertEquals(n.spots.toMap(), m.spots.toMap()); n.back(); assertEquals(a, n.top); assertEquals(7L, n.spots["a"]?.before)
    n.open(a); assertEquals(emptyMap<String, Spot>(), n.spots.toMap())
  }
  @Test fun aus_einer_haelfte_geoeffnet_bleibt_in_ihr() {
    val n = Nav(); n.open(a); n.open(b, side = true); assertEquals(1, n.active)
    n.at(n.panes[0]).open(c); assertEquals(0, n.active); assertEquals(listOf(listOf(Place.Board, a, c), listOf(b)), n.all())
    n.at(n.panes[1]).sheet = Sheet.Keys; assertEquals(1, n.active); assertEquals(Sheet.Keys, n.sheet)
    n.at(n.panes[0]).back(); assertEquals(listOf(listOf(Place.Board, a), listOf(b)), n.all())
  }
}
