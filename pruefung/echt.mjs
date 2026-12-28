// Koppelt die fertige App im Emulator mit einer echten Werkbank über einen eigenen Proxy auf dem Mac und bedient sie von außen. Darum geht es auch mit der Release-Ausgabe, an die kein Testprogramm herankommt.
// Aufruf auf dem Mac oder unter Windows in Git Bash (dort mit ANDROID_HOME): node pruefung/echt.mjs debug|release [Ordner für Bilder] [Abschnitt …]. Vorher bauen; ../werkbank-client-kern/target/gegenseite.mjs und ../werkbank-proxy/paket kommen aus `node pruefung/bauen.mjs` im Kern; GEGENSEITE=… nennt eine andere gebaute Gegenstelle.
// Am Tablet: GERAET=tablet davor. Dann läuft statt „kamera“, „inhalt“, „hochladen“, „hintergrund“, „sperre“ und „tls“ der Abschnitt „geteilt“ mit zwei Sitzungen nebeneinander.
// Einladungen gehen über Dateien mit Rechten 0600 auf das Gerät und werden nie ausgegeben. Der Zugangscode ist erfunden.
import { execFileSync, spawn } from 'node:child_process';
import { createHash, randomBytes } from 'node:crypto';
import fs from 'node:fs';
import http from 'node:http';
import net from 'node:net';
import os from 'node:os';
import path from 'node:path';
import readline from 'node:readline';
import { setTimeout as sleep } from 'node:timers/promises';
import { pathToFileURL } from 'node:url';
import zlib from 'node:zlib';

const [kind = 'debug', out = '/tmp/wb-echt', ...only] = process.argv.slice(2), root = path.resolve(import.meta.dirname, '..'), kern = path.resolve(process.env.WERKBANK_KERN ?? path.join(root, '../werkbank-client-kern'));
const app = 'at.ittrail.werkbank', CODE = 'Probe-Code-4711', WIDE = process.env.GERAET === 'tablet', DEV = WIDE ? 'emulator-5582' : 'emulator-5580', ADB = path.join(process.env.ANDROID_HOME ?? '/opt/homebrew/share/android-commandlinetools', 'platform-tools/adb');
const PICTURE = path.join(kern, 'gestaltung/bilder/hammerschlag.png');
const file = (l, n) => [path.join(root, 'texte', l, n), path.join(kern, 'texte', l, n)].find(fs.existsSync), texts = {};
let lang = 'de';
const t = (key, p = {}) => { const [a, b] = key.split('.'); const s = (texts[lang + a] ??= JSON.parse(fs.readFileSync(file(lang, `${a}.json`), 'utf8')))[b]; if (!s) throw new Error(`Text ${key} fehlt`); return s.replace(/\{(\w+)\}/g, (_, k) => p[k] ?? `{${k}}`); };
// Die Zeitgrenze trifft den Emulator, nicht die App: Seine Konsole verschluckt nach Stunden gelegentlich einen Befehl, dann hinge der Lauf für immer
// Unter Windows erreicht adb gelegentlich den eigenen Dienst nicht. Der Befehl lief dann gar nicht, noch einmal ist also unverfänglich.
const adb = (...a) => { for (let i = 0; ; i++) try { return execFileSync(ADB, ['-s', DEV, ...a], { encoding: 'utf8', maxBuffer: 1e8, timeout: 120_000, stdio: ['ignore', 'pipe', 'pipe'] }); } catch (e) { if (i > 4 || !/cannot connect to daemon/.test(e.stderr)) throw e; } };
const sh = (s) => adb('shell', s);
execFileSync('bash', ['pruefung/emu.sh', WIDE ? 'tablet' : 'handy'], { cwd: root, stdio: 'inherit' });
fs.rmSync(out, { recursive: true, force: true }); fs.mkdirSync(out, { recursive: true });
let n = 0, bad = 0;
const ok = (what, good, more = '') => { if (!good) bad++; console.log(`${good ? 'ok    ' : 'FEHLER'} ${what}${more ? `  (${more})` : ''}`); return good; };
/**
 * Kürzel auf einer angesteckten Tastatur, mit den Tastennummern von Linux. Was `input keycombination` schickt, behandelt Gboard anders als das eines Geräts.
 * Die erste Pause wartet uinput erst nach dem ersten Ereignis ab. Darum ist das ein leeres: Sonst bliebe die erste Taste 2,5 s gedrückt, und Android wiederholte sie.
 */
const hardware = (...chords) => {
  const f = path.join(out, 'tasten.json'), wait = (duration) => ({ command: 'delay', duration }), press = (keys, down) => ({ command: 'inject', events: keys.flatMap((k) => [1, k, down, 0, 0, 0]) });
  const todo = [{ command: 'register', name: 'Probe-Tastatur', vid: 6353, pid: 24158, bus: 'usb', configuration: [{ type: 100, data: [1] }, { type: 101, data: Array.from({ length: 119 }, (_, i) => i + 1) }] }, { command: 'inject', events: [0, 0, 0] }, wait(2500), ...chords.flatMap((c) => [press(c, 1), wait(60), press(c.toReversed(), 0), wait(900)])];
  fs.writeFileSync(f, todo.map((x) => JSON.stringify({ id: 1, ...x })).join('\n')); adb('push', f, '/data/local/tmp/wb-tasten'); fs.rmSync(f); sh('uinput /data/local/tmp/wb-tasten; rm /data/local/tmp/wb-tasten');
};
const snap = (name) => fs.writeFileSync(path.join(out, `${String(++n).padStart(2, '0')}-${name}.png`), execFileSync(ADB, ['-s', DEV, 'exec-out', 'screencap', '-p'], { maxBuffer: 1e8 }));

/** Was gerade zu sehen ist: Text, Beschreibung und Mitte */
function seen() {
  let xml = ''; try { sh('rm -f /data/local/tmp/wb.xml; uiautomator dump /data/local/tmp/wb.xml >/dev/null 2>&1'); xml = sh('cat /data/local/tmp/wb.xml'); } catch { return []; }
  const plain = (s) => s.replace(/&quot;/g, '"').replace(/&apos;/g, "'").replace(/&lt;/g, '<').replace(/&gt;/g, '>').replace(/&#(\d+);/g, (_, c) => String.fromCodePoint(+c)).replace(/&amp;/g, '&');
  return [...xml.matchAll(/<node [^>]*?text="([^"]*)"[^>]*?class="([^"]*)"[^>]*?content-desc="([^"]*)"[^>]*?enabled="(\w+)"[^>]*?bounds="\[(-?\d+),(-?\d+)\]\[(-?\d+),(-?\d+)\]"/g)].map((m) => ({ text: plain(m[1]), cls: m[2], desc: plain(m[3]), on: m[4] === 'true', x: (+m[5] + +m[7]) >> 1, y: (+m[6] + +m[8]) >> 1 }));
}
const has = (x, what) => what instanceof RegExp ? what.test(x.text) || what.test(x.desc) : x.text === what || x.desc === what;
async function find(what, seconds = 20) { for (const end = Date.now() + seconds * 1000; ;) { const x = seen().find((v) => has(v, what)); if (x || Date.now() > end) return x; await sleep(300); } }
// Die Antworttasten sind gesperrt, bis die vorige Antwort drüben ist und ihr Bild hier steht, und zählen erst, wenn die Frage 0,6 s dasteht
const key = (x) => /^(Antwort|Answer) /.test(x.desc), free = (x) => x.on || !key(x);
/** Die letzten Tipps. Bricht ein Abschnitt ab, steht dabei, wohin sie gingen. */
const trail = [], step = (what, x) => { trail.push(`${what} → ${x.x},${x.y}`); if (trail.length > 5) trail.shift(); };
async function tap(what, seconds) { let x = await find(what, seconds); if (x && !free(x)) x = await until(() => seen().find((v) => has(v, what) && free(v)), 20); if (!x) { snap('fehlt'); throw new Error(`nicht zu sehen: ${what}`); } if (key(x)) await sleep(1000); step(what, x); sh(`input tap ${x.x} ${x.y}`); await sleep(600); return x; }
// In Stücken: Lange Eingaben am Stück verliert der Emulator zur Hälfte
const type = async (s) => { for (const x of s.match(/.{1,20}/g)) { sh(`input text '${x.replace(/ /g, '%s')}'`); await sleep(250); } await sleep(300); };
const until = async (f, seconds = 20) => { for (const end = Date.now() + seconds * 1000; ;) { const x = await f(); if (x || Date.now() > end) return x; await sleep(300); } };
/** Mitten ins Terminal */
const inside = (x = WIDE ? 1600 : 540) => sh(`input tap ${x} ${WIDE ? 420 : 900}`);
const start = () => sh(`am start -W -n ${app}/.MainActivity >/dev/null`);
const board = async () => { start(); for (let i = 0; i < 7; i++) { const x = seen().find((v) => has(v, t('common.board')) && (WIDE ? v.desc : v.y > 2000)); if (x) { step('Tafel', x); sh(`input tap ${x.x} ${x.y}`); await sleep(500); return; } step('Zurück', { x: 0, y: 0 }); sh('input keyevent BACK'); await sleep(700); start(); } throw new Error('kein Weg zur Tafel'); };

/* Die Gegenseite: Proxy und zwei Werkbänke mit dem echten Hub */
const far = spawn(process.execPath, [process.env.GEGENSEITE ?? path.join(kern, 'target/gegenseite.mjs')], { stdio: ['pipe', 'pipe', 'inherit'] }), waiting = new Map(); let count = 0;
readline.createInterface({ input: far.stdout }).on('line', (l) => { const { n: k, v, e } = JSON.parse(l), w = waiting.get(k); waiting.delete(k); if (e) w?.no(new Error(e.split('\n')[0])); else w?.yes(v); });
const js = (code) => new Promise((yes, no) => { waiting.set(++count, { yes, no }); far.stdin.write(`${JSON.stringify({ n: count, js: code })}\n`); });
const page = http.createServer((q, s) => s.writeHead(200, { 'content-type': 'text/html; charset=utf-8' }).end(`<!doctype html><meta name=viewport content="width=device-width"><title>Probe-Seite</title><h1>Hallo aus der Web-App</h1><p>Pfad ${q.url === '/' ? 'Anfang' : 'zwei'}</p><a href="/zwei">Zur zweiten Seite</a><p><a href="https://example.org/preisliste">Preisliste beim Händler</a>`)).listen(0, '127.0.0.1');
await new Promise((yes) => page.once('listening', yes));
const picture = fs.readFileSync(PICTURE).toString('base64');
const port = await js(`w.r = await w.road('${CODE}'); w.a = await w.pc('Probe-PC', w.r, '${CODE}'); w.b = await w.pc('Büro', w.r, '${CODE}'); w.c = await w.pc('Werkstatt', w.r, '${CODE}'); w.c.set({ projects: [w.project('kran')] });
  const now = Date.now(), live = (status, waitingFor) => ({ pid: 1, status, waitingFor, where: 'hier', startedAt: now - 9e5, statusAt: now - 6e4 });
  w.a.set({ projects: [w.project('laden', { lastActivity: now }), w.project('lager', { lastActivity: now - 9e6 })], sessions: [
    w.session('s1', 'laden', { title: 'Rechnungen als PDF', ptyId: 't1', live: live('waiting', 'permission'), attention: { reason: 'waiting', at: now - 6e4 }, lastActivity: now }),
    w.session('s2', 'laden', { title: 'Kopfzeile aufräumen', lastPrompt: 'mach die kopfzeile schmaler', lastActivity: now - 6e6 }), w.session('s3', 'lager', { title: 'Bestand zählen', ptyId: 't2', live: live('busy'), lastActivity: now - 9e5 })],
    apps: [{ id: 'app1', projectId: w.project('laden').id, port: ${page.address().port}, url: 'http://localhost:${page.address().port}/', title: 'Probe-Seite', process: 'node', pid: 1 }] });
  w.a.term('t1', 'laden', 's1'); w.a.term('t2', 'lager', 's3'); w.a.print('t1', 'Darf ich die Datei anlegen?\\r\\n> '); w.a.print('t2', 'Zeile um Zeile\\r\\n'.repeat(200));
  w.a.asset('a1', 'laden', 'Notiz.txt', w.Buffer.from('Hallo vom Probe-PC\\n'), { type: 'text/plain', kind: 'text' }); w.a.asset('a2', 'laden', 'Lack.png', w.Buffer.from('${picture}', 'base64'), { type: 'image/png', kind: 'image' }); w.a.set({ assets: w.a.st.assets.map((x) => ({ ...x, at: now - 4e6 })) });
  w.b.set({ projects: [w.project('kassa', { lastActivity: now - 5e6 })], sessions: [w.session('b1', 'kassa', { title: 'Belege sortieren', lastActivity: now - 5e6 })] });
  const old = w.a.call.bind(w.a), oldB = w.b.call.bind(w.b); w.b.call = async (v, m, a) => m === 'search' ? [] : oldB(v, m, a);
  w.a.call = async (v, m, a) => m === 'history' ? { turns: [{ role: 'du', text: 'mach die kopfzeile schmaler', at: now - 7e6 }, { role: 'claude', text: 'Erledigt, sie ist jetzt **48 Pixel** hoch.\\n\\n| Stelle | Höhe |\\n|---|---|\\n| Kopf | 48 |', at: now - 6e6, tools: 4 }], before: 0 }
    : m === 'search' ? [{ sessionId: 's2', text: 'mach die kopfzeile schmaler', at: now - 7e6 }] : old(v, m, a);
  return Number(new URL(w.r.url).port)`);
const secrets = new Set([CODE]), tmp = fs.mkdtempSync(path.join(os.tmpdir(), 'wb-link-'));
/** Zugangscode, wie er am Link hängt: Länge, Anfang der Prüfsumme, Code */
const sealed = (c) => Buffer.concat([Buffer.from([c.length]), createHash('sha256').update(c).digest().subarray(0, 4), Buffer.from(c)]).toString('base64url');
/** Öffnet eine frische Einladung wie aus einer Nachricht. Sie geht als Datei auf das Gerät, damit sie in keiner Befehlszeile auf dem Mac steht. */
const invite = async (pc, code, at = '$1') => {
  const l = (await js(`const r = await w.${pc}.hub.invite(w.ALL); if (!r.ok) throw new Error(r.error.key); return r.link`)).replace(/^https?:\/\/([^/]+)\/koppeln#/, `werkbank://koppeln/${at}#`), [bare] = l.split('~');
  secrets.add(bare.split('#')[1]); const f = path.join(tmp, 'link'); fs.writeFileSync(f, code === undefined ? l : bare + (code && `~${sealed(code)}`), { mode: 0o600 });
  adb('push', f, '/data/local/tmp/wb-link'); fs.rmSync(f); sh('am start -a android.intent.action.VIEW -d "$(cat /data/local/tmp/wb-link)" >/dev/null 2>&1; rm /data/local/tmp/wb-link'); await sleep(800);
};
// Ein Handy wird von der Werkbank nicht angewählt. Ob es da ist, weiß ihre Gastgeberseite, nicht die Liste der Verbindungen.
const linked = async (pc = 'a') => js(`return w.${pc}.hub.state().peers.some((p) => w.${pc}.hub.host?.connected(p.id))`);
const again = (pc = 'a', s = 40) => until(() => linked(pc), s);
const compare = async (pc, what) => {
  const sign = await find(/\d \d \d \d \d \d/), digits = (sign?.desc || sign?.text || '').replace(/\D/g, ''), want = await js(`return w.${pc}.hub.state().pairing?.code ?? ''`);
  ok(what, digits.length === 6 && digits === want.replace(/\D/g, '')); snap('ziffern'); await tap(t('remote.codeSame')); snap('warten'); await js(`w.${pc}.hub.confirm(true)`);
};
/**
 * Trägt eine Prüfstelle als Systemstelle ein, bis der Emulator neu startet; null nimmt sie heraus. Eine, die der Mensch in den Einstellungen einträgt, gilt für Werkbank nicht, und das bleibt so.
 * Seit Android 14 liest das System die Stellen aus einem APEX. Darüber kommt für alle, die von Zygote abstammen, ein eigenes Verzeichnis.
 */
const trust = (pem) => {
  adb('root'); adb('wait-for-device'); const store = '/apex/com.android.conscrypt/cacerts', mine = '/data/local/tmp/wb-stellen', all = (cmd) => `for p in 1 $(pidof zygote64); do nsenter --mount=/proc/$p/ns/mnt -- ${cmd}; done`;
  sh(`${all(`umount -l ${store} 2>/dev/null`)}; umount -l ${mine} 2>/dev/null; rm -rf ${mine}`); if (!pem) return;
  const name = `${execFileSync('openssl', ['x509', '-in', pem, '-noout', '-subject_hash_old'], { encoding: 'utf8' }).trim()}.0`; adb('push', pem, '/data/local/tmp/wb-stelle');
  sh(`set -e; mkdir ${mine}; mount -t tmpfs tmpfs ${mine}; cp ${store}/* ${mine}/; mv /data/local/tmp/wb-stelle ${mine}/${name}; chown -R root:root ${mine}; chmod 755 ${mine}; chmod 644 ${mine}/*; chcon -R u:object_r:system_security_cacerts_file:s0 ${mine}; ${all(`mount --bind ${mine} ${store}`)}`);
};
const pid = () => { try { return sh(`pidof ${app}`).trim(); } catch { return ''; } };

/** Malt den QR-Code. Am Mac macht das Swift, sonst die Bibliothek, mit der auch die Werkbank ihre Codes zeigt (../werkbank nach `npm ci`). */
const paint = async (link, file) => {
  if (process.platform === 'darwin') return execFileSync('swift', [path.join(root, 'pruefung/qr.swift'), file], { input: link, stdio: ['pipe', 'ignore', 'pipe'] });
  const { encode } = await import(pathToFileURL(path.join(root, '../werkbank/node_modules/uqr/dist/index.mjs')).href), { data, size } = encode(link, { ecc: 'M', border: 4 }), px = 12, w = size * px;
  const rows = Buffer.concat(data.flatMap((r) => { const line = Buffer.from([0, ...r.flatMap((on) => Array(px).fill(on ? 0 : 255))]); return Array(px).fill(line); })), head = Buffer.alloc(13); head.writeUInt32BE(w, 0); head.writeUInt32BE(w, 4); head[8] = 8;
  const part = (name, body) => { const b = Buffer.concat([Buffer.from(name), body]), n = Buffer.alloc(4), c = Buffer.alloc(4); n.writeUInt32BE(body.length); c.writeUInt32BE(zlib.crc32(b)); return Buffer.concat([n, b, c]); };
  fs.writeFileSync(file, Buffer.concat([Buffer.from([137, 80, 78, 71, 13, 10, 26, 10]), part('IHDR', head), part('IDAT', zlib.deflateSync(rows)), part('IEND', Buffer.alloc(0))]));
};

const parts = {
  async koppeln() {
    ok('erster Start zeigt Begrüßung und Knopf', !!(await find(t('app.connect'), 30))); snap('erster-start');
    await invite('a', ''); await tap(t('remote.joinGo')); ok('Link ohne Zugangscode: Die App fragt danach', !!(await find(/verlangt einen Zugangscode/))); snap('code-fehlt');
    await invite('a', 'ganz-falsch'); await tap(t('remote.joinGo')); ok('Link mit falschem Zugangscode: Die App sagt es', !!(await find(/nimmt den Zugangscode nicht an/))); snap('code-falsch');
    const field = seen().find((x) => /EditText/.test(x.cls)); sh(`input tap ${field.x} ${field.y}`); await sleep(500); await type(CODE); snap('code-getippt'); sh('input keyevent ENTER');
    await compare('a', 'nach dem richtigen Code zeigen beide Seiten dieselben sechs Ziffern');
    ok('nach der Bestätigung drüben hängt der Inhalt an der Tafel', !!(await find(/Rechnungen als PDF/, 30))); snap('tafel');
    await invite('b'); await tap(t('remote.joinGo')); await compare('b', 'zweiter PC, Link samt Zugangscode: gleiche Ziffern');
    ok('beide PCs verbunden', !!(await find(/Belege sortieren/, 30)) && await linked('a') && await linked('b')); snap('tafel-zwei-pcs');
  },
  async kamera() {
    // Der Emulator hängt ein Bild an die Wand seiner Szene und geht selbst hin. Der Code ist so lang wie im Alltag, samt Zugangscode.
    const code = path.join(tmp, 'code.png'), link = await js(`const r = await w.c.hub.invite(w.ALL); return r.link`); secrets.add(link.split('#')[1].split('~')[0]);
    await paint(link, code); adb('emu', 'virtualscene-image', 'wall', code);
    await board(); await tap(t('app.connect')); const allow = await find(/^(While using the app|Während der Nutzung der App)$/, 8); ok('nach der Kamera wird erst beim Verbinden gefragt', !!allow); if (allow) sh(`input tap ${allow.x} ${allow.y}`);
    await sleep(3000); snap('kamera'); adb('emu', 'automation', 'play', path.join(path.dirname(ADB), '../emulator/resources/macros/Walk_to_image_room'));
    const sign = await find(/\d \d \d \d \d \d/, 60); ok(`QR-Code mit ${link.length} Zeichen aus dem Kamerabild gelesen`, !!sign); if (!sign) { snap('kamera-findet-nichts'); return; }
    await compare('c', 'gescannt: gleiche Ziffern'); ok('dritter PC verbunden', !!(await again('c'))); await sleep(1000); snap('nach-dem-scannen');
  },
  async terminal() {
    await board(); await tap(/Rechnungen als PDF/); ok('wartende Sitzung öffnet im Terminal mit großen Tasten', !!(await find(/^(Antwort )?Enter$/))); await sleep(1500); snap('terminal');
    const typed = async (x) => !!(await until(async () => (await js(`return w.a.ptys.get('t1').typed`)).includes(x), 15));
    await tap(/^Antwort 1$/); ok('Taste 1 kommt drüben an', await typed('1')); await tap(/^Antwort Enter$/); ok('Enter kommt drüben an', await typed('\r'));
    // Solange die Antwort unterwegs ist, nimmt das Terminal nichts an
    await sleep(1500); await until(() => !seen().some((x) => has(x, /Deine Antwort ist unterwegs/)), 15);
    inside(); await sleep(1200); await type('hallo'); ok('Getipptes kommt drüben an', await typed('hallo')); snap('terminal-tastatur'); sh('input keyevent BACK'); await sleep(500);
    await js(`w.a.print('t1', 'Zeile vor dem Abriss\\r\\n'); w.r.closed = true; w.r.cut()`); await sleep(9000); snap('gekappt'); ok('ohne Verbindung bleibt das Terminal stehen und sagt, was los ist', !!(await find(/nicht erreichbar/, 3)) && !!(await find(/Darf ich die Datei anlegen/, 3)));
    await js(`w.a.print('t1', 'Zeile waehrend des Abrisses\\r\\n'); w.r.closed = false`); ok('nach dem Abriss verbindet es sich von selbst', !!(await again()));
    await js(`w.a.print('t1', 'Zeile danach\\r\\n')`);
    const text = await until(() => { const s = seen().map((x) => `${x.text}\n${x.desc}`).join('\n'); return /Zeile danach/.test(s) && s; }, 15); ok('alle Zeilen da, vor, während und nach dem Abriss, jede einmal', !!text && ['vor dem Abriss', 'waehrend des Abrisses', 'danach'].every((x) => text.includes(`Zeile ${x}`))); snap('terminal-danach');
    // Wie beim Wechsel des Netzes: Die alte Leitung bleibt stumm offen, neue kommen durch. Was dabei getippt wurde, kam vielleicht an.
    inside(); await sleep(1200); await js(`w.r.freeze()`); await type('funkloch'); ok('mit offener Tastatur und ohne Verbindung bleibt stehen, was da war', !!(await find(/nicht erreichbar/, 40)) && !!(await find(/Schau nach/, 20)) && !!(await find(/Zeile danach/, 3))); snap('stumme-leitung'); ok('Getipptes ohne Quittung: Die App sagt es und schickt es nicht von selbst', !!(await find(/Schau nach, ob es noch angekommen ist/, 40)) && !!(await again('a', 120)) && !(await js(`return w.a.ptys.get('t1').typed`)).includes('funkloch')); snap('nicht-angekommen');
    const asks = (yes) => js(`w.a.set({ sessions: w.a.st.sessions.map((s) => s.id !== 's1' ? s : { ...s, live: { ...s.live, status: ${yes ? "'waiting', waitingFor: 'permission'" : "'idle', waitingFor: undefined"} }, attention: ${yes ? "{ reason: 'waiting', at: Date.now() - 6e4 }" : 'undefined'} }) })`);
    await again(); ok('noch einmal senden geht erst, wenn keine Frage mehr offen ist', !!(await find(new RegExp(t('app.sendAfter').slice(0, 30)), 20)) && !(await find(t('app.sendAgain'), 1))); await asks(false);
    await tap(t('app.sendAgain'), 60); await sleep(2500); ok('auf Wunsch geht es noch einmal hinaus, genau einmal', (await js(`return w.a.ptys.get('t1').typed`)).split('funkloch').length === 2 && !(await find(t('app.sendAgain'), 1))); snap('noch-einmal'); await asks(true); sh('input keyevent BACK'); await sleep(500);
  },
  /** Zwei Fragen hintereinander über eine langsame Leitung. Die zweite steht am PC längst da, während hier noch die erste zu sehen ist: Ein weiterer Tipp auf „1“ gäbe sie frei, ohne dass jemand sie gelesen hat. */
  async antwort() {
    const wait = 4000, got = () => js(`return w.answers`), one = /^Antwort 1$/;
    await js(`w.answers = []; w.slow = ${wait}; const plain = w.a.call.bind(w.a), late = () => new Promise((yes) => setTimeout(yes, w.slow)); w.a.call = async (v, m, a) => {
      if (v === 'pc' || m !== 'write' || a[0] !== 't1') return plain(v, m, a);
      await late(); w.answers.push(a[1]); const r = await plain(v, m, a); if (w.answers.length === 1) setTimeout(() => w.a.print('t1', '\\r\\nZweite Frage: Darf ich alles loeschen?\\r\\n> '), w.slow); if (w.snap) { w.snap = false; w.a.print('t1', '\\r\\nDritte Frage: Darf ich alles ueberschreiben?\\r\\n> '); w.r.cut(); } await late(); return r; }`);
    await board(); await tap(/Rechnungen als PDF/); await tap(one); const from = Date.now(), said = await find(/Deine Antwort ist unterwegs/, 3), x = seen().find((v) => has(v, one)); let taps = 0; snap('antwort-unterwegs');
    // Der ungeduldige Finger tippt weiter, bis die zweite Frage zu lesen ist
    while (Date.now() - from < 1.6 * wait) { sh(`input tap ${x.x} ${x.y}`); taps++; } const early = (await got()).length <= 1;
    ok('während die Antwort unterwegs ist, sagt es die App', !!said && !x.on); ok(`${taps} weitere Tipps, bevor die zweite Frage hier steht, gehen nicht hinaus`, early, JSON.stringify(await got()));
    ok('die zweite Frage steht da', !!(await find(/Zweite Frage/, 15))); const open = await until(() => seen().find((v) => has(v, one) && v.on), 20); ok('danach sind die Tasten wieder frei, und bis dahin blieb es bei einer Antwort', !!open && (await got()).length === 1, JSON.stringify(await got())); snap('antwort-zweite-frage');
    await tap(one); ok('jetzt beantwortet „1“ die zweite', !!(await until(async () => (await got()).length === 2, 15)), JSON.stringify(await got())); await until(() => seen().find((v) => has(v, one) && v.on), 20);
    // Die Leitung reißt, solange niemand weiß, ob die Antwort ankam. Sie geht nicht von selbst noch einmal hinaus, und es gibt keinen Knopf dafür.
    await js(`w.slow = 6000`); sh(`input tap ${x.x} ${x.y}`); await sleep(1000); await js(`w.r.closed = true; w.r.cut()`); await sleep(3000); await js(`w.r.closed = false; w.slow = 0`); await again();
    ok('Abriss mittendrin: Die App rät nachzusehen, ohne „Noch einmal senden“', !!(await find(/Schau nach/, 20)) && !(await find(t('app.sendAgain'), 1))); snap('antwort-abgerissen'); await sleep(4000); const all = (await got()).length; ok('und schickt nichts von selbst noch einmal', all <= 3, `${all} Antworten`);
    await tap(one); ok('die nächste Antwort geht wieder, und der Hinweis ist weg', !!(await until(async () => (await got()).length === all + 1, 15)) && !!(await until(() => !seen().some((v) => has(v, /Schau nach/)), 15))); snap('antwort-danach');
    // Reißt es nur ganz kurz, gleich nachdem die Antwort drüben wirkte, steht hier noch die alte Frage und drüben schon die nächste
    await until(() => seen().find((v) => has(v, one) && v.on), 20); await js(`w.snap = true; w.r.lag = 600`); await tap(one); await until(async () => (await got()).length === all + 2, 15); const cut = Date.now(); let more = 0; while (Date.now() - cut < 2000) { sh(`input tap ${x.x} ${x.y}`); more++; }
    ok(`kurzer Abriss: ${more} Tipps auf dem alten Bild gehen nicht hinaus`, (await got()).length === all + 2, `${(await got()).length - all - 1} statt 1`); ok('das neue Bild kommt nach', !!(await find(/Dritte Frage/, 40))); await js('w.r.lag = 0');
    ok('dann sind die Tasten wieder frei', !!(await until(() => seen().find((v) => has(v, one) && v.on), 20))); await tap(one); ok('und beantworten die dritte', !!(await until(async () => (await got()).length === all + 3, 15)));
  },
  /** Zwei Sitzungen nebeneinander, beide warten auf eine Freigabe. Drüben wird je Terminal gezählt, was ankommt: Eine Antwort darf nie im falschen landen. */
  async geteilt() {
    const got = () => js(`return ['t1', 't2'].map((k) => w.a.ptys.get(k).typed)`), row = (what) => seen().filter((v) => has(v, what)).sort((a, b) => a.x - b.x);
    const press = async (what, i, of = 2) => { const x = await until(() => { const l = row(what); return l.length === of && l.every(free) && l; }, 20); if (!x) { snap('fehlt'); throw new Error(`${what} ist ${row(what).length}-mal zu sehen, nicht ${of}-mal`); } if (key(x[i])) await sleep(1000); sh(`input tap ${x[i].x} ${x[i].y}`); await sleep(500); };
    const only = async (what, left, right) => { const good = await until(async () => { const [a, b] = await got(); return a === left && b === right; }, 12); await sleep(500); const [a, b] = await got(); ok(what, good && a === left && b === right, `links ${JSON.stringify(a)}, rechts ${JSON.stringify(b)}`); await js(`for (const k of ['t1', 't2']) w.a.ptys.get(k).typed = ''`); };
    // Wie am PC: Die Größe bestimmt, wer zuletzt tippte. Der Wunsch der anderen wartet so lange.
    await js(`const plain = w.a.call.bind(w.a), want = {}; w.own = {}; w.a.call = async (v, m, a) => {
      const k = a?.[0]; if (v !== 'pc' && m === 'resize') { want[k] = a; if (w.own[k]) return; }
      if (v !== 'pc' && m === 'write' && w.own[k]) { w.own[k] = false; if (want[k]) await plain(v, 'resize', want[k]); }
      return plain(v, m, a); }`);
    await js(`const now = Date.now(); w.a.print('t2', 'Darf ich den Bestand speichern?\\r\\n> '); w.a.set({ sessions: w.a.st.sessions.map((s) => s.id === 's1' || s.id === 's3' ? { ...s, live: { ...s.live, status: 'waiting', waitingFor: 'permission' }, attention: { reason: 'waiting', at: now } } : s) }); for (const k of ['t1', 't2']) w.a.ptys.get(k).typed = ''`);
    await board(); await tap(/Rechnungen als PDF/); const s = await find(/Bestand zählen/); sh(`input swipe ${s.x} ${s.y} ${s.x} ${s.y} 900`); await tap(t('menus.openBeside')); await sleep(1500); snap('geteilt');
    await press(/^Antwort 2$/, 1); await only('Taste 2 rechts kommt nur rechts an', '', '2'); await press(/^Antwort 1$/, 0); await only('Taste 1 links kommt nur links an', '1', '');
    await press(/^Antwort Enter$/, 1); await only('Enter rechts nur rechts', '', '\r'); await press(/^Antwort Enter$/, 0); await only('Enter links nur links', '\r', '');
    // Druckt drüben nach der Antwort niemand etwas, hält der Kern die Eingabe drei Sekunden zurück
    await until(() => row(/^Antwort 1$/).every(free), 20); inside(1000); await sleep(1500); await type('links'); await only('getippt nach Tippen auf das linke Terminal', 'links', ''); snap('geteilt-tastatur'); inside(2100); await sleep(800); await type('rechts'); await only('getippt nach Tippen auf das rechte', '', 'rechts');
    sh('input keycombination 113 61'); await sleep(800); await type('zurueck'); await only('getippt nach Strg+Tab', 'zurueck', ''); sh('input keyevent BACK'); await sleep(800);
    const sizes = () => js(`return ['t1', 't2'].map((k) => w.a.ptys.get(k).size.join('x'))`); await js(`for (const k of ['t1', 't2']) { w.own[k] = true; w.a.call('pc', 'resize', [k, 133, 41]); }`); await sleep(1500); snap('geteilt-groesse'); if (row('Hier übernehmen').length === 2) { await press('Hier übernehmen', 1); const [a, b] = await until(async () => { const x = await sizes(); return x[1] !== '133x41' && x; }, 10) || await sizes(); ok('„Hier übernehmen“ rechts ändert nur rechts die Größe', a === '133x41' && b !== '133x41', `links ${a}, rechts ${b}`); await press('Hier übernehmen', 0, 1); ok('und links nur links', !!(await until(async () => (await sizes())[0] !== '133x41', 10))); } else ok('„Hier übernehmen“ steht in beiden Hälften', false, `${row('Hier übernehmen').length}-mal`);
    await press(/^Antwort 3$/, 1); await only('danach Taste 3 rechts', '', '3'); sh('settings put system user_rotation 1'); await sleep(3000); snap('geteilt-hochkant'); await press(/^Antwort 1$/, 0, 1); await only('hochkant ist die zuletzt gewählte Hälfte zu sehen, ihre Tasten wirken', '', '1');
    sh('settings put system user_rotation 0'); await sleep(3000); await press(/^Antwort 1$/, 0); await only('zurückgedreht wirken die linken Tasten links', '1', ''); await press(/^Antwort 2$/, 1); await only('und die rechten rechts', '', '2');
    sh('input keyevent HOME'); await sleep(2500); sh(`am kill ${app}`); await sleep(1500); const dead = !pid(); start(); await again('a'); await sleep(1500); snap('geteilt-nach-neustart'); await press(/^Antwort 2$/, 1); await only('vom System beendet und zurück: beide Hälften stehen wieder da, Taste rechts nur rechts', '', '2'); await press(/^Antwort 1$/, 0); await only('Taste links nur links', '1', ''); if (!dead) ok('das System hat den Prozess beendet', false);
    const l = row(/Rechnungen als PDF/)[0]; sh(`input swipe ${l.x} ${l.y} ${l.x} ${l.y} 900`); await tap(t('menus.openBeside')); await sleep(1500); ok('dieselbe Sitzung noch einmal daneben: Sie steht nur einmal da', row(/^Antwort 1$/).length <= 2 && new Set(row(/^(Rechnungen als PDF|Bestand zählen)$/).filter((v) => v.x > 800).map((v) => v.text)).size === row(/^(Rechnungen als PDF|Bestand zählen)$/).filter((v) => v.x > 800).length); snap('geteilt-einmal');
    await js(`w.a.set({ sessions: w.a.st.sessions.map((s) => s.id === 's3' ? { ...s, live: { ...s.live, status: 'busy' }, attention: undefined } : s) })`);
    inside(1000); await sleep(1500); hardware([29, 42, 17]); ok('Strg+Umschalt+W schließt eine Hälfte', !!(await until(() => row(/^(Rechnungen als PDF|Bestand zählen)$/).filter((v) => v.x > 800 && v.y < 200).length === 1, 10))); snap('geteilt-zu');
  },
  /** Eine angesteckte Tastatur im Terminal, mit offener und mit geschlossener Bildschirmtastatur. Gboard sieht jede Taste vor der App und gibt sie bei geschlossener auf einem anderen Weg zurück. */
  async tastatur() {
    const shown = () => /mInputShown=true/.test(sh('dumpsys input_method')), got = () => js(`return w.a.ptys.get('t1').typed`), CTRL = 29, SHIFT = 42;
    const ready = async (open) => { inside(); await until(shown, 5); if (!open) { sh('input keyevent BACK'); await until(() => !shown(), 5); } await js(`w.a.ptys.get('t1').typed = ''`); };
    const keys = [['ein Buchstabe', [[30]], 'a'], ['eine Ziffer', [[3]], '2'], ['Enter', [[28]], '\r'], ['Strg+C', [[CTRL, 46]], '\x03'], ['Umschalt+Tab', [[SHIFT, 15]], '\x1b[Z'], ['Escape', [[1]], '\x1b'], ['mehrere hintereinander', [[30], [CTRL, 46], [3], [28]], 'a\x032\r']];
    const how = (open) => `Bildschirmtastatur ${open ? 'offen' : 'zu'}`;
    await board(); await tap(/Rechnungen als PDF/); await find(/^Antwort 1$/); await sleep(1500);
    // Drüben steht nach jeder Antwort gleich die nächste Frage: Ein zweites Mal dieselbe Taste gäbe sie ungelesen frei
    await js(`const p = w.a.ptys.get('t1'); w.a.asked = 0; w.a.probe = setInterval(() => { if (p.typed.length > w.a.asked) { w.a.asked = p.typed.length; w.a.print('t1', 'Und jetzt?\\r\\n> '); } if (!p.typed) w.a.asked = 0; }, 5)`);
    for (const open of [true, false]) for (const [what, chord, want] of [['Ziffer', [3], '2'], ['Enter', [28], '\r']]) { await until(() => seen().filter((x) => /^Antwort 1$/.test(x.desc)).every(free), 20); await ready(open); await sleep(1000); hardware(chord); const is = await got(); ok(`${how(open)}, Frage offen: ${what} zählt einmal`, is === want, JSON.stringify(is)); }
    snap('tastatur-frage'); await js(`clearInterval(w.a.probe)`);
    await js(`w.a.set({ sessions: w.a.st.sessions.map((s) => s.id !== 's1' ? s : { ...s, live: { ...s.live, status: 'idle', waitingFor: undefined }, attention: undefined }) })`); await sleep(1500);
    for (const open of [true, false]) {
      for (const [what, chords, want] of keys) { await ready(open); hardware(...chords); await until(async () => (await got()) === want, 6); const is = await got(); ok(`${how(open)}: ${what}`, is === want, JSON.stringify(is)); }
      await ready(open); hardware([CTRL, SHIFT, 35]); const home = !!(await find(/^PC verbinden$/, 5)), is = await got(); ok(`${how(open)}: Strg+Umschalt+H führt zur Tafel, und nichts davon ins Terminal`, home && is === '', JSON.stringify(is)); snap(`tastatur-${open ? 'offen' : 'zu'}`);
      if (open) { await board(); await tap(/Rechnungen als PDF/); await tap('Terminal'); }
    }
  },
  /** Nach einer Freigabe tippt jemand in seinem Tempo weiter. Der Anfang trifft die Sperre, darum darf auch der Rest nicht hinaus: Ein halber Auftrag heißt etwas anderes. */
  async weitertippen() {
    const TEXT = 'Antworte nur mit L08', got = () => js(`return w.a.ptys.get('t1').typed`), note = /^Das Getippte ging nicht hinaus/;
    const state = (asks) => js(`w.a.set({ sessions: w.a.st.sessions.map((s) => s.id !== 's1' ? s : { ...s, live: { ...s.live, status: ${asks ? "'waiting', waitingFor: 'permission'" : "'busy', waitingFor: undefined"} }, attention: ${asks ? "{ reason: 'waiting', at: Date.now() }" : 'undefined'} }) })`);
    // Der Emulator tippt selbst: Mit einem Aufruf je Zeichen bestimmte adb das Tempo. Unter Last kommen die Tasten trotzdem ungleich an, darum steht dabei, wann jede zugestellt war.
    const typed = (text, first = '') => {
      const at = sh(`at() { echo "$1 $(date +%s%N)"; }; ${first}for c in ${[...text].map((c) => c === ' ' ? '%s' : c).join(' ')}; do { input text $c; at $c; } & sleep 0.2; done; wait; input keyevent ENTER; at Enter`).trim().split('\n').map((l) => l.trim().split(' ')).map(([c, x]) => ({ c: c.replace('%s', '␣'), ms: Number(x) / 1e6 })).sort((a, b) => a.ms - b.ms);
      const gaps = at.slice(1).map((x, i) => x.ms - at[i].ms), all = at.map((x) => `${x.c} ${Math.round(x.ms - at[0].ms)}`).join(', '); return { all, right: at.map((x) => x.c).join('').endsWith(`${text.replaceAll(' ', '␣')}Enter`), most: Math.round(Math.max(...gaps.slice(first ? 1 : 0))) };
    };
    await state(true); await board(); await tap(/Rechnungen als PDF/); await find(/^Antwort 1$/); await sleep(1500);
    await js(`const old = w.a.call.bind(w.a), set = (status, waitingFor) => w.a.set({ sessions: w.a.st.sessions.map((s) => s.id !== 's1' ? s : { ...s, live: { ...s.live, status, waitingFor }, attention: undefined }) });
      w.a.went = []; w.a.call = async (v, m, a) => { if (v !== 'pc' && m === 'write' && a[0] === 't1') w.a.went.push([Date.now(), a[1]]); const r = await old(v, m, a); if (v !== 'pc' && m === 'write' && a[0] === 't1' && a[1] === '1') setTimeout(() => { set('busy'); w.a.print('t1', '\\r\\nGut, ich lege sie an.\\r\\n> '); }, 250); return r; }`);
    for (const lag of [0, 600]) for (const from of [0, 0.3, 1]) {
      await js(`w.r.lag = 0`); await state(true); inside(); await sleep(1500); await js(`w.r.lag = ${lag}; w.a.went.length = 0; w.a.ptys.get('t1').typed = ''`); const one = await until(() => seen().find((x) => /^Antwort 1$/.test(x.desc) && x.on), 20); await sleep(900);
      const keys = typed(TEXT, `input tap ${one.x} ${one.y}; at Tipp; ${from ? `sleep ${from}; ` : ''}`); await sleep(1500 + 3 * lag); const is = (await got()).slice(1), lost = is === '', how = `getippt ab ${from} s, Leitung ${lag} ms`;
      // Vertauscht schon das Werkzeug die Tasten, zählt nur, dass alle da sind und das Enter zuletzt kam
      const same = (x) => keys.right ? x : [...x.slice(0, -1)].sort().join('') + x.slice(-1);
      ok(`${how}: ganz oder gar nicht`, lost || same(is) === same(`${TEXT}\r`), `${JSON.stringify(is)}, der Reihe nach zugestellt: ${keys.right ? 'ja' : 'nein'}, größter Abstand ${keys.most} ms`); console.log(`       zugestellt nach ms: ${keys.all}`); ok(`${how}: Verfällt es, sagt es die App, und nur dann`, !!(await find(note, 2)) === lost); if (from === 0) snap(`weitertippen-${lag}`);
      // Je Zeichen läuft ein eigener Prozess. Unter Last überholt einer den anderen, dann war schon vertauscht, was bei der App ankam.
      let then, tries = 0; while (tries++ < 4 && !then?.right) { await sleep(1500); await js(`w.r.lag = 0; w.a.ptys.get('t1').typed = ''`); await sleep(2500); then = typed(TEXT); }
      ok(`${how}: Danach kommt es an, und der Hinweis ist weg`, !!(await until(async () => (await got()) === `${TEXT}\r`, 10)) && !(await find(note, 1)), `${JSON.stringify(await got())}, der Reihe nach zugestellt: ${then.right ? 'ja' : 'nein'}, Versuche: ${tries - 1}`);
      // Jedes Enter am PC muss jemand gedrückt haben. Eines zu viel gäbe die nächste Frage frei.
      const went = await js('return w.a.went'), enters = went.filter(([, x]) => x.includes('\r')).length, most = (lost ? 0 : 1) + tries - 1;
      ok(`${how}: kein Enter, das niemand gedrückt hat`, enters <= most, `${enters} von höchstens ${most}`); if (tries > 2 || enters > most) console.log(`       am PC nach ms: ${went.map(([at, x]) => `${JSON.stringify(x)} ${at - went[0][0]}`).join(', ')}`);
    }
    sh('input keyevent BACK'); await sleep(500);
  },
  /** Aus der Zwischenablage in ein Terminal. Eine Shell, die Eingefügtes nicht festhält, führte jede Zeile sofort aus, Claude wartet auf das Enter. */
  async einfuegen() {
    const got = (id) => js(`return w.a.ptys.get('${id}').typed`), clear = (id) => js(`w.a.ptys.get('${id}').typed = ''`), title = (n) => new RegExp(`^${n} Zeilen? einfügen`);
    const down = async (what) => { for (let i = 0; i < 6; i++) { const x = await find(what, 2); if (x) return tap(what); sh(WIDE ? 'input swipe 1600 1200 1600 500 400' : 'input swipe 540 1700 540 700 300'); await sleep(500); } throw new Error(`nicht zu sehen: ${what}`); };
    const paste = async () => { const good = () => seen().find((x) => x.desc === 'Einfügen'); for (let i = 0; i < 4 && !good(); i++) { const x = await find(/^Pfeil (hoch|runter|rechts)$/); sh(`input swipe ${x.x + 200} ${x.y} ${Math.max(10, x.x - 500)} ${x.y} 300`); await sleep(800); } const x = await until(good, 5); sh(`input tap ${x.x} ${x.y}`); await sleep(700); };
    // In die Zwischenablage kommt der Text auf dem Weg, den auch ein Mensch hat: aus dem Schreibfeld ausschneiden
    const cut = async (...lines) => { await board(); await tap(/Bestand (zählen|prüfen)/); await tap(t('session.history')); const x = await until(() => seen().find((v) => /EditText/.test(v.cls)), 15); sh(`input tap ${x.x} ${x.y}`); await sleep(1200); for (const [i, l] of lines.entries()) { if (i) sh('input keyevent ENTER'); await type(l); } sh('input keycombination 113 29; input keyevent CUT'); await sleep(500); sh('input keyevent BACK'); await sleep(500); };
    const shell = async () => { await board(); await tap(t('common.projects')); await tap(/^laden/); await down(/^t4\b/); await find(/PS C:/); inside(); await sleep(1500); };
    await js(`w.a.term('t4', 'laden'); w.a.print('t4', 'PS C:\\\\laden> ')`);
    await cut('echo eins', 'echo zwei'); await shell(); await paste(); ok('Zwei Zeilen in eine Shell: Die App fragt vorher und zeigt sie', !!(await find(title(2), 10)) && !!(await find(/echo eins\s+echo zwei/, 3)) && !!(await find(t('app.pasteRunsRest'), 2))); snap('einfuegen-frage');
    ok('bis dahin ging nichts hinaus', (await got('t4')) === '', JSON.stringify(await got('t4'))); await tap(t('common.cancel')); await sleep(1500); ok('Abbrechen schickt nichts', (await got('t4')) === '' && !(await find(title(2), 1)));
    await paste(); await find(title(2), 10); sh('input keyevent BACK'); await sleep(1200); ok('Zurück auch nicht', (await got('t4')) === '' && !(await find(title(2), 1)));
    await paste(); await tap(t('app.pasteRunsGo')); ok('Einfügen schickt beide, die letzte ohne Enter', !!(await until(async () => (await got('t4')) === 'echo eins\recho zwei', 10)), JSON.stringify(await got('t4')));
    await clear('t4'); await js(`w.a.print('t4', '\\x1b[?2004h')`); await sleep(800); await paste(); ok('Hält die Shell Eingefügtes selbst fest, kommt es ohne Rückfrage in Klammern an', !!(await until(async () => (await got('t4')) === '\x1b[200~echo eins\recho zwei\x1b[201~', 10)) && !(await find(title(2), 1)), JSON.stringify(await got('t4')));
    await board(); await tap(/Bestand (zählen|prüfen)/); await tap(t('app.terminal')); inside(); await sleep(1500); await clear('t2'); await paste(); ok('Claude fragt niemanden und bekommt immer Klammern', !!(await until(async () => (await got('t2')) === '\x1b[200~echo eins\recho zwei\x1b[201~', 10)) && !(await find(title(2), 1)), JSON.stringify(await got('t2')));
    await js(`w.a.print('t4', '\\x1b[?2004l')`); await cut('echo drei'); await shell(); await clear('t4'); await paste(); ok('Eine Zeile ohne Umbruch geht ohne Rückfrage', !!(await until(async () => (await got('t4')) === 'echo drei', 10)), JSON.stringify(await got('t4'))); sh('input keyevent BACK'); await sleep(500);
  },
  /** Drüben geht eine Frage auf, von der hier noch niemand weiß, während ein Auftrag aus dem Verlauf hinausgeht. Das Enter dahinter gäbe sie frei. */
  async unterwegs() {
    // Wörter, an denen die Autokorrektur nichts ändert
    const PROMPT = 'Regale kontrollieren', row = (live, attention) => `w.a.st.sessions.map((s) => s.id !== 's3' ? s : { ...s, live: { ...s.live, ${live} }, attention: ${attention} })`;
    const asks = `{ sessions: ${row("status: 'waiting', waitingFor: 'permission'", "{ reason: 'waiting', at: Date.now() }")} }`, calm = () => js(`w.a.pasted = () => {}; w.a.granted = 0; w.a.ptys.get('t2').typed = ''; w.a.set({ sessions: ${row("status: 'idle', waitingFor: undefined", 'undefined')} })`);
    const said = (key) => new RegExp(t(key).split(/\{\w+\}/).sort((x, y) => y.length - x.length)[0].trim().slice(0, 40).replace(/[.*+?^$()[\]\\|]/g, '\\$&')), typed = () => js(`return w.a.ptys.get('t2').typed`), granted = () => js(`return w.a.granted`), field = () => seen().find((x) => /EditText/.test(x.cls));
    const write = async () => { const x = await until(field, 15); sh(`input tap ${x.x} ${x.y}`); await sleep(1200); await type(PROMPT); };
    ok('die Gegenseite prüft vor dem Enter selbst', !!(await js('return w.submits'))); await calm(); await board(); await tap(/Bestand zählen/); await tap(t('session.history')); await sleep(800);
    await write(); await js(`w.a.st = { ...w.a.st, ...${asks} }`); await tap(t('session.send'));
    ok('Frage ging vorher auf: Die App sagt, dass der Auftrag nicht hinausging und warum', !!(await find(said('app.unsent'), 20)) && !!(await find(said('remote.errAsks'), 5))); await sleep(500); snap('frage-vorher');
    ok('drüben kam nichts an, die Frage ist nicht beantwortet', (await typed()) === '' && (await granted()) === 0, JSON.stringify(await typed())); ok('der Auftrag steht wieder im Schreibfeld', field()?.text === PROMPT); ok('und lässt sich nicht doppelt schicken', !(await find(t('app.sendAgain'), 1)));
    await js(`w.a.set(${asks})`); ok('sobald das Handy von der Frage weiß, sagt es, worauf der Auftrag wartet', !!(await find(said('app.sendAfter'), 15))); snap('frage-offen'); await tap(t('session.send')); await sleep(1500); ok('der Knopf schickt so lange nichts', (await typed()) === '' && (await granted()) === 0);
    await calm(); await until(() => !seen().some((x) => has(x, said('app.sendAfter'))), 15); await tap(t('session.send')); ok('nach der Antwort geht er hinaus, einmal und mit Enter', !!(await until(async () => { const x = await typed(); return x.split(PROMPT).length === 2 && x.endsWith('\r'); }, 15)), JSON.stringify(await typed()));
    await calm(); await write(); await js(`w.a.pasted = () => { w.a.st = { ...w.a.st, ...${asks} }; }`); await tap(t('session.send'));
    ok('Frage ging nach dem Einfügen auf: Die App rät, nachzusehen', !!(await find(said('remote.errPasted'), 20))); await sleep(500); snap('frage-mitten'); const x = await typed();
    ok('der Text steht drüben in der Eingabezeile, das Enter fehlt, die Frage ist nicht beantwortet', x.includes(PROMPT) && !x.includes('\r') && (await granted()) === 0, JSON.stringify(x)); ok('er steht nicht zusätzlich im Schreibfeld', !field()?.text.includes(PROMPT)); await calm(); sh('input keyevent BACK'); await sleep(500);
  },
  async inhalt() {
    await board(); await tap(/Kopfzeile aufräumen/); ok('Verlauf kommt vom PC, mit Tabelle', !!(await find(/48 Pixel/)) && !!(await find(/Stelle/))); snap('verlauf');
    await board(); await tap(t('palette.search')); await sleep(1200); await type('kopfzeile'); ok('Suche findet Titel und eigenen Text', !!(await find(t('app.written'), 15))); snap('suche'); sh('input keyevent BACK');
    await board(); await tap(t('common.projects')); await tap(/^laden/); await tap(/Lack\.png/); await sleep(2500); snap('bild');
    await board(); await tap(t('common.projects')); await tap(/^laden/); await tap(/Notiz\.txt/); ok('Textdatei zeigt ihren Inhalt', !!(await find(/Text mit halbem Zeichen|Hallo vom Probe-PC/))); snap('text');
    await board(); await tap(t('common.projects')); await tap(/^laden/); if (!(await find(/^Probe-Seite/, 2))) sh('input swipe 540 1700 540 700 300'); await tap(/^Probe-Seite/);
    ok('Web-App läuft durch den Tunnel', !!(await find(/Hallo aus der Web-App/, 30))); snap('web-app'); await js('w.r.closed = true; w.r.cut()'); await sleep(10_000); await js('w.r.closed = false'); ok('nach zehn Sekunden ohne Netz wieder verbunden', !!(await again('a', 60))); await tap(/Zur zweiten Seite/); ok('Links in der Web-App gehen', !!(await find(/Pfad zwei/)));
    await tap(/Preisliste beim H/); ok('fremde Adresse: Die App fragt und zeigt sie ganz', !!(await find(t('app.outsideTitle'))) && !!(await find('https://example.org/preisliste', 3))); snap('fremde-adresse'); await tap(t('app.outsideKeep')); ok('Nein heißt nein: Die Web-App bleibt stehen', !!(await find(/Pfad zwei/)));  await board();
  },
  /** Eine Datei vom PC auf dem Gerät ablegen. Reißt die Leitung mittendrin, darf dort nichts Halbes liegen bleiben. */
  async speichern() {
    const size = 4_000_000, name = 'Lagerplan.bin', here = () => sh('ls -l /sdcard/Download').split('\n').filter((l) => l.includes('Lagerplan')).map((l) => +l.trim().split(/\s+/)[4]);
    sh('rm -f /sdcard/Download/Lagerplan*'); await js(`w.a.asset('a9', 'laden', '${name}', w.Buffer.alloc(0), { endless: ${size} })`);
    const ask = async (between = () => {}) => {
      await board(); await tap(t('common.projects')); await sleep(800); await tap(/^laden/); const row = await find(new RegExp(`^${name}`)); if (!row) throw new Error('die Datei steht nicht im Projekt');
      sh(`input swipe ${row.x} ${row.y} ${row.x} ${row.y} 900`); await tap(t('android.save')); if (!(await find(name))) throw new Error('der Dialog des Systems kommt nicht'); await between(); await tap(/^(save|speichern)$/i);
    };
    await js('w.r.rate = 300_000'); await ask(); const said = await find(t('android.fetching', { name }), 6); snap('speichern-unterwegs'); await js('w.r.closed = true; w.r.cut()');
    const gone = await until(() => !here().length, 60); await sleep(1500); snap('speichern-abgerissen'); ok('und die App sagt, dass sie nicht gespeichert ist', !!(await find(t('android.saveLost', { name }), 2))); ok('reißt die Leitung beim Speichern, liegt nichts Halbes auf dem Gerät', !!said && !!gone, `angefangen ${!!said}, übrig ${JSON.stringify(here())}`);
    await js('w.r.closed = false; w.r.rate = 0'); ok('danach wieder verbunden', !!(await again('a', 60)));
    let dead = false; await ask(async () => { sh(`am kill ${app}`); await sleep(1500); dead = !pid(); }); ok('Android beendet die App hinter dem Dialog: Gespeichert wird trotzdem, und die App sagt es', dead && !!(await find(t('android.saved', { name }), 30))); snap('speichern-fertig');
    const want = await js(`return w.endlessHash(${size})`), got = sh('sha256sum /sdcard/Download/Lagerplan.bin').split(' ')[0];
    ok('sie liegt vollständig dort', here()[0] === size && want === got, `${here()} Byte, Prüfsumme ${want === got ? 'gleich' : 'anders'}`); sh('rm -f /sdcard/Download/Lagerplan*');
  },
  async hochladen() {
    adb('push', PICTURE, '/sdcard/Pictures/Baustelle.png');
    sh('content call --method scan_file --uri content://media --arg /storage/emulated/0/Pictures/Baustelle.png >/dev/null 2>&1; am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE -d file:///sdcard/Pictures/Baustelle.png >/dev/null'); await sleep(2500);
    // Aus der Dateien-App wie im Alltag: Nur so reicht das System auch die Leseerlaubnis weiter
    sh('am force-stop com.google.android.documentsui; am start -a android.intent.action.VIEW -t vnd.android.document/root -d content://com.android.providers.media.documents/root/images_root >/dev/null'); await tap('Pictures');
    const p = await find('Baustelle.png'); if (!p) throw new Error('das Bild steht nicht in der Dateien-App'); sh(`input swipe ${p.x} ${p.y - 170} ${p.x} ${p.y - 170} 900`); await sleep(800); await tap(/^(Share|Teilen)$/); await sleep(2000);
    for (let i = 0; i < 4 && !(await find('Werkbank', 1)); i++) sh('input swipe 540 2000 540 900 300'); snap('teilen-von-aussen'); await tap('Werkbank');
    ok('Teilen-Ziel fragt, wohin', !!(await find(t('app.shareTitle')))); snap('teilen'); await tap(/^laden/); await sleep(1500); snap('geteilt');
    const size = fs.statSync(PICTURE).size, there = async (n) => (await js(`return w.a.got`)).filter((g) => g.size === size).length >= n; ok('geteiltes Bild liegt vollständig am PC', !!(await until(() => there(1))), `${size} Byte`);
    sh('pm clear com.google.android.documentsui >/dev/null'); await tap(t('project.assetsAdd')); await sleep(2500); snap('auswahl'); await tap('Baustelle.png'); ok('über „Hinzufügen“ gewählte Datei liegt vollständig am PC', !!(await until(() => there(2)))); await sleep(800); snap('hinzugefuegt');
  },
  async prozess() {
    await board(); await tap(/Kopfzeile aufräumen/); const field = await find(/Kopfzeile aufräumen.*|Nachricht/); const box = seen().find((x) => /EditText/.test(x.cls)); if (!box) throw new Error(`kein Schreibfeld (${field?.text})`);
    sh(`input tap ${box.x} ${box.y}`); await sleep(1000); await type('Entwurf bleibt'); sh('input keyevent BACK'); await sleep(500);
    sh('settings put system accelerometer_rotation 0; settings put system user_rotation 1'); await sleep(2500); ok('gedreht: Sitzung und Entwurf bleiben', !!(await find(/Entwurf bleibt/))); snap('gedreht'); sh('settings put system user_rotation 0'); await sleep(2000);
    sh('input keyevent HOME'); await sleep(2500); const before = pid(); sh(`am kill ${app}`); await sleep(1500); const dead = !pid(); start();
    ok('vom System beendet und zurück: dieselbe Sitzung mit Entwurf', dead && !!(await find(/Entwurf bleibt/)), `Prozess ${before} → ${pid()}`); snap('zurueck');
    sh(`am force-stop ${app}`); await sleep(500); start(); ok('beendet und neu gestartet: letzter Stand steht da', !!(await find(/Rechnungen als PDF|Kopfzeile aufräumen/, 15))); ok('verbindet sich ohne neue Kopplung, der Schlüssel im Keystore gilt', !!(await again('a')) && !!(await again('b'))); snap('neustart');
  },
  async hintergrund() {
    await board(); await tap(new RegExp(`^${t('remote.title')}`)); await tap(t('common.settings')); if (!(await find(t('android.stay'), 2))) sh('input swipe 540 1700 540 700 300'); await sleep(500); await tap(new RegExp(`^${t('android.stay')}`));
    const allow = await find(/^(Allow|Zulassen)$/, 6); ok('nach der Erlaubnis für Meldungen gefragt wird erst hier', !!allow); snap('erlaubnis'); if (allow) sh(`input tap ${allow.x} ${allow.y}`); await sleep(1500); snap('meldungen-ein');
    const fg = () => /isForeground=true/.test(sh(`dumpsys activity services ${app}`)); ok('Vordergrunddienst läuft', !!(await until(fg, 10)));
    sh('input keyevent HOME'); await sleep(8000); ok('im Hintergrund bleibt es verbunden', await linked());
    const busy = (title) => js(`const now = Date.now(); w.a.set({ sessions: w.a.st.sessions.map((s) => s.id === 's3' ? { ...s, title: '${title}', live: { ...s.live, status: 'waiting', waitingFor: 'permission' }, attention: { reason: 'waiting', at: now } } : s) })`), idle = () => js(`w.a.set({ sessions: w.a.st.sessions.map((s) => s.id === 's3' ? { ...s, live: { ...s.live, status: 'busy' }, attention: undefined } : s) })`);
    const told = (x) => until(() => sh('dumpsys notification --noredact').includes(x), 20);
    await busy('Bestand zählen'); ok('Meldung, wenn eine Sitzung wartet', !!(await told('Bestand zählen'))); sh('cmd statusbar expand-notifications'); await sleep(1500); snap('meldung');
    await tap(/Bestand zählen/); ok('Tippen auf die Meldung öffnet die Sitzung', !!(await find(/^(Antwort )?Enter$/))); snap('aus-der-meldung'); await idle();
    sh('input keyevent HOME'); await sleep(1500); sh('dumpsys battery unplug; dumpsys deviceidle force-idle >/dev/null'); await sleep(15_000); ok('im Tiefschlaf des Geräts (Doze) mit Vordergrunddienst verbunden', !!(await again('a', 10))); sh('dumpsys deviceidle unforce >/dev/null; dumpsys battery reset');
    adb('root'); await sleep(2500); adb('reverse', `tcp:${port}`, `tcp:${port}`); const old = pid(); sh(`kill -9 ${old}`); ok('Prozess abgeschossen: Dienst kommt von selbst wieder und verbindet sich', !!(await until(() => pid() && pid() !== old, 60)) && !!(await again('a', 60)), `Prozess ${old} → ${pid()}`);
    await busy('Bestand prüfen'); ok('danach kommen weiter Meldungen, ohne dass die App offen war', !!(await told('Bestand prüfen'))); await idle();
    // Die stille Dauermeldung sagt, wer verbunden ist, auch wenn der Dienst ganz ohne Oberfläche läuft
    const says = () => sh('dumpsys notification --noredact').split('NotificationRecord(').filter((x) => x.includes(`pkg=${app}`) && x.includes('channel=verbindung')).map((x) => x.match(/android\.title=String \(([^)]*)\)/)?.[1])[0] ?? 'nichts';
    const link = async (what, ...names) => { const good = (x) => names.length ? [names, [...names].reverse()].some((n) => x === t('android.linkOn', { names: n.join(', ') })) : x === t('android.linkNone'); ok(`Dauermeldung ${what}`, !!(await until(() => good(says()), 40)), says()); };
    // Aus dem Abschnitt „kamera“ ist noch ein dritter PC gekoppelt. Hier zählen nur die zwei, die gehen und kommen
    await js('w.c.hub.close()');
    await link('nach dem Ende des Prozesses', 'Probe-PC', 'Büro'); await js('w.b.hub.close()'); await link('wenn ein PC geht', 'Probe-PC'); await js('w.a.hub.close()'); await link('wenn auch der zweite geht'); await js('w.b.restart()'); await link('wenn einer wiederkommt', 'Büro'); await js('w.a.restart()'); await link('wenn beide wieder da sind', 'Probe-PC', 'Büro');
    const over = () => adb('install', '-r', '-t', path.join(root, `app/build/outputs/apk/${kind}/app-${kind}.apk`));
    over(); await link('nach einem Update im Hintergrund', 'Probe-PC', 'Büro'); start(); await sleep(2500); over(); await link('nach einem Update bei offener App', 'Probe-PC', 'Büro'); ok('und der Dienst läuft danach weiter', !!(await until(fg, 10)));
  },
  /** Der PC nimmt ein Projekt aus der Freigabe und gibt es zurück, oder er startet neu. Ein offenes Terminal ist dabei fort und nicht zu Ende: Es kommt von selbst wieder, und Getipptes geht nicht unbemerkt verloren. */
  async fort() {
    const said = (key) => new RegExp(t(key).split(/\{\w+\}/).sort((x, y) => y.length - x.length)[0].trim().slice(0, 40).replace(/[.*+?^$()[\]\\|]/g, '\\$&')), typed = (id) => js(`return w.a.ptys.get('${id}').typed`);
    const share = (all) => js(`for (const p of w.a.hub.state().peers) w.a.hub.update(p.id, { share: { projects: ${all ? "'alle', ids: []" : "'auswahl', ids: [w.project('lager').id]"}, level: p.share.level } })`), line = (x) => js(`w.a.print('t3', '${x}\\r\\n')`);
    const down = async (what) => { for (let i = 0; i < 6; i++) { const x = await find(what, 2); if (x) return tap(what); sh(WIDE ? 'input swipe 1600 1200 1600 500 400' : 'input swipe 540 1700 540 700 300'); await sleep(500); } throw new Error(`nicht zu sehen: ${what}`); };
    await js(`w.a.term('t3', 'laden'); w.a.print('t3', 'Eine Eingabezeile\\r\\n> ')`); await board(); await tap(t('common.projects')); await tap(/^laden/); await down(/^t3\b/); ok('Eingabezeile offen', !!(await find(/Eine Eingabezeile/)));
    // Dreimal gleich hintereinander: Ein spät gemeldetes Ende darf das nächste Wiederkommen nicht überholen
    for (const wait of [3000, 300, 0]) {
      await share(false); await sleep(wait); if (wait === 3000) { ok('Freigabe weg: Das Terminal sagt, dass es gerade nicht zu haben ist, und bleibt stehen', !!(await find(said('remote.errRefused'), 15)) && !!(await find(/Eine Eingabezeile/, 2)) && !(await find(said('android.shellEnded'), 1))); snap('freigabe-weg'); }
      await share(true); await line(`Zurueck nach ${wait}`); ok(`Freigabe nach ${wait} ms zurück: Es geht von selbst weiter`, !!(await find(new RegExp(`Zurueck nach ${wait}`), 20)) && !(await find(said('remote.errRefused'), 1)) && !(await find(said('android.shellEnded'), 1)));
    }
    snap('freigabe-zurueck'); inside(); await sleep(1200); await type('dir'); ok('und Getipptes kommt an', !!(await until(async () => (await typed('t3')).endsWith('dir'), 15))); sh('input keyevent BACK'); await sleep(500);
    await board(); await tap(/Rechnungen als PDF/); await tap(t('app.terminal')); await sleep(800); await share(false); ok('Sitzung eines entzogenen Projekts: Die App sagt, dass der PC sie nicht mehr zeigt', !!(await find(/zeigt dir diese Sitzung nicht mehr/, 15))); snap('sitzung-weg'); await share(true); ok('die Sitzung selbst ist wieder da, mit ihrem Terminal', !!(await find(t('app.terminal'), 20)));
    // Werkbank geht am PC aus und kommt wieder: dieselben Sitzungen, neue Terminals
    await board(); await tap(/Bestand (zählen|prüfen)/); await tap(t('app.terminal')); inside(); await sleep(1200);
    const restart = js(`const old = [...w.a.ptys.values()]; w.a.hub.close(); for (const x of old) x.sinks.clear(); w.a.ptys.clear(); await w.wait(6000); const now = Date.now(); for (const { info: i } of old) w.a.term('neu-' + i.id, i.projectId.split('\\\\').pop(), i.sessionId);
      w.a.st = { ...w.a.st, sessions: w.a.st.sessions.map((s) => s.ptyId ? { ...s, ptyId: 'neu-' + s.ptyId, attention: undefined, live: { pid: 1, status: 'idle', where: 'hier', startedAt: now, statusAt: now } } : s) }; w.a.restart(); w.a.print('neu-t2', 'Neu gestartet\\r\\n> ')`);
    await sleep(800); await type('halb'); snap('neustart-getippt'); await restart; ok('nach dem Neustart des PCs wieder verbunden', !!(await again('a', 90))); ok('Getipptes während des Neustarts: Die App sagt, dass es nicht ankam', !!(await find(new RegExp(`${said('app.unsent').source}|Schau nach`), 30))); snap('neustart-danach');
    ok('und schickt es nicht von selbst', !(await typed('neu-t2')).includes('halb')); sh('input keyevent BACK'); await board(); await tap(/Bestand (zählen|prüfen)/); await tap(t('app.terminal')); ok('die Sitzung hat ihr neues Terminal', !!(await find(/Neu gestartet/, 20))); snap('neustart-neues-terminal');
  },
  /** Kein Prüfschritt: ein kurzer Film auf Englisch, der zeigt, wofür es den Vordergrunddienst gibt. Läuft nur, wenn man ihn nennt; das Ergebnis ist film.mp4. */
  async film() {
    lang = 'en'; sh(`cmd locale set-app-locales ${app} --locales en; pm revoke ${app} android.permission.POST_NOTIFICATIONS; settings put system show_touches 1`); await sleep(1500);
    await js(`w.a.set({ projects: [w.project('shop', { lastActivity: Date.now() }), w.project('stock', { lastActivity: Date.now() - 9e6 })], sessions: w.a.st.sessions.map((s) => ({ ...s, projectId: w.project(s.id === 's3' ? 'stock' : 'shop').id, title: { s1: 'Invoices as PDF', s2: 'Tidy up the header', s3: 'Count the stock' }[s.id], lastPrompt: { s1: 'one page per invoice, with the logo', s2: 'make the header smaller', s3: 'count what is in the warehouse' }[s.id], attention: undefined, live: s.live && { ...s.live, status: 'busy', waitingFor: undefined } })) }); w.b.set({ projects: [w.project('till', { lastActivity: Date.now() - 5e6 })], sessions: w.b.st.sessions.map((s) => ({ ...s, projectId: w.project('till').id, title: 'Sort the receipts', lastPrompt: 'newest first' })) }); w.a.print('t2', '\\x1b[2J\\x1b[HMay I save the new stock list?\\r\\n> ')`);
    await board(); await sleep(1000); const film = spawn(ADB, ['-s', DEV, 'shell', 'screenrecord --size 720x1616 --bit-rate 6000000 --time-limit 90 /data/local/tmp/wb-film.mp4'], { stdio: 'ignore' }), done = new Promise((yes) => film.once('exit', yes)); await sleep(2500);
    await tap(new RegExp(`^${t('remote.title')}`)); await sleep(1500); await tap(t('common.settings')); await sleep(1500); if (!(await find(t('android.stay'), 2))) { sh('input swipe 540 1700 540 900 600'); await sleep(1500); }
    await tap(new RegExp(`^${t('android.stay')}`)); await sleep(1500); const allow = await find(/^Allow$/, 6); if (allow) sh(`input tap ${allow.x} ${allow.y}`); await sleep(2500);
    sh('cmd statusbar expand-notifications'); await sleep(4000); sh('cmd statusbar collapse'); await sleep(1000); sh('input keyevent HOME'); await sleep(3000);
    await js(`w.a.set({ sessions: w.a.st.sessions.map((s) => s.id === 's3' ? { ...s, live: { ...s.live, status: 'waiting', waitingFor: 'permission' }, attention: { reason: 'waiting', at: Date.now() } } : s) })`); await sleep(3500);
    sh('cmd statusbar expand-notifications'); await sleep(2500); await tap(/Count the stock/); await sleep(5000); ok('die Meldung führt zur Sitzung', !!(await find(/^(Answer )?Enter$/)));
    sh('kill -INT $(pidof screenrecord)'); await done; await sleep(500); adb('pull', '/data/local/tmp/wb-film.mp4', path.join(out, 'film.mp4')); sh('rm /data/local/tmp/wb-film.mp4; settings put system show_touches 0'); lang = 'de';
  },
  async sperre() {
    // Die PIN ist die des Emulators und wird am Ende wieder entfernt
    const settings = async () => { await board(); await tap(new RegExp(`^${t('remote.title')}`)); await tap(t('common.settings')); if (!(await find(t('app.lockNow'), 2))) sh('input swipe 540 1800 540 600 300'); await sleep(600); };
    const pin = async () => { sh('input text 471100'); await sleep(300); sh('input keyevent ENTER'); await sleep(1500); };
    const shut = async (what) => { const x = seen().map((v) => `${v.text}|${v.desc}`).join('\n'); ok(what, x.length > 0 && !/Rechnungen|laden|lager/.test(x)); };
    sh('locksettings set-pin 471100 >/dev/null'); try {
      sh(`am force-stop ${app}`); start(); await sleep(3000); await shut('Gerät mit Code, Kopplung mit dem Recht zu arbeiten: Werkbank ist von selbst gesperrt, vom Inhalt ist nichts zu lesen'); sh('input keyevent BACK'); await sleep(1500); snap('gesperrt');
      await tap(t('app.unlock')); await sleep(1500); await pin(); ok('mit dem Code des Geräts offen und verbunden', !!(await find(/Rechnungen als PDF/, 20)) && !!(await again()));
      await settings(); await tap(t('app.lockNow')); snap('sperre-sofort'); sh('input keyevent HOME'); await sleep(1500); start(); await sleep(2500); await shut('kurz weg und zurück: wieder gesperrt'); await pin(); if (!(await find(new RegExp(`^${t('android.lock')}`), 5))) sh('input swipe 540 900 540 1500 600'); ok('und wieder offen', !!(await find(new RegExp(`^${t('android.lock')}`), 10)));
      await tap(new RegExp(`^${t('android.lock')}`)); ok('Ausschalten fragt nach', !!(await find(t('app.lockOffTitle')))); snap('sperre-aus'); await tap(t('app.lockOffGo'));
    } finally { sh('locksettings clear --old 471100 >/dev/null'); }
  },
  async zugang() {
    await js(`await w.r.restart('Neuer-Code-0815'); await w.a.hub.setup({ code: 'Neuer-Code-0815' }); await w.b.hub.setup({ code: 'Neuer-Code-0815' })`); secrets.add('Neuer-Code-0815'); await board();
    await tap(new RegExp(`^${t('remote.title')}`)); ok('geänderter Zugangscode: Die App sagt es an der Verbindung', !!(await find(t('app.enterCode'), 60))); snap('neuer-code'); await tap(t('app.enterCode')); const field = seen().find((x) => /EditText/.test(x.cls)); sh(`input tap ${field.x} ${field.y}`); await sleep(500); await type('Neuer-Code-0815'); snap('neuer-code-getippt'); await tap(t('common.save'));
    ok('mit dem neuen Code verbunden, beide PCs, eine Eingabe', !!(await again('a', 60)) && !!(await again('b', 60))); await sleep(1500); snap('wieder-verbunden');
  },
  async trennen() {
    await js(`for (const p of w.b.hub.state().peers) w.b.hub.remove(p.id)`); ok('Trennen von drüben kommt an', !!(await find(new RegExp(`${t('remote.removed')}|${t('remote.saidRemoved')}`), 30))); snap('getrennt');
    // Sagt es nur der Proxy, bleibt die Verbindung stehen, bis der Mensch sie hier trennt
    if (await find(new RegExp(t('remote.saidRemoved')), 1)) { sh(WIDE ? 'input swipe 1000 1200 1000 500 600' : 'input swipe 540 1700 540 900 600'); await sleep(900); const all = seen(), why = all.find((v) => v.text.includes(t('remote.saidRemovedText').split('{name}')[1].slice(0, 30))), x = all.filter((v) => has(v, t('remote.cut')) && v.y > why.y).sort((p, q) => p.y - q.y)[0]; sh(`input tap ${x.x} ${x.y}`); await sleep(800); snap('trennen-fragt'); await tap(t('remote.cutGo')); await sleep(800); } await board(); ok('Projekte des getrennten PCs sind weg', !(await find(/Belege sortieren/, 2))); snap('tafel-danach');
  },
  /** Der Weg zum Proxy, wie er draußen ist: über TLS mit einem Zertifikat, das Android selbst prüft. Die Leitung für 127.0.0.1 ist dabei weg, also kann nichts daran vorbei. */
  async tls() {
    // Eine Werkbank, die auf diesem Rechner läuft, fragt jeden neuen Port, ob dort eine Web-App antwortet. Das war nicht das Handy.
    const curious = (d) => /^GET \/ HTTP\/1\.1\r\naccept: text\/html\r\nHost: localhost:/.test(d.toString('latin1'));
    const dir = path.join(tmp, 'tls'), HOST = '10.0.2.2', heard = [], listener = net.createServer((c) => { c.on('error', () => {}).once('data', (d) => { if (!curious(d)) heard.push(d); c.destroy(); }); }).listen(0, '127.0.0.1');
    adb('reverse', '--remove-all'); sh(`pm clear ${app} >/dev/null`); trust(null);
    const near = await js(`w.r2 = await w.road('${CODE}'); w.d = await w.pc('Fern-PC', w.r2, '${CODE}'); const now = Date.now(); w.d.set({ projects: [w.project('garten', { lastActivity: now })], sessions: [
      w.session('d1', 'garten', { title: 'Pflanzplan zeichnen', ptyId: 't9', live: { pid: 1, status: 'waiting', waitingFor: 'permission', where: 'hier', startedAt: now - 9e5, statusAt: now }, attention: { reason: 'waiting', at: now }, lastActivity: now })] });
      w.d.term('t9', 'garten', 'd1'); w.d.print('t9', 'Darf ich den Plan anlegen?\\r\\n> '); return Number(new URL(w.r2.url).port)`);
    // Zählt, was hinter TLS ankommt. Der PC spricht direkt mit dem Proxy und zählt hier nicht mit.
    let behind = 0; const gate = net.createServer((c) => { c.once('data', (d) => { if (!curious(d)) behind++; }); const p = net.connect(near, '127.0.0.1'); for (const x of [c, p]) x.setNoDelay(true).on('error', () => {}); c.pipe(p).pipe(c); c.once('close', () => p.destroy()); p.once('close', () => c.destroy()); }).listen(0, '127.0.0.1'); await new Promise((yes) => gate.once('listening', yes));
    const front = spawn(process.execPath, [path.join(kern, 'probe/tls.mjs'), String(gate.address().port), dir], { stdio: ['ignore', 'pipe', 'inherit', 'ipc'] });
    try {
      const at = JSON.parse(await new Promise((yes, no) => { readline.createInterface({ input: front.stdout }).once('line', yes); front.once('exit', () => no(new Error('tls.mjs lief nicht an'))); }));
      const speak = async (l) => { lang = l; sh(`cmd locale set-app-locales ${app} --locales ${l}`); await sleep(1500); };
      const wrong = (port) => t('remote.relayCertificate', { host: `${HOST}:${port}` });
      const refused = async (what, port) => { for (const l of ['de', 'en']) { await speak(l); await invite('d', undefined, `${HOST}:${port}`); await tap(t('remote.joinGo')); ok(`${what}: abgelehnt, „${wrong(port)}“`, !!(await find(wrong(port), 25))); snap(`tls-${what.split(' ')[0]}-${l}`); } };
      start(); await sleep(1500); await refused('unbekannte Prüfstelle', at.gut);
      trust(at.stelle); sh(`am force-stop ${app}`); start(); await sleep(1500);
      await refused('abgelaufen', at.abgelaufen); await refused('anderer Name', at.falsch); await refused('fremde Prüfstelle neben der eingetragenen', at.fremd);
      ok('bei keiner Ablehnung kam etwas bis zum Proxy', behind === 0, `${behind} Verbindungen`); await speak('de');
      await invite('d', undefined, `${HOST}:${at.gut}`); await tap(t('remote.joinGo')); await compare('d', 'gültiges Zertifikat: gekoppelt über wss, gleiche Ziffern'); ok('und erst jetzt kam etwas bis zum Proxy', behind > 0, `${behind} Verbindungen`);
      await tap(/Pflanzplan zeichnen/, 30); await tap(/^Antwort 1$/); ok('Terminal über wss: Die Taste kommt drüben an', !!(await until(async () => (await js(`return w.d.ptys.get('t9').typed`)).includes('1'), 15))); snap('tls-terminal');
      sh(`am force-stop ${app}`); ok('App beendet: drüben ist die Verbindung weg', !!(await until(async () => !(await linked('d')), 60))); start(); ok('neu gestartet: über wss wieder verbunden', !!(await again('d'))); await board(); snap('tls-neustart');
      front.send(''); await sleep(500); await js(`w.r2.cut()`);
      for (const l of ['de', 'en']) { await speak(l); await board(); ok(`Zertifikat läuft bei bestehender Kopplung ab: Die Tafel sagt „${wrong(at.gut)}“`, !!(await find(wrong(at.gut), 40)) && !(await linked('d'))); snap(`tls-tafel-abgelaufen-${l}`); }
      await speak('de'); front.send(''); ok('erneuert: verbindet sich von selbst wieder', !!(await again('d', 120))); await sleep(1500); snap('tls-erneuert');
      // Ein Link mit http:// zu einem fremden Rechner. Die Daten darin sind erfunden.
      const paste = async (host) => { await board(); await tap(t('app.connect')); const no = await find(/^(Don.t allow|Nicht zulassen)$/, 3); if (no) { sh(`input tap ${no.x} ${no.y}`); await sleep(500); } await tap(t('remote.paste')); const f = seen().find((x) => /EditText/.test(x.cls)); sh(`input tap ${f.x} ${f.y}`); await sleep(500); await type(`${host}/koppeln#${Buffer.concat([Buffer.from([1]), randomBytes(80)]).toString('base64url')}`); await tap(t('remote.joinGo')); await sleep(4000); };
      await paste(`http://${HOST}:${listener.address().port}`); snap('klartext'); ok('Link mit http:// zu einem fremden Rechner: Dort kommt nur ein TLS-Handschlag an, nie Klartext', heard.length > 0 && heard.every((d) => d[0] === 0x16 && !/GET|Host:/.test(d.toString('latin1'))), `${heard.length} Versuche`);
      // example.org hat ein öffentlich gültiges Zertifikat und ist kein Proxy
      await paste('https://example.org'); ok('öffentlich gültiges Zertifikat wird angenommen, dort ist nur kein Proxy', !!(await find(t('remote.relayNotProxy', { host: 'example.org' }), 15))); snap('zertifikat-oeffentlich');
    } finally { lang = 'de'; sh(`cmd locale set-app-locales ${app} --locales de`); trust(null); front.disconnect(); listener.close(); gate.close(); }
  },
};

try {
  try { adb('uninstall', app); } catch { /* war nicht da */ }
  adb('install', '-r', '-t', path.join(root, `app/build/outputs/apk/${kind}/app-${kind}.apk`)); adb('logcat', '-c');
  // Ohne Bewegung: uiautomator liest nur, wenn das Bild ruht
  sh(`settings put global animator_duration_scale 0; settings put system font_scale 1.0; wm size reset; wm density reset; cmd uimode night no; cmd locale set-app-locales ${app} --locales de`);
  adb('reverse', `tcp:${port}`, `tcp:${port}`); start();
  // Erst mit der App vorn: Der Startbildschirm steht immer hochkant, und Android merkt sich dahinter die Drehung von vorhin
  await sleep(1500); sh('wm user-rotation lock 0'); await sleep(1500);
  const away = WIDE ? ['kamera', 'inhalt', 'hochladen', 'hintergrund', 'sperre', 'tls'] : ['geteilt']; if (!only.includes('film')) away.push('film');
  for (const [name, run] of Object.entries(parts)) if (!away.includes(name)) if (!only.length || only.includes(name) || name === 'koppeln' && only.some((x) => x !== 'tls')) { console.log(`-- ${name}`); try { await run(); } catch (e) { ok(`Abschnitt ${name} zu Ende gebracht`, false, `${e.message}; zuletzt getippt: ${trail.join(', ')}`); snap(`abbruch-${name}`); if (name === 'koppeln') break; } }
  const log = adb('logcat', '-d'); fs.writeFileSync(path.join(out, 'protokoll.txt'), log.split('\n').filter((l) => /werkbank|FATAL|AndroidRuntime|DEBUG   :/i.test(l)).join('\n'));
  ok('kein Absturz', !/Process: at\.ittrail\.werkbank\b|Fatal signal(?!.*SIGKILL).*werkbank/.test(log)); ok('weder Einladungen noch Zugangscodes im Protokoll des Geräts', ![...secrets].some((x) => log.includes(x)));
} finally { far.stdin.end(); page.close(); fs.rmSync(tmp, { recursive: true, force: true }); try { adb('reverse', '--remove-all'); } catch { /* schon weg */ } }
console.log(bad ? `${bad} Fehler` : 'alles in Ordnung'); process.exit(bad ? 1 : 0);
