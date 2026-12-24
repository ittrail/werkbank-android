/**
 * Schickt die Ströme aus stroeme.mjs durch xterm.js, so eingestellt wie am Desktop, und schreibt auf, was danach in jeder Zelle steht.
 *   node xterm.mjs ../src/test/resources/stroeme            die festen Ströme, eingecheckt
 *   node xterm.mjs <Ordner> 1000 500                        500 zufällige Ströme ab Saat 1000, für lange Läufe
 *   node xterm.mjs <Ordner> 1000 1 jeder                    einer davon mit einem Bild nach jedem Schritt, zum Einkreisen
 */
import { mkdirSync, writeFileSync } from 'node:fs';
import { join } from 'node:path';
import { gzipSync } from 'node:zlib';
import headless from '@xterm/headless';
import unicode from '@xterm/addon-unicode11';
import { fuzz, LOOK, random, streams } from './stroeme.mjs';

const [dir, first, count, every] = process.argv.slice(2);
mkdirSync(dir, { recursive: true });

function run(steps, scrollback, conpty) {
  const term = new headless.Terminal({ allowProposedApi: true, cols: 80, rows: 24, scrollback, cursorBlink: true, logLevel: 'off', ...(conpty ? { windowsPty: { backend: 'conpty', buildNumber: 26200 } } : {}) });
  term.loadAddon(new unicode.Unicode11Addon());
  term.unicode.activeVersion = '11';
  repair(term);
  // xterm.js vergisst einen Verweis, sobald die Zeile verschwindet, in der er begann, auch wenn er in anderen Zeilen weitergeht
  const links = new Map(), service = term._core._oscLinkService, register = service.registerLink;
  service.registerLink = function (data) { const id = register.call(this, data); links.set(id, data.uri); return id; };
  const replies = [], titles = [];
  term.onData((d) => replies.push(d));
  term.onTitleChange((t) => { if (titles.at(-1) !== t) titles.push(t); });
  let text = '';
  for (const s of [...steps, LOOK]) {
    if (s === LOOK) text += dump({ term, replies, titles, links });
    else if (Array.isArray(s)) term.resize(s[0], s[1]);
    else term._core.writeSync(Buffer.from(s, 'utf8'));
  }
  return text;
}

/**
 * Drei Fehler in xterm.js 6.0, die der Emulator nicht nachmacht. Sie werden hier behoben, damit alles andere vergleichbar bleibt:
 * 1. Beim Umbrechen kopiert eine Zeile auch verbundene Zeichen (Emoji mit Beizeichen) hinter dem kopierten Stück mit und überschreibt
 *    damit fremde Zellen: Aus 👷‍♀️ wird ✳️♀️.
 * 2. `CSI 1 J` hebt den Umbruch der Folgezeile auf, vergisst aber den Verlauf darüber und trifft eine Zeile weit oben.
 * 3. Wird das Fenster niedriger, während die alternative Ansicht leer ist, behält sie die alte Höhe als Grenze und sammelt danach Verlauf.
 */
function repair(term) {
  const line = Object.getPrototypeOf(term._core._bufferService.buffer.lines.get(0));
  line.copyCellsFrom = function (src, srcCol, destCol, length, reverse) {
    for (let n = 0; n < length; n++) {
      const c = reverse ? length - 1 - n : n, from = (srcCol + c) * 3, to = (destCol + c) * 3;
      for (let i = 0; i < 3; i++) this._data[to + i] = src._data[from + i];
      if (src._data[from + 2] & 0x10000000) this._extendedAttrs[destCol + c] = src._extendedAttrs[srcCol + c];
      if (src._data[from] & 0x200000) this._combined[destCol + c] = src._combined[srcCol + c];
    }
  };
  const buffer = Object.getPrototypeOf(term._core._bufferService.buffer), resize = buffer.resize;
  if (!buffer.repaired) {
    buffer.repaired = true;
    buffer.resize = function (cols, rows) { resize.call(this, cols, rows); if (!this.lines.length) this.lines.maxLength = this._getCorrectBufferLength(rows); };
  }
  const input = term._core._inputHandler, erase = Object.getPrototypeOf(input).eraseInDisplay;
  input.eraseInDisplay = function (params, keep) {
    const b = this._activeBuffer;
    if (params.params[0] !== 1 || b.x + 1 < term.cols) return erase.call(this, params, keep);
    const y = Math.min(b.y, term.rows - 1), wrong = b.lines.get(y + 1), was = wrong?.isWrapped;
    if (!wrong) b.lines.get = function (i) { return Object.getPrototypeOf(this).get.call(this, i) ?? {}; };
    try { erase.call(this, params, keep); } finally { delete b.lines.get; }
    if (wrong) wrong.isWrapped = was;
    if (y + 1 < term.rows) b.lines.get(b.ybase + y + 1).isWrapped = false;
    for (let i = 0; i < y; i++) b.lines.get(b.ybase + i).isWrapped = false;
    b.lines.get(b.ybase + y).isWrapped = false;
    return true;
  };
}

/** So viel Text einer Zelle wird verglichen: Endlos gestapelte Beizeichen begrenzt der Emulator, xterm.js nicht */
const STACKED = 60;
const hex = (n) => (n >>> 0).toString(16);
/** Beide Ansichten, erst die sichtbare. Eine Zeile je Pufferzeile: Umbruch, dann Läufe gleicher Merkmale */
function dump(run) {
  const { active, normal, alt } = run.term._core._bufferService.buffers;
  return dumpBuffer(run, active) + dumpBuffer(run, active === normal ? alt : normal);
}
function dumpBuffer({ term, replies, titles, links }, b) {
  const out = [];
  out.push(`groesse ${term.cols} ${term.rows}`, `marke ${b.x} ${b.y}`, `verlauf ${b.ybase} von ${b.lines.length}`, `antworten ${JSON.stringify(replies.join(''))}`, `titel ${JSON.stringify(titles.at(-1) ?? '')}`);
  for (let i = 0; i < b.lines.length; i++) {
    const l = b.lines.get(i);
    let s = l.isWrapped ? '>' : '|', last = '';
    for (let x = 0; x < term.cols; x++) {
      // Das Merkmal „hat Zusätze“ allein sagt nichts, verglichen werden die Zusätze selbst
      const bg = l.getBg(x), e = bg & 0x10000000 ? l._extendedAttrs[x] : undefined;
      const u = e ? (e._ext >> 26) & 7 : 0, colour = e && (e._ext & 0x3ffffff) !== 0x3ffffff ? e._ext & 0x3ffffff : 0, link = e?.urlId ? links.get(e.urlId) ?? '?' : '';
      const attr = `${hex(l.getFg(x))},${hex(bg & ~0x10000000)}${u ? `,${u}:${hex(colour)}` : ''}${link ? ',' + link : ''}`;
      if (attr !== last) { s += `{${attr}}`; last = attr; }
      const w = l.getWidth(x);
      s += w === 0 && !l.hasContent(x) ? '' : (l.getString(x).slice(0, STACKED) || '·') + (w === 1 ? '' : `^${w}`);
    }
    out.push(s.replace(/·+$/, ''));
  }
  return out.join('\n') + '\n';
}

function pack(steps) {
  const parts = [];
  for (const s of steps) {
    const kind = s === LOOK ? 2 : Array.isArray(s) ? 1 : 0;
    const body = kind === 2 ? Buffer.alloc(0) : kind === 1 ? Buffer.alloc(4) : Buffer.from(s, 'utf8');
    if (kind === 1) { body.writeUInt16BE(s[0], 0); body.writeUInt16BE(s[1], 2); }
    const head = Buffer.alloc(5);
    head.writeUInt8(kind, 0); head.writeUInt32BE(body.length, 1);
    parts.push(head, body);
  }
  return Buffer.concat(parts);
}

const steps = (seed) => { const all = fuzz(seed, 100 + random(seed).int(600)); return every ? all.filter((s) => s !== LOOK).flatMap((s) => [s, LOOK]) : all; };
const jobs = first ? Array.from({ length: Number(count) }, (_, i) => [`zufall${Number(first) + i}`, steps(Number(first) + i)]) : Object.entries(streams);
let failed = 0;
for (const [name, steps] of jobs) for (const conpty of first ? [Number(name.slice(6)) % 2 === 0] : [true, false]) {
  const file = join(dir, `${name}-${conpty ? 'windows' : 'unix'}`);
  try {
    const text = run(steps, 1000, conpty);
    writeFileSync(file + '.strom.gz', gzipSync(pack(steps)));
    writeFileSync(file + '.soll.gz', gzipSync(text));
  } catch (e) { failed++; console.error(`${name}: xterm.js selbst scheitert, ausgelassen (${e.message})`); }
}
console.log(`${jobs.length} Ströme, ${failed} ausgelassen`);
