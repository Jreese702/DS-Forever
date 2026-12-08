"""tools/typing_words.txt -> companion/.../TypingDict.kt (the keyboard's own word list; fix/autocorrect-spaces).
Sections: tier 1..3 (the most used first), every other general section after them, "World of Warcraft words", "chat slang".
Run from anywhere: python tools/gen_typing_dict.py"""
import os, re, sys
ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
src = os.path.join(ROOT, 'tools', 'typing_words.txt')
head = os.path.join(ROOT, 'tools', 'typing_dict_head.kt.txt')
out = os.path.join(ROOT, 'companion', 'app', 'src', 'main', 'java', 'com', 'jrees', 'wowcompanion', 'TypingDict.kt')
secs = []; cur = None
for line in open(src, encoding='utf-8'):
    line = line.strip()
    if not line: continue
    if line.startswith('#'):
        cur = [line[1:].strip(), []]; secs.append(cur); continue
    cur[1].extend(line.lower().split())
def kind(title):
    t = title.lower()
    if t.startswith('tier 1'): return 't1'
    if t.startswith('tier 2'): return 't2'
    if t.startswith('tier 3'): return 't3'
    if t.startswith('world of warcraft'): return 'wow'
    if t.startswith('chat slang'): return 'slang'
    if t.startswith('known only'): return 'known'
    return 't4'
order = {'t1': [], 't2': [], 't3': [], 't4': [], 'wow': [], 'slang': [], 'known': []}
for title, ws in secs: order[kind(title)].extend(ws)
seen = set(); ranked = []; bounds = {}
for k in ('t1', 't2', 't3', 't4'):
    for w in order[k]:
        if not re.fullmatch(r"[a-z]+", w): continue
        if w in seen: continue
        seen.add(w); ranked.append(w)
    bounds[k] = len(ranked)
wow = []
for w in order['wow']:
    if re.fullmatch(r"[a-z]+", w) and w not in seen and w not in wow: wow.append(w)
slang = []
for w in order['slang'] + [w for w in order['wow'] if not re.fullmatch(r"[a-z]+", w)] + [w for k in ('t1','t2','t3','t4') for w in order[k] if not re.fullmatch(r"[a-z]+", w)]:
    if w not in slang: slang.append(w)
kn = []
ks = set(slang)
for w in order['known']:
    if w not in seen and w not in wow and w not in ks: kn.append(w); ks.add(w)
for bad in ('noone', 'alot', 'thankyou', 'higuys', 'infact', 'atleast', 'aswell', 'eachother', 'incase', 'everytime', 'lfgroup'):
    assert bad not in seen and bad not in wow and bad not in slang and bad not in kn, bad
def chunks(ws, n=1800):
    for i in range(0, len(ws), n): yield ' '.join(ws[i:i+n])
def kstr(name, ws):
    parts = list(chunks(ws))
    lines = []
    for i, p in enumerate(parts):
        assert len(p.encode()) < 60000
        lines.append(f'    private const val {name}{i} = "{p}"')
    return lines, ' + " " + '.join(f'{name}{i}' for i in range(len(parts)))
L = []
gl, gexpr = kstr('G', ranked); wl, wexpr = kstr('W', wow); sl, sexpr = kstr('S', slang); kl, kexpr = kstr('K', kn or ['-'])
print(len(ranked), bounds, len(wow), len(slang), len(kn))
body = open(head, encoding='utf-8').read()
body = body.replace('@COMMON@', str(bounds['t2'])).replace('@GENERAL@', str(bounds['t3']))
body = body.replace('@GEXPR@', gexpr).replace('@WEXPR@', wexpr).replace('@SEXPR@', sexpr)
body = body.replace('@KEXPR@', kexpr).replace('@CONSTS@', '\n'.join(gl + wl + sl + kl))
open(out, 'w', encoding='utf-8', newline='\n').write(body)
