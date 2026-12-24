"""
Baut res/font/terminal_symbols.ttf: Zeichen, die Cascadia Mono fehlen und die Android sonst bunt oder gar nicht zeichnet (✳ ⏺ ⎿ ⏸ ⏵).
Emoji, die von sich aus bunt sind, bleiben draußen, die kommen vom System.

  pip install fonttools
  python symbole.py <Ordner mit CascadiaMono.ttf, NotoSansSymbols2-Regular.ttf, NotoSansSymbols-Regular.ttf, NotoSansMath-Regular.ttf, emoji-data.txt> <Ziel>

Die Noto-Schriften stammen von notofonts.github.io (OFL 1.1), emoji-data.txt von unicode.org/Public/16.0.0/ucd/emoji.
"""
import os
import subprocess
import sys

from fontTools.merge import Merger
from fontTools.ttLib import TTFont

source, target = sys.argv[1:3]
path = lambda name: os.path.join(source, name)
chars = lambda name: set(TTFont(path(name)).getBestCmap())

colourful = set()
for line in open(path('emoji-data.txt'), encoding='utf-8'):
    parts = [p.strip() for p in line.split('#')[0].split(';')]
    if len(parts) == 2 and parts[1] == 'Emoji_Presentation':
        first, _, last = parts[0].partition('..')
        colourful |= set(range(int(first, 16), int(last or first, 16) + 1))

blocks = [(0x2139, 0x213A), (0x2190, 0x2200), (0x2300, 0x2400), (0x2460, 0x2500), (0x25A0, 0x27C0), (0x27F0, 0x2800), (0x2900, 0x2980), (0x2B00, 0x2C00)]
need = {c for a, b in blocks for c in range(a, b)} - colourful - chars('CascadiaMono.ttf')
parts = []
for name in ('NotoSansSymbols2-Regular.ttf', 'NotoSansSymbols-Regular.ttf', 'NotoSansMath-Regular.ttf'):
    take = need & chars(name)
    need -= take
    parts.append(f'{target}.{len(parts)}')
    subprocess.run([sys.executable, '-m', 'fontTools.subset', path(name), '--unicodes=' + ','.join(f'{c:x}' for c in take),
                    '--no-hinting', '--layout-features=', '--drop-tables+=GSUB,GPOS,GDEF,MATH,BASE,vhea,vmtx,VORG,STAT', '--output-file=' + parts[-1]], check=True)
    print(name, len(take))
font = Merger().merge(parts)
for record in font['name'].names:
    if record.nameID in (1, 3, 4, 16):
        record.string = 'Werkbank Terminal Symbols'
    if record.nameID == 6:
        record.string = 'WerkbankTerminalSymbols'
font.save(target)
for part in parts:
    os.remove(part)
print(os.path.getsize(target), 'Bytes, es fehlen', len(need), 'fehlt von den wichtigen:', [c for c in '✳✢✶✻✽⏺⎿⏵⏸☐☒☑✔✗✘★☆↳⎇⌘⌥⇧↵⚠ℹ⚙✎✏➜➤' if ord(c) in need])
