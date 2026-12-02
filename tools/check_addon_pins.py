#!/usr/bin/env python3
"""
check_addon_pins.py - a release-time helper (the user, 2026-11-29: "whenever I publish a new release I want to be checking for the
newest versions to push with the app for testing").

Lists each pinned third-party add-on package of ThirdPartyAddons.kt (Polestar, Spoken and its packs, Manners, Forever Loot
Sparkles: every package with a
GitHub release track) against its project's newest PLAIN GitHub release on the same track (no draft, no prerelease): the version,
the asset's size, GitHub's own sha256 digest and the licence at that tag. Where a newer one is out it prints the exact pin lines to
put into ThirdPartyAddons.kt (and the notices to update). It also checks that the pinned release still has the pinned size and
digest (GitHub releases can be edited).

READ-ONLY: GitHub's REST API only (release lists and the licence endpoint); nothing is downloaded, nothing is written. A token in
GITHUB_TOKEN (optional) raises GitHub's limit of 60 calls an hour; it is only ever sent to api.github.com.

    python tools/check_addon_pins.py            # the report
    python tools/check_addon_pins.py --json     # the same as JSON

A CurseForge pin (QuestTrail: no release API) is listed as "pinned only".

A PRERELEASE PIN (Forever Smart Graphics was pinned at v1.1.0-beta.3 2026-12-01 - 12-02, now its plain v1.1.0): its version orders below the same plain version
(1.1.0 is newer than 1.1.0-beta.3, as ThirdPartyAddons.compareVersions); a newer plain release is NEWER as for any pin, and while
none is out a newer prerelease on the same track (beta.4, 1.2.0-beta.1) is reported as NEWER PRERELEASE with its pin lines (the app
itself only ever notices plain releases).
"""
import json
import os
import re
import sys
import urllib.error
import urllib.parse
import urllib.request

HERE = os.path.dirname(os.path.abspath(__file__))
SRC = os.path.join(HERE, "..", "companion", "app", "src", "main", "java", "com", "jrees", "wowcompanion", "ThirdPartyAddons.kt")
API = "https://api.github.com"
V = r"(\d+(?:\.\d+)*)"
# a prerelease suffix as the app reads one ("-beta.3", "-rc1"): ThirdPartyAddons.versionOf / compareVersions
PRE = r"(?:-(?:alpha|beta|rc)\.?\d+)"


def parse_pins(text):
    """every Addon(...) of the registry: id, title, repo, version, its packages (key, tag, asset, bytes, sha256, follow prefixes)"""
    out = []
    for m in re.finditer(r'val (\w+) = Addon\(', text):
        start = m.end()
        nxt = re.search(r'\n    (?:val|var|/\*\*) ', text[start:])
        body = text[start:start + nxt.start()] if nxt else text[start:]
        g = lambda k: (re.search(k + r'\s*=\s*"([^"]*)"', body) or [None, None])[1]
        addon = {"name": m.group(1), "id": g("id"), "title": g("title"), "repo": g("repo") or "", "version": g("version"), "held": g("held"), "pkgs": []}
        # each Pkg( with the Module id before it (none = the core) and its follow("tag prefix", "asset prefix") after it
        pk = list(re.finditer(r'Pkg\("([^"]+)",\s*"([^"]+)",\s*([\d_]+)L,\s*"([0-9a-f]{64})"', body))
        for i, p in enumerate(pk):
            seg = body[p.end():pk[i + 1].start() if i + 1 < len(pk) else len(body)]
            before = body[:p.start()]
            mod = list(re.finditer(r'Module\("(\w+)",\s*"([^"]+)"', before))
            key = mod[-1].group(1) if mod and (not pk[:i] or mod[-1].start() > pk[i - 1].start()) else "core"
            fo = re.search(r'follow\s*=\s*follow\("([^"]*)",\s*"([^"]*)"(?:,\s*"([^"]*)")?\)', seg)
            url = re.search(r'url\s*=\s*"([^"]+)"', seg)
            addon["pkgs"].append({"key": key, "tag": p.group(1), "asset": p.group(2), "bytes": int(p.group(3).replace("_", "")),
                                  "sha256": p.group(4), "follow": (fo.group(1), fo.group(2)) if fo else None,
                                  "suffix": (fo.group(3) or ".zip") if fo else None,
                                  "url": url.group(1) if url else None})
        out.append(addon)
    return out


def vkey(v):
    """a version's order: its numbers (padded, so 1.0 = 1.0.0), then a prerelease below its plain version (alpha < beta < rc, then
    the prerelease's number)"""
    m = re.search(r"-(alpha|beta|rc)\.?(\d+)$", v)
    base = v[:m.start()] if m else v
    nums = [int(x) for x in re.findall(r"\d+", base)]
    nums += [0] * (8 - len(nums))
    pre = (["alpha", "beta", "rc"].index(m.group(1)), int(m.group(2))) if m else (3, 0)
    return nums + list(pre)


def version_of(tag):
    """the version in a tag, as ThirdPartyAddons.versionOf: its last run of numbers, with a prerelease suffix ("v1.1.0-beta.3")"""
    found = re.findall(r"\d+(?:\.\d+)*" + PRE + "?", tag)
    return found[-1] if found else tag


def newest(rels, tag_prefix, asset_prefix, asset_suffix=".zip", pre=False):
    """the newest plain release on the track (tag "<prefix><version>", asset "<prefix><version><suffix>": ".zip", Forever Loot
    Sparkles' "-forever.zip"), as ThirdPartyAddons.newest picks; [pre] = prereleases on the same track too (a prerelease pin)"""
    ver = "(" + V[1:-1] + (PRE + "?" if pre else "") + ")"
    tr = re.compile(re.escape(tag_prefix) + ver + r"$")
    ar = re.compile(re.escape(asset_prefix) + ver + re.escape(asset_suffix) + r"$")
    best = None
    for r in rels:
        if r.get("draft") or (r.get("prerelease") and not pre):
            continue
        m = tr.match(r.get("tag_name") or "")
        if not m:
            continue
        v = m.group(1)
        for a in r.get("assets") or []:
            am = ar.match(a.get("name") or "")
            if am and am.group(1) == v:
                sha = (a.get("digest") or "").replace("sha256:", "").lower()
                cand = {"version": v, "tag": r["tag_name"], "asset": a["name"], "bytes": a.get("size") or 0, "sha256": sha,
                        "published": r.get("published_at") or "", "by": (a.get("uploader") or {}).get("login") or ""}
                if best is None or vkey(v) > vkey(best["version"]):
                    best = cand
                break
    return best


def asset_of(rels, tag, asset):
    for r in rels:
        if r.get("tag_name") == tag:
            for a in r.get("assets") or []:
                if a.get("name") == asset:
                    return a
    return None


def github(path):
    """one GET of GitHub's REST API (read-only); None on 404"""
    req = urllib.request.Request(API + path, headers={"Accept": "application/vnd.github+json", "User-Agent": "dsf-check-addon-pins"})
    tok = os.environ.get("GITHUB_TOKEN")
    if tok:
        req.add_header("Authorization", "Bearer " + tok)
    try:
        with urllib.request.urlopen(req, timeout=30) as r:
            return json.loads(r.read().decode("utf-8"))
    except urllib.error.HTTPError as e:
        if e.code == 404:
            return None
        raise


def kt_num(n):
    s = str(n)
    parts = []
    while s:
        parts.insert(0, s[-3:])
        s = s[:-3]
    return "_".join(parts) + "L"


def check(text, get=github):
    """the report's rows: one per GitHub package (and one per CDN pin), each with the pin, the newest, the licence and the lines"""
    rows = []
    cache = {}
    for a in parse_pins(text):
        for p in a["pkgs"]:
            row = {"addon": a["title"], "id": a["id"], "key": p["key"], "pin": p, "repo": a["repo"]}
            rows.append(row)
            if not a["repo"] or p["url"] or not p["follow"]:
                row["state"] = "pinned only (no GitHub release track)"
                continue
            if a["repo"] not in cache:
                cache[a["repo"]] = get("/repos/%s/releases?per_page=100" % a["repo"]) or []
            rels = cache[a["repo"]]
            pa = asset_of(rels, p["tag"], p["asset"])
            if pa is None:
                # older than the list's newest 100: its own release by tag
                one = get("/repos/%s/releases/tags/%s" % (a["repo"], urllib.parse.quote(p["tag"], safe="")))
                pa = asset_of([one], p["tag"], p["asset"]) if one else None
            if pa is None:
                row["pin_check"] = "the pinned release or asset is not on GitHub any more"
            else:
                d = (pa.get("digest") or "").replace("sha256:", "").lower()
                row["pin_check"] = "ok" if (pa.get("size") == p["bytes"] and d == p["sha256"]) else \
                    "CHANGED on GitHub: size %s, digest %s (pinned %s, %s)" % (pa.get("size"), d or "none", p["bytes"], p["sha256"])
            n = newest(rels, p["follow"][0], p["follow"][1], p["suffix"])
            pin_v = version_of(p["tag"])
            pre_n = None
            if re.search(PRE + "$", pin_v) and not (n and vkey(n["version"]) > vkey(pin_v)):
                # a prerelease pin with no newer plain release: a newer prerelease on its track is said too
                pre_n = newest(rels, p["follow"][0], p["follow"][1], p["suffix"], pre=True)
                if pre_n and vkey(pre_n["version"]) > vkey(pin_v):
                    n = pre_n
                else:
                    pre_n = None
            row["newest"] = n
            if n is None:
                row["state"] = "no release on the track"
                continue
            lic = get("/repos/%s/license?ref=%s" % (a["repo"], urllib.parse.quote(n["tag"], safe=""))) or {}
            row["license"] = ((lic.get("license") or {}).get("spdx_id") or "none") + (" (%s)" % lic.get("path") if lic.get("path") else "")
            if vkey(n["version"]) > vkey(pin_v) and a["held"]:
                # the user keeps this add-on on its pin for good (Spoken, 2026-11-30: newer versions bring new AI voices)
                row["state"] = "HELD on the pin by the user (%s); newer on GitHub: %s, do not bump" % (a["held"], n["version"])
            elif vkey(n["version"]) > vkey(pin_v):
                row["state"] = ("NEWER PRERELEASE: %s" if pre_n else "NEWER: %s") % n["version"]
                if not re.fullmatch("[0-9a-f]{64}", n["sha256"] or ""):
                    row["state"] += " (no GitHub digest: download and hash it yourself before pinning)"
                row["lines"] = ['Pkg("%s", "%s", %s, "%s",' % (n["tag"], n["asset"], kt_num(n["bytes"]), n["sha256"])]
                if p["key"] == "core":
                    row["lines"].append('version = "%s"' % n["version"])
            else:
                row["state"] = "up to date"
    return rows


def report(rows):
    out = []
    for r in rows:
        p = r["pin"]
        name = r["addon"] + ("" if r["key"] == "core" else " " + r["key"])
        out.append("%s  pin %s  %s B  %s" % (name, p["tag"], format(p["bytes"], ","), p["sha256"]))
        if "pin_check" in r:
            out.append("    pinned release on GitHub: %s" % r["pin_check"])
        n = r.get("newest")
        if n:
            out.append("    newest: %s (%s)  %s  %s B  sha256 %s  published %s by %s" % (
                n["version"], n["tag"], n["asset"], format(n["bytes"], ","), n["sha256"] or "NONE", n["published"][:10], n["by"] or "?"))
            out.append("    licence at %s: %s" % (n["tag"], r.get("license", "?")))
        out.append("    -> %s" % r["state"])
        for l in r.get("lines", []):
            out.append("       " + l)
    newer = [r for r in rows if r["state"].startswith("NEWER")]
    out.append("")
    out.append("%d package(s) with a newer release." % len(newer) + (
        " Update ThirdPartyAddons.kt's pins (and its tests' sizes), then RELEASE_NOTICES.md / SOURCE_PROVENANCE.md / "
        "THIRD_PARTY_NOTICES (versions, sha256, licences) and the app's copies; re-run tools/test_polestar_tab.py's pin guard on a new "
        "Polestar source." if newer else ""))
    return "\n".join(out)


def main(argv):
    text = open(SRC, encoding="utf-8").read()
    rows = check(text)
    if "--json" in argv:
        print(json.dumps(rows, indent=1))
    else:
        print(report(rows))
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
