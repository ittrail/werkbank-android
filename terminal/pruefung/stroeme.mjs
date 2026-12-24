/** Erfundene Ausgaben, an denen sich der Emulator messen lässt. Jeder Strom ist eine Liste von Schritten: Text, [Spalten, Zeilen] oder LOOK. */
const E = '\x1b', CSI = E + '[';
/** An dieser Stelle wird das Bild festgehalten, zusätzlich zum Ende */
export const LOOK = null;

/** Zufall mit fester Saat, damit jeder Lauf dasselbe erzeugt */
export function random(seed) {
  let a = seed >>> 0;
  const next = () => { a = (a + 0x6d2b79f5) | 0; let t = Math.imul(a ^ (a >>> 15), 1 | a); t = (t + Math.imul(t ^ (t >>> 7), 61 | t)) ^ t; return ((t ^ (t >>> 14)) >>> 0) / 4294967296; };
  const int = (n) => Math.floor(next() * n);
  return { next, int, pick: (l) => l[int(l.length)] };
}

const rgb = (r, g, b) => `${CSI}38;2;${r};${g};${b}m`;
const dim = `${CSI}2m`, bold = `${CSI}1m`, off = `${CSI}0m`, grey = rgb(153, 153, 153);

/** So zeichnet Claude Code: eine Fußzeile, die bei jedem Bild hochgelöscht und neu geschrieben wird, darüber wächst der Verlauf. */
export function claude(cols, frames, seed = 7) {
  const r = random(seed), out = [];
  const rule = '─'.repeat(cols);
  const footer = (spin, text, input) => `\r\n${rgb(215, 119, 87)}${spin} ${text}… ${grey}(esc to interrupt · ${r.int(90)}s · ↑ ${r.int(9)}.${r.int(9)}k tokens)${off}\r\n\r\n${dim}${rule}${off}\r\n❯ ${input}\r\n${dim}${rule}${off}\r\n  ${rgb(175, 135, 255)}⏵⏵ accept edits on${off}${grey} (shift+tab to cycle)${off}`;
  const lines = 7;
  const up = `${CSI}2K${`${CSI}1A${CSI}2K`.repeat(lines - 1)}${CSI}G`;
  const words = 'Ich prüfe zuerst die Störmeldungen je Stütze und gruppiere sie danach nach Uhrzeit für die Übersicht im Leitstand'.split(' ');
  const say = () => { let s = ''; const n = 5 + r.int(40); for (let i = 0; i < n; i++) s += r.pick(words) + ' '; return s; };
  const blocks = [
    () => `${rgb(78, 186, 101)}⏺${off} ${say()}`,
    () => `${rgb(78, 186, 101)}⏺${off} ${bold}Read${off}(${E}]8;id=a${r.int(99)};file:///C:/Projects/seilbahn/server/alarm/store.ts${E}\\server/alarm/store.ts${E}]8;;${E}\\)\r\n  ⎿  ${bold}${r.int(400)}${off} Zeilen gelesen ${grey}(ctrl+o to expand)${off}`,
    () => { let s = `${rgb(78, 186, 101)}⏺${off} ${bold}Update${off}(server/alarm/group.ts)\r\n  ⎿  12 Zeilen dazu, 4 entfernt`; for (let i = 0; i < 4 + r.int(8); i++) s += `\r\n     ${grey}${String(i + 12).padStart(4)}${off} ${CSI}48;2;${i % 3 ? '34;92;43' : '122;41;54'}m${i % 3 ? '+' : '-'}  ${rgb(248, 248, 242)}const row${i} = rows.get(tower${i})${' '.repeat(r.int(12))};${CSI}K${off}`; return s; },
    () => `┌${'─'.repeat(12)}┬${'─'.repeat(20)}┐\r\n│ Stütze     │ Störung            │\r\n├${'─'.repeat(12)}┼${'─'.repeat(20)}┤\r\n│ 4          │ Wind über 60 km/h  │\r\n└${'─'.repeat(12)}┴${'─'.repeat(20)}┘`,
    () => `${dim}✻ Thinking…${off}\r\n${CSI}3m${grey}  ${say()}${off}`,
    () => ` ☐ Anzeige prüfen\r\n ☒ ${CSI}9mTest schreiben${CSI}29m\r\n ✔ fertig ✅ 🚠 👷‍♀️ 日本語 테스트`,
  ];
  out.push(`${CSI}?25l${CSI}?2004h${CSI}?1004h${E}]0;✳ Störmeldungen${E}\\`);
  out.push(footer('✳', 'Denke nach', ''));
  let input = '';
  for (let i = 0; i < frames; i++) {
    const add = r.next() < 0.12 ? r.pick(blocks)() + '\r\n' : '';
    if (r.next() < 0.2) input = input.length > 30 ? '' : input + r.pick(['a', 'ö', 'ß', ' ', 'x', '日']);
    out.push(`${CSI}?2026h${up}${add}${footer(r.pick(['·', '✢', '✳', '✶', '✻', '✽']), r.pick(['Denke nach', 'Prüfe', 'Rechne']), input)}${CSI}?2026l`);
    if (i % 25 === 0) out.push(`${E}]0;${i % 2 ? '◐' : '◑'} Störmeldungen${E}\\`);
  }
  return out;
}

/** Dasselbe, während jemand das Handy dreht und die Tastatur auf- und zugeht */
function rotating() {
  const out = [];
  let i = 0;
  for (const [c, n] of [[80, 30], [44, 20], [44, 14], [96, 18], [52, 40], [120, 33], [38, 24], [80, 24]]) { out.push([c, n], LOOK, ...claude(c, 25, 100 + i++), LOOK); }
  return out;
}

/** Fensterprogramm im alternativen Schirm: Rollbereich, Einfügen und Löschen, Maus */
function fullscreen() {
  const r = random(3), out = [`Prompt $ less datei\r\n`, `${CSI}?1049h${CSI}22;0;0t${CSI}?1h${E}=${CSI}?1002h${CSI}?1006h${CSI}H${CSI}2J`];
  for (let y = 1; y < 24; y++) out.push(`${CSI}${y};1H${y % 2 ? CSI + '7m' : ''}Zeile ${y} ${'·'.repeat(r.int(60))}${off}`);
  out.push(`${CSI}2;20r`, LOOK);
  for (let i = 0; i < 40; i++) out.push(r.pick([`${CSI}20;1H\nunten ${i}`, `${CSI}2;1H${E}Moben ${i}`, `${CSI}${2 + r.int(18)};1H${CSI}${1 + r.int(4)}L`, `${CSI}${2 + r.int(18)};1H${CSI}${1 + r.int(4)}M`, `${CSI}${1 + r.int(5)}S`, `${CSI}${1 + r.int(5)}T`, `${CSI}5;${1 + r.int(70)}H${CSI}${1 + r.int(9)}@ein`, `${CSI}6;${1 + r.int(70)}H${CSI}${1 + r.int(9)}P`, `${CSI}7;${1 + r.int(70)}H${CSI}44m${CSI}${1 + r.int(20)}X${off}`]));
  out.push(LOOK, [60, 20], `${CSI}r${CSI}Hneu gezeichnet${CSI}K`, LOOK, [80, 24], LOOK);
  out.push(`${CSI}?1002l${CSI}?1006l${CSI}?1l${E}>${CSI}?1049l`, 'wieder da\r\n');
  return out;
}

/** Nach vttest: Marke, Ränder, Tabulatoren, Zeichensätze, Einfügen, Löschen, Berichte */
function vttest() {
  const out = [];
  // Schreibmarke: Rahmen aus * und +, innen ein Feld aus E, das übrig bleiben muss
  out.push(`${E}#8`);
  for (let i = 1; i <= 24; i++) out.push(`${CSI}${i};1H*${CSI}${i};80H*`);
  out.push(`${CSI}1;1H${'*'.repeat(80)}${CSI}24;1H${'*'.repeat(80)}`, `${CSI}2;2H${E}D`, `${CSI}10;60H${CSI}0J${CSI}15;5H${CSI}1J`, `${CSI}8;70H${CSI}K${CSI}9;10H${CSI}1K${CSI}10;10H${CSI}2K`, LOOK);
  // Umbruch am rechten Rand, Rückschritt darüber hinweg, Steuerzeichen mitten in der Folge
  out.push(`${CSI}2J${CSI}H${CSI}?7h${'='.repeat(85)}\b\b*`, `${CSI}5;79Habc\r\n`, `${CSI}?7l${CSI}7;75H1234567890${CSI}?7h`, `${CSI}?45h${CSI}9;1Hx\b\b\b${CSI}?45l`);
  out.push(`${CSI}2\b;5HA`, `${CSI}10\r;5HB`, `${CSI}1\x0b1;5HC`);
  // Tabulatoren
  out.push(`${CSI}12;1H${CSI}3g`); for (let i = 1; i <= 75; i += 3) out.push(`${CSI}3C${E}H`);
  out.push(`\r`); for (let i = 0; i < 26; i++) out.push(`\t${i % 10}`);
  out.push(`\r${CSI}4I*${CSI}2Z#${CSI}g`);
  // Zeichensätze
  out.push(`${CSI}14;1H${E}(0lqqqwqqqk${E}(B lqk ${E})0\x0ex\x0f x ${E}(A#${E}(K[\\]{|}~${E}(B`);
  // Einfügen und Ersetzen, wiederholen, geschützt löschen
  out.push(`${CSI}16;1Habcdef${CSI}16;3H${CSI}4hXY日${CSI}4l!`, `${CSI}17;1H=${CSI}20b 日${CSI}3b`, `${CSI}18;1H${CSI}1"qfest${CSI}0"q lose${CSI}?2K`, `${CSI}19;1Hbreit日本語${CSI}19;7Hx${CSI}19;10H${CSI}P`);
  // Ränder mit Ursprung
  out.push(`${CSI}5;10r${CSI}?6h${CSI}1;1Hoben${CSI}99;1Hunten\n\nneu${CSI}?6l${CSI}r`, `${CSI}3;3H${E}7${CSI}31;1m${CSI}20;20Hrot${E}8zurück${off}`);
  // Berichte
  out.push(`${CSI}c${CSI}>c${CSI}5n${CSI}6n${CSI}?6n${CSI}?7$p${CSI}4$p${CSI}?2026$p${CSI}?1049$p${CSI}?4711$p${E}P$qr${E}\\${E}P$qm${E}\\${E}P$qz${E}\\`);
  out.push(`${CSI}22;1H${CSI}4:3;58;2;1;2;3mwellig${CSI}4:0m${CSI}21mdoppelt${off}${CSI}38:2::10:20:30;48:5:200mFarben${CSI}38:5:3;49m${CSI}53mstrich${off}`);
  out.push(LOOK, `${CSI}!p`, `${CSI}23;1Hnach dem Rücksetzen`);
  return out;
}

/** Zeichen aller Breiten an jeder Stelle des Zeilenendes, dazu Verbundenes und Kaputtes */
function widths() {
  const r = random(11), out = [];
  const items = ['a', 'ä', '日', '한', '🚠', '👷‍♀️', '❤️', '✳', '✳️', '⏺', '⎿', '◐', '◑', '⏵', '⏸', '…', '─', '█', 'e\u0301', '\u0301', '\u200d', '\u200b', '🇦🇹', '⚡', '✅', '☑', '★', '�', '\ufeff', '½', '　', '\u00ad'];
  for (let i = 0; i < 60; i++) { let s = ''; for (let k = 0; k < 10 + r.int(60); k++) s += r.pick(items); out.push(s + (r.int(3) ? '\r\n' : '')); if (i % 12 === 5) out.push(LOOK, [20 + r.int(40), 12 + r.int(10)], LOOK); }
  return out;
}

/** Langer Verlauf, der oben hinausläuft, dann mehrmals die Größe wechseln */
function history() {
  const r = random(5), out = [];
  for (let i = 0; i < 1300; i++) out.push(`${i} ${CSI}3${r.int(8)}m${'wort '.repeat(r.int(40))}${r.int(5) ? '' : '日本'.repeat(r.int(30))}${off}\r\n`);
  for (const s of [[50, 20], [120, 20], [33, 35], [80, 12], [81, 24], [79, 24], [80, 24]]) out.push(s, LOOK, 'x'.repeat(r.int(200)) + '\r\n');
  return out;
}

/**
 * Zufällige Folgen, gültige und unsinnige, mit Größenwechseln dazwischen. Drei Ecken bleiben draußen, weil xterm.js dort Zeilen
 * verwechselt oder verliert: ein Schirm mit einer einzigen Zeile, einer mit zwei Spalten und das Prüfmuster `ESC # 8` bei verschobenem Ursprung.
 */
export function fuzz(seed, steps = 400) {
  const r = random(seed), out = [];
  const num = () => r.pick(['', '0', '1', '2', '3', '5', '8', '20', '79', '80', '81', '200']);
  const glyph = () => r.pick(['a', 'b', ' ', '─', '日', '🚠', 'e\u0301', '\u0301', 'ü', '⏺', '\u200d']);
  const text = () => { let s = ''; for (let i = r.int(r.pick([4, 30, 120])); i >= 0; i--) s += glyph(); return s; };
  const sgr = () => `${CSI}${r.pick(['0', '1', '2', '3', '4', '7', '9', '22', '24', '27', '31', '42', '95', '103', '39', '49', '38;5;' + r.int(256), '48;2;' + r.int(256) + ';9;8', '4:3', '21', '53', '58;5;9', '38;5', '48;2;1', '1;31;44'])}m`;
  for (let i = 0; i < steps; i++) {
    const k = r.int(20);
    if (i % 40 === 39) out.push(LOOK);
    if (k < 8) out.push(text());
    else if (k < 10) out.push(sgr());
    else if (k < 12) out.push(r.pick(['\r\n', '\n', '\r', '\b', '\t', '\r\n\r\n']));
    else if (k < 16) out.push(`${CSI}${num()}${r.pick(['A', 'B', 'C', 'D', 'E', 'F', 'G', 'I', 'Z', 'J', 'K', 'L', 'M', 'P', '@', 'X', 'S', 'T', 'd', 'e', 'a', '`', 'b', 'g', ' @', ' A', "'}", "'~"])}`);
    else if (k < 17) out.push(`${CSI}${num()};${num()}${r.pick(['H', 'f', 'r'])}`);
    else if (k < 18) out.push(r.pick([`${E}7`, `${E}8`, `${E}D`, `${E}M`, `${E}E`, `${E}H`, `${CSI}s`, `${CSI}u`, `${CSI}?6h`, `${CSI}?6l`, `${CSI}?7l`, `${CSI}?7h`, `${CSI}4h`, `${CSI}4l`, `${CSI}?45h`, `${CSI}?45l`, `${CSI}!p`, `${E}(0`, `${E}(B`, `${CSI}1"q`, `${CSI}0"q`, `${CSI}?J`, `${CSI}?1K`, `${CSI}?6l${E}#8`]));
    else if (k < 19) out.push(r.pick([`${CSI}?1049h`, `${CSI}?1049l`, `${CSI}?47h`, `${CSI}?47l`, `${E}]8;;https://x.example/${r.int(9)}${E}\\`, `${E}]8;;${E}\\`, `${E}]0;Titel${r.int(9)}\x07`, `${E}P$qr${E}\\`, `${E}_apc${E}\\`, `${CSI}?${num()}$p`, `${CSI}6n`, '\x18', '\x9b5C', `${CSI}5:3:1;2<x`, `${E}c`]));
    else if (r.int(3) === 0) out.push([r.pick([3, 5, 20, 38, 44, 79, 80, 81, 120]), r.pick([2, 3, 5, 12, 24, 40])]);
  }
  return out;
}

export const streams = { claude: claude(80, 400), drehen: rotating(), vollbild: fullscreen(), vttest: vttest(), breiten: widths(), verlauf: history(), zufall1: fuzz(1), zufall2: fuzz(2), zufall3: fuzz(3) };
