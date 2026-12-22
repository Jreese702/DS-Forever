"""NO SENTENCE OF THE APP NAMES A BARE CONTROLLER BUTTON. The pictures follow Settings' Button glyphs; a player on PlayStation symbols still read
"press B to close the map" beside a circle. A sentence takes its button from Glyphs.say / Glyphs.name (CastSettings.kt), so it says B, Circle ...
as the pictures do, and its pattern ("Press %s to go back") is the key in es.json / fr.json.

  1. every text of the app's Kotlin sources, comments and log lines aside, read by a small lexer: none names a button (ALLOW: the few that may);
  2. every Glyphs.say pattern has as many %s as buttons, and stands in both language files with as many;
  3. Tr's own lookup, done here over the three glyph sets: each sentence is found in both languages by ITS pattern, nothing else's;
  4. no key of the language files names a button that a pattern now carries;
  5. the pressed looks: a strip button is kept and looked up under one key whatever set its glyph was named in.

    python -B tools/test_button_words.py
"""
import glob
import json
import os
import re
import sys

ROOT = os.path.normpath(os.path.join(os.path.dirname(os.path.abspath(__file__)), ".."))
SRC = ["companion/app/src/main/java", "dsforever/src/main/java", "app/src/main/java/com/jrees", "app/src/main/java/app/gamenative/ui/screen/wow"]
if hasattr(sys.stdout, "reconfigure"):
    sys.stdout.reconfigure(encoding="utf-8")
fails = passes = 0


def check(ok, name, got=''):
    global fails, passes
    print(('PASS ' if ok else 'FAIL ') + name + ((' -> ' + str(got)) if got != '' and not ok else ''))
    if ok:
        passes += 1
    else:
        fails += 1


HOLE = '\x01'                                                           # a ${...} in a text
LOGS = re.compile(r'^(Log\.\w+|println|error|require|check|mark|event|logEvent|line|append|IllegalStateException|\w*[lL]og\w*|Regex|toRegex|invoke'
                  r'|dlog|trace|optString|optInt|has|put|getString|isHeld|pressed|slotOf|hitOf)$')


def texts(src):
    """(line, text, the calls it stands in) of each string literal; comments skipped, code inside ${ } read on"""
    out, n = [], len(src)

    def string(i, line, calls):
        start, raw, b = line, src.startswith('"""', i), []
        i += 3 if raw else 1
        while i < n:
            ch = src[i]
            if raw and src.startswith('"""', i):
                i += 3
                while i < n and src[i] == '"':                          # (a raw text may end in a quote of its own)
                    i += 1
                break
            if not raw and ch == '"':
                i += 1
                break
            if ch == '\n':
                line += 1
            if not raw and ch == '\\':
                b.append(src[i:i + 2])
                i += 2
            elif src.startswith('${', i):
                i, line = code(i + 2, line, calls, True)
                b.append(HOLE)
            else:
                b.append(ch)
                i += 1
        out.append((start, ''.join(b), tuple(calls)))
        return i, line

    def code(i, line, calls, nested):
        calls, depth = list(calls), 0
        while i < n:
            c = src[i]
            if c == '\n':
                line += 1
                i += 1
            elif src.startswith('//', i):
                while i < n and src[i] != '\n':
                    i += 1
            elif src.startswith('/*', i):
                k, i = 1, i + 2
                while i < n and k:
                    if src.startswith('/*', i):
                        k, i = k + 1, i + 2
                    elif src.startswith('*/', i):
                        k, i = k - 1, i + 2
                    else:
                        line += src[i] == '\n'
                        i += 1
            elif c == '"':
                i, line = string(i, line, calls)
            elif c == "'":
                i = src.index("'", i + (3 if src[i + 1] == '\\' else 2)) + 1
            elif c == '(':
                m = re.search(r'([A-Za-z_][\w.]*)\??$', src[max(0, i - 60):i])
                calls.append(m.group(1) if m else '')
                i += 1
            elif c == ')':
                if calls:
                    calls.pop()
                i += 1
            elif c == '{':
                depth += 1
                i += 1
            elif c == '}':
                i += 1
                if nested and depth == 0:
                    return i, line
                depth -= 1
            else:
                i += 1
        return i, line

    code(0, 1, [], False)
    return out


NAMES = r"(?:[ABXY]|LB|RB|LT|RT|ZL|ZR|L[12]|R[12]|Select|Minus|Cross|Circle|Square|Triangle)"
BARE = re.compile(r"(?<![\w%$\\|./=\x01'~^\[-])" + NAMES + r"(?![\w|=%\]-])")
# "A" the article, not the button ("A new quest"), and "Select" the verb ("Select an item first")
ARTICLE = re.compile(r"(?:^|(?<=[.:!?] )|(?<=\\n)|(?<=\"))A (?!(?:picks|sends|acts|types|chooses|opens|closes|casts|saves|starts|yes|on|or|and|to|is|does|goes|adds|add)\b)(?=[a-z.%\x01])")
VERB = re.compile(r"(?:^|(?<=[.:!?] ))Select (?=(?:an?|the|your|one)\b)")
ALLOW = [                                                               # (file, the words): why
    (None, "Smart Y"),                                                  # a feature's name (the owner's)
    (None, "Start + Select + L2 + R2"),                                 # the start-up cancel hint, left alone
    ("Tr.kt", "Start + Select + L2 + R2 p"),
    ("CastSettings.kt", None),                                          # Glyphs itself
    ("GameLocator.kt", None), ("XServerScreen.kt", None), ("GameRegion.kt", None),      # a shell's Y, a drive's A:, a language code
    ("SafePath.kt", "Cathedral Square"),                                # a place
    ("CastView.kt", "ZL+ZR"),                                           # the layer labels until the settings are read (refreshSettings)
    ("TilePictures.kt", "A Threat Within"),                             # a quest
    ("WowClientDownloader.kt", None), ("CdnStream.kt", None), ("NetStall.kt", None),    # bytes
    ("CompanionHost.kt", "A on the row's swirl"), ("CompanionHost.kt", "Y on the Home disc"), ("CompanionHost.kt", "give-back B only"),   # log words
    ("HomePauseView.kt", "B / the hub"), ("HomePauseView.kt", "Game Menu: B"), ("PressLog.kt", None), ("HomeView.kt", "guard B"), ("SetupBridge.kt", "B on the Local start screen"),
]


def bare(name, text, calls):
    if any(LOGS.match(c.split('.')[-1]) or re.search(r'\bLog\.', c) for c in calls):
        return False
    if any((f is None or f == name) and (w is None or w in text) for f, w in ALLOW):
        return False
    t = VERB.sub('', ARTICLE.sub('', text))
    if not re.search(NAMES + r'\b.*\s|\s.*\b' + NAMES + r'|\+|/|\(', t):   # one word alone: a key, a verb on a button ("Select")
        return False
    return BARE.search(t) is not None


# the lexer and the rule themselves
probe = r'''
// "press B"  /* "press A" */
val a = "Press B to go back"; val c = '"'; val d = '\''
Log.i("T", "B closes ${if (x) "press X" else "ok"}")
say("Hold ${name("b")} Back"); say(if (x) "LB / RB move" else "A new quest"); t("Select an item first"); t("Select"); t("Pair  (A)")
val r = """ "Y: go" """
'''
got = [t for (ln, t, calls) in texts(probe) if bare("x.kt", t, calls)]
check(got == ["Press B to go back", "LB / RB move", "Pair  (A)", ' "Y: go" '], "0. the reader finds the sentences and leaves the rest", got)

files = sorted(set(f for d in SRC for f in glob.glob(os.path.join(ROOT, d, "**", "*.kt"), recursive=True)))
hits, says, seen = [], [], 0
for f in files:
    s = open(f, encoding="utf-8").read().replace('\r\n', '\n')
    name = os.path.basename(f)
    for (ln, t, calls) in texts(s):
        seen += 1
        if bare(name, t, calls):
            hits.append("%s:%d %s" % (name, ln, t[:140].replace(HOLE, '<>')))
    for m in re.finditer(r'(?:Glyphs\.say|padButton)\(', s):
        i, d, e = m.end(), 1, m.end()
        while d:
            d += {'(': 1, ')': -1}.get(s[e], 0) if not (s[e] in '()' and s[i:e].count('"') % 2) else 0
            e += 1
        says.append((name, s[i:e - 1]))
check(len(files) > 300 and seen > 20000, "1. the app's sources were read", (len(files), seen))
check(not hits, "1. no sentence names a bare button (%d texts)" % seen, "\n  " + "\n  ".join(hits))

I18N = {l: json.load(open(os.path.join(ROOT, "companion/app/src/main/assets/companion/i18n", l + ".json"), encoding="utf-8")) for l in ("es", "fr")}
ACT = ["a", "b", "x", "y", "lshoulder", "rshoulder", "ltrigger", "rtrigger", "select", "lstick", "rstick"]
SETS = [dict(zip(ACT, w.split(","))) for w in ("A,B,X,Y,L,R,ZL,ZR,Minus,L Stick,R Stick", "A,B,X,Y,LB,RB,LT,RT,View,L Stick,R Stick",
                                               "Cross,Circle,Square,Triangle,L1,R1,L2,R2,Share,L Stick,R Stick")]
CS = open(os.path.join(ROOT, SRC[0], "com/jrees/wowcompanion/CastSettings.kt"), encoding="utf-8").read()
TRANSLATED = set(re.findall(r'"([^"]+)"', re.search(r'val TRANSLATED = setOf\(([^)]*)\)', CS).group(1)))
# a name drawn alone goes through Tr (the Party mode preview's "View" = Vista): the sentences must say the same word
alone = sorted(set(w for s in SETS for w in s.values() for l in I18N if I18N[l]["plain"].get(w, w) != w) - TRANSLATED)
check(not alone, "2. a button's name with a translation has it in the sentences too", alone)
pats, odd = {}, []
for (name, args) in says:
    acts = [a for a in re.findall(r'"((?:[^"\\]|\\.)*)"', args) if a in ACT]
    ps = [p for p in re.findall(r'"((?:[^"\\]|\\.)*)"', args) if '%s' in p and p.strip() != '(%s)']
    for p in ps:
        if p.count('%s') != len(acts):
            odd.append((name, p, acts))
        if p != "%s + %s":                                              # only buttons: nothing to translate
            pats[p] = acts
pats["Test connection (%s)"] = ["x"]                                    # QualityView: TestView.TITLE + " (%s)"
pats["Stop speech on %s, Decline or close"] = ["b"]                     # ThirdPartyAddons.Option.title
pats["Left class radial (%s + %s)"] = ["lshoulder", "ltrigger"]         # SettingsTabs.Block
pats["Right class radial (%s + %s)"] = ["rshoulder", "rtrigger"]
check(len(pats) > 45 and not odd, "2. each pattern has its buttons (%d)" % len(pats), odd)
missing = [(l, p) for l in I18N for p in pats if I18N[l]["templates"].get(p, '').count('%s') != p.count('%s')]
check(not missing, "2. each pattern stands in es.json and fr.json, with its buttons", missing)
PLN = "WoW's Stance Bar is on %s: in a form, %s + buttons cast your form bar", "WoW's Possess Bar is on %s: with a pet, %s + buttons cast your pet bar"
short = [(l, p) for l in I18N for p in ("%s picks", "%s closes") if p in I18N[l]["templates"] or '%s' not in I18N[l]["plain"].get(p, '')]
check(not short, "2. two words alone are no template (they would match other lines): plain keys, filled after (SettingsPreview.button)", short)


def rx(k):
    return ''.join(["(.+?)".join(re.escape(x) for x in k.split('%s'))])


def look(l, s, comp={}):
    """Tr.look over the file: the plain words, then the templates, the longest first"""
    d = I18N[l]
    if s in d["plain"]:
        return s, d["plain"][s]
    if l not in comp:
        ks = sorted(d["templates"], key=lambda k: -sum(len(x) + 4 for x in k.split('%s')) - 5 * k.count('%s'))
        comp[l] = [(re.compile(rx(k), re.S), k) for k in ks]
    for r, k in comp[l]:
        m = r.fullmatch(s)
        if m:
            out = d["templates"][k]
            for g in m.groups():
                out = out.replace('%s', d["plain"].get(g, g) if g in TRANSLATED else g, 1)
            return k, out
    return None, s


def fill(p, words):
    for w in words:
        p = p.replace('%s', w, 1)
    return p


bad = []
for l in I18N:
    for names in SETS:
        def say(w, l=l):
            return I18N[l]["plain"].get(w, w) if w in TRANSLATED else w
        for p, acts in list(pats.items()):
            ws = [names[a] for a in acts]
            k, out = look(l, fill(p, ws))
            if k != p or out != fill(I18N[l]["templates"][p], [say(w) for w in ws]):
                bad.append((l, fill(p, ws), k, out))
        for p in PLN:
            for layer in (names["ltrigger"], names["rtrigger"], names["ltrigger"] + " + " + names["rtrigger"]):
                k, out = look(l, fill(p, [layer, layer]))
                if k != p or out != fill(I18N[l]["templates"][p], [layer, layer]):
                    bad.append((l, layer, k, out))
check(not bad, "3. each sentence is translated by its own pattern with all three glyph sets", bad[:6])
stolen = [(l, k, got) for l in I18N for k in I18N[l]["templates"] if k not in pats and k not in PLN
          for got in [look(l, fill(k, ["Qv7 w"] * k.count('%s')))[0]] if got in pats]
check(not stolen, "3. ... and takes no other line's words", stolen[:6])
print("   e.g.", look("es", "Press Circle to go back")[1], "|", look("fr", "Hold L2 to go Back. A tap casts it.")[1])

old = [(l, fill(p, [SETS[1][a] for a in acts])) for l in I18N for p, acts in pats.items() if fill(p, [SETS[1][a] for a in acts]) in I18N[l]["plain"]]
check(not old, "4. no fixed sentence is left in the language files for a pattern", old)

KT = {n: open(os.path.join(ROOT, SRC[0], "com/jrees/wowcompanion", n + ".kt"), encoding="utf-8").read() for n in
      ("InteractView", "QuestsView", "WorldMapRoomView", "PolestarPane", "QuestiePane", "CastSettings")}
stores = [(n, m.group(1)) for n, s in KT.items() for m in re.finditer(r'glyphHits\[([^\]]+)\] = ', s)
          if not re.fullmatch(r'"rev_[abxy]"|Glyphs\.key\(glyph\)|g', m.group(1))]
reads = [n for n, s in KT.items() if re.search(r'"PAD2" -> UiKit\.backGlyph\(\)', s)]
check(not stores and not reads and 'fun keyOfPad(k: String)' in KT["CastSettings"], "5. the pressed looks are kept and looked up under one key", (stores, reads))
print("%d passed, %d failed" % (passes, fails))
sys.exit(1 if fails else 0)
