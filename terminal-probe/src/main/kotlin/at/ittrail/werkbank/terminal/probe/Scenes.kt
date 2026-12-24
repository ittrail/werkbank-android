package at.ittrail.werkbank.terminal.probe

import at.ittrail.werkbank.terminal.TerminalState

/** Erfundene Ausgaben zum Ansehen */
object Scenes {
  private const val E = "\u001b"
  private const val OFF = "$E[0m"
  private const val BOLD = "$E[1m"
  private const val DIM = "$E[2m"
  private fun rgb(r: Int, g: Int, b: Int) = "$E[38;2;$r;$g;${b}m"
  private val grey = rgb(153, 153, 153)
  private val orange = rgb(215, 119, 87)
  private val green = rgb(78, 186, 101)
  private val violet = rgb(175, 135, 255)

  fun play(name: String, to: TerminalState) = to.data(
    when (name) {
      "claude" -> claude()
      "frage" -> claude() + question()
      "zeichen" -> glyphs()
      "farben" -> colours()
      "lang" -> long()
      "leer" -> "PS C:\\Projects\\seilbahn> "
      "vollbild" -> fullscreen()
      else -> ""
    }.encodeToByteArray(),
  )

  private fun claude(): String = buildString {
    append("$orange ▐▛███▜▌$OFF   ${BOLD}Claude Code$OFF v9.9\r\n$orange▝▜█████▛▘$OFF  Beispiel · Demo\r\n$orange  ▘▘ ▝▝$OFF    C:\\Projects\\seilbahn\r\n\r\n")
    append("$E[48;2;55;55;55m$grey❯ $OFF$E[48;2;55;55;55mGruppiere die Störmeldungen im Leitstand nach Stütze. $OFF\r\n\r\n")
    append("$green⏺$OFF Ich sehe mir zuerst an, wie die Meldungen heute sortiert sind.\r\n\r\n")
    append("$green⏺$OFF ${BOLD}Read$OFF($E]8;;file:///C:/Projects/seilbahn/server/alarm/store.ts$E\\server/alarm/store.ts$E]8;;$E\\)\r\n  ⎿  ${BOLD}214$OFF Zeilen gelesen $grey(ctrl+o to expand)$OFF\r\n\r\n")
    append("$green⏺$OFF ${BOLD}Update$OFF(server/alarm/group.ts)\r\n  ⎿  Added ${BOLD}3$OFF lines, removed ${BOLD}1$OFF line\r\n")
    append("      ${grey}41$OFF  export function group(rows: Alarm[]) {\r\n")
    append("      ${grey}42$OFF $E[48;2;122;41;54m-   return rows.sort(byTime);$OFF\r\n")
    append("      ${grey}42$OFF $E[48;2;34;92;43m+   const towers = new Map<number, Alarm[]>();$OFF\r\n")
    append("      ${grey}43$OFF $E[48;2;34;92;43m+   for (const r of rows) push(towers, r.tower, r);$OFF\r\n")
    append("      ${grey}44$OFF $E[48;2;34;92;43m+   return [...towers].map(([t, l]) => ({ t, l }));$OFF\r\n\r\n")
    append("$green⏺$OFF ${BOLD}Bash$OFF(npx vitest run test/alarm)\r\n  ⎿   ✓ test/alarm/group.test.ts $DIM(12 tests)$OFF 38ms\r\n     ${green}Tests  12 passed$OFF $grey(12)$OFF\r\n\r\n")
    append("$green⏺$OFF Die Tests laufen. Mehr dazu: https://example.com/leitstand/doku\r\n\r\n")
    append("  ┌────────┬─────────────────────┐\r\n  │ Stütze │ Störung             │\r\n  ├────────┼─────────────────────┤\r\n  │ 4      │ Wind über 60 km/h   │\r\n  │ 7      │ Seillage prüfen     │\r\n  └────────┴─────────────────────┘\r\n\r\n")
    append("$orange✻ Denke nach…$OFF $grey(12s · ↑ 1.4k tokens · esc to interrupt)$OFF\r\n\r\n")
    append(prompt())
  }
  private fun prompt() = "$DIM${"─".repeat(48)}$OFF\r\n❯ $E[7m $E[27m\r\n$DIM${"─".repeat(48)}$OFF\r\n  $violet⏵⏵ accept edits on$OFF $grey(shift+tab to cycle)$OFF$E[?25l$E[?2004h"
  private fun question(): String = "$E[2K$E[1A$E[2K$E[1A$E[2K$E[1A$E[2K$E[1A$E[2K$E[1A$E[2K$E[G" + buildString {
    val blue = rgb(177, 185, 249)
    append("$blue${"─".repeat(48)}$OFF\r\n $blue${BOLD}Bash command$OFF\r\n\r\n   git push origin leitstand\r\n   ${grey}Änderungen veröffentlichen$OFF\r\n\r\n Do you want to proceed?\r\n $blue❯ 1. Yes$OFF\r\n   2. Yes, and don't ask again for git push\r\n   3. No, and tell Claude what to do differently\r\n\r\n ${grey}Esc to cancel · Tab to amend$OFF")
  }

  /** Alles, was gern schiefgeht: Breiten, Kästchen, Blöcke, Zeichen, die Android sonst bunt malt */
  private fun glyphs(): String = buildString {
    append("$E[?25l")
    append("Breite  |12345678901234567890|\r\n")
    append("Claude  |✳✢✶✻✽ ⏺ ⎿ ⏵⏵ ⏸ ◐◓◑◒ |\r\n")
    append("Zeichen |☐☒☑✔✓✗✘❯❮→←↑↓●○★☆…|\r\n")
    append("Bunt    |✅❌⚡🚠🚀👷🎉🇦🇹🇨🇭|\r\n")
    append("Japan   |日本語テスト한글ＡＢ|\r\n")
    append("Akzente |e\u0301a\u0308o\u0302n\u0303 ÄÖÜß ŁŠČ ΑΒΓ Ж|\r\n")
    append("Punkte  |⠋⠙⠹⠸⠼⠴⠦⠧⠇⠏⣿⣀⡇⢸ ⠿⠶⠤⠒|\r\n\r\n")
    append("┌─┬─┐ ╔═╦═╗ ┏━┳━┓ ╭─┬─╮ ╒═╤═╕ ╓─╥─╖\r\n│ │ │ ║ ║ ║ ┃ ┃ ┃ │ │ │ │ │ │ ║ ║ ║\r\n├─┼─┤ ╠═╬═╣ ┣━╋━┫ ├─┼─┤ ╞═╪═╡ ╟─╫─╢\r\n└─┴─┘ ╚═╩═╝ ┗━┻━┛ ╰─┴─╯ ╘═╧═╛ ╙─╨─╜\r\n")
    append("┄┄┄ ┅┅┅ ┈┈┈ ╌╌╌ ╱╲╳ ┝┿┥ ┠╂┨ ╼╾ ╽╿\r\n\r\n")
    append("▁▂▃▄▅▆▇█ ▏▎▍▌▋▊▉█ ░▒▓█ ▀▄▌▐ ▖▗▘▝▙▛▜▟▚▞\r\n████\r\n████  \uE0B0\uE0B1 \uE0B2\uE0B3\r\n\r\n")
    append("${BOLD}fett$OFF $E[3mkursiv$OFF $E[1;3mbeides$OFF ${DIM}blass$OFF $E[7mumgekehrt$OFF $E[9mgestrichen$OFF\r\n")
    append("$E[4mein$OFF $E[21mdoppelt$OFF $E[4:3;58;2;240;128;112mWelle$OFF $E[4:4mPunkte$OFF $E[4:5mStriche$OFF $E[53mdarüber$OFF\r\n")
    append("!= => -> === <= www ffi 0O 1lI")
  }
  private fun colours(): String = buildString {
    append("$E[?25l")
    for (row in listOf(0..7, 8..15)) { for (i in row) append("$E[48;5;${i}m ${"%2d".format(i)} "); append("$OFF\r\n") }
    for (row in listOf(0..7, 8..15)) { for (i in row) append("$E[38;5;${i}m ${"%2d".format(i)} "); append("$OFF\r\n") }
    append("\r\n")
    for (g in 0 until 6) { for (i in 0 until 36) append("$E[48;5;${16 + g * 36 + i}m "); append("$OFF\r\n") }
    for (i in 232..255) append("$E[48;5;${i}m "); append("$OFF\r\n\r\n")
    for (i in 0 until 40) append("$E[48;2;${i * 6};${120 - i * 2};${255 - i * 6}m "); append("$OFF\r\n\r\n")
    append("Mindestkontrast: $E[38;2;40;50;45mdunkel auf dunkel$OFF $E[48;2;230;230;230m$E[38;2;250;250;250mhell auf hell$OFF\r\n")
    append("$E[31mrot $E[1mfett$OFF $E[34mblau $E[1mfett$OFF $E[2;31mblass$OFF $E[7;32m umgekehrt $OFF\r\n")
  }
  private fun long(): String = buildString { for (i in 1..3000) append("$E[3${1 + i % 7}m%5d$OFF Störmeldung an Stütze ${i % 12}: Wind ${20 + i % 60} km/h, Seillage in Ordnung\r\n".format(i)); append("$ ") }
  private fun fullscreen(): String = buildString {
    append("$E[?1049h$E[?25l$E[H")
    append("$E[7m  Leitstand                     F1 Hilfe  $OFF")
    for (i in 2..12) append("$E[$i;3HStütze $i  ${"▮".repeat(i)}")
  }
}
