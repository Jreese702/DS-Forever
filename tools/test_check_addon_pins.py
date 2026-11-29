"""tools/check_addon_pins.py, off-line (a fake GitHub; nothing is fetched): it reads every pin of ThirdPartyAddons.kt (the core and each
pack, its repo, its release track), picks the newest PLAIN release on each package's own track as the app does (no draft, no
prerelease, another track never, the asset named for the same version), says when the pinned release changed on GitHub, gives the
licence at the newest tag, and prints the exact pin lines for a newer one. Exit code 1 on any failure."""
import os
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE)
import check_addon_pins as cap      # noqa: E402

FAILS = []


def check(ok, what):
    print(("PASS " if ok else "FAIL ") + what)
    if not ok:
        FAILS.append(what)


text = open(cap.SRC, encoding="utf-8").read()
pins = {a["id"]: a for a in cap.parse_pins(text)}
check(set(pins) >= {"spoken", "polestar", "questtrail", "manners"}, "the registry's add-ons are read: %s" % sorted(pins))
pole = pins["polestar"]
check(pole["repo"] == "fitzforge/polestar" and pole["version"] == "0.4.3.1", "Polestar's repo and version")
check(len(pole["pkgs"]) == 1 and pole["pkgs"][0]["tag"] == "v0.4.3.1" and pole["pkgs"][0]["bytes"] == 95176554
      and pole["pkgs"][0]["follow"] == ("v", "Polestar-"), "Polestar's pin and track: %s" % pole["pkgs"])
sp = pins["spoken"]
check([p["key"] for p in sp["pkgs"]] == ["core", "quests", "places", "readables", "bosses"], "Spoken's core and packs, each its key: %s"
      % [p["key"] for p in sp["pkgs"]])
check(sp["pkgs"][1]["follow"] == ("quests-audio/v", "SpokenQuestsAudioAll-"), "a pack's own track")
check(pins["manners"]["repo"] == "fpsacha/Manners" and pins["manners"]["pkgs"][0]["follow"] == ("v", "Manners-v"), "Manners from its GitHub")
qt = pins["questtrail"]["pkgs"][0]
check(qt["url"] and qt["follow"] is None, "QuestTrail: a CurseForge pin, no track")

pin = pole["pkgs"][0]


def rel(tag, asset, size=1000, sha="b" * 64, pre=False, draft=False, by="fitzforge"):
    return {"tag_name": tag, "prerelease": pre, "draft": draft, "published_at": "2026-11-28T10:00:00Z",
            "assets": [{"name": asset, "size": size, "digest": ("sha256:" + sha) if sha else None, "uploader": {"login": by}}]}


RELS = {
    "/repos/fitzforge/polestar/releases?per_page=100": [
        rel("v0.5.0-beta.1", "Polestar-0.5.0-beta.1.zip", pre=True),
        rel("v0.4.9", "Polestar-0.4.9.zip", draft=True),
        rel("client-v9.0", "Polestar-9.0.zip"),
        rel("v0.4.10", "Polestar-0.4.10.zip", size=96000000, sha="c" * 64),
        rel("v0.4.4", "Polestar-0.4.4.zip"),
        rel("v0.4.3.1", "Polestar-0.4.3.1.zip", size=pin["bytes"], sha=pin["sha256"]),
    ],
    "/repos/fitzforge/polestar/license?ref=v0.4.10": {"license": {"spdx_id": "NOASSERTION"}, "path": "LICENSE"},
    # Spoken: nothing newer; its core's pinned asset edited on GitHub (another digest)
    "/repos/rusty-key/spoken-wow/releases?per_page=100": [
        rel(p["tag"], p["asset"], size=p["bytes"], sha=(p["sha256"] if p["key"] != "core" else "d" * 64), by="rusty-key") for p in sp["pkgs"]],
    "/repos/fpsacha/Manners/releases?per_page=100": [],
}
calls = []


def fake(path):
    calls.append(path)
    if "/license?" in path:
        return RELS.get(path, {"license": {"spdx_id": "MIT"}, "path": "LICENSE"})
    return RELS.get(path)


rows = cap.check(text, fake)
by = {(r["id"], r["key"]): r for r in rows}
r = by[("polestar", "core")]
check(r["newest"]["version"] == "0.4.10", "the newest plain release on the track, numbers not text (0.4.10 > 0.4.9 draft, beta, other track): %s"
      % r["newest"])
check(r["state"].startswith("NEWER: 0.4.10"), "a newer one is said: " + r["state"])
check(r["lines"] == ['Pkg("v0.4.10", "Polestar-0.4.10.zip", 96_000_000L, "%s",' % ("c" * 64), 'version = "0.4.10"'],
      "the exact pin lines: %s" % r["lines"])
check(r["pin_check"] == "ok", "the pinned release still as pinned")
check(r["license"].startswith("NOASSERTION"), "the licence at the newest tag: " + r["license"])
s = by[("spoken", "core")]
check(s["state"] == "up to date", "Spoken: nothing newer: " + s["state"])
check(s["pin_check"].startswith("CHANGED on GitHub"), "a pinned asset edited on GitHub is said: " + s["pin_check"])
check(by[("spoken", "quests")]["pin_check"] == "ok", "a pack's pin checked against its own release")
check(by[("manners", "core")]["state"] == "no release on the track", "nothing on GitHub: said")
check(by[("questtrail", "core")]["state"].startswith("pinned only"), "QuestTrail: pinned only, never looked up")
check(sum(1 for c in calls if c.endswith("releases?per_page=100")) == 3, "one releases call per repo: %s" % calls)
check(all(c.startswith("/repos/") for c in calls), "only GitHub's read API paths")
out = cap.report(rows)
check("1 package(s) with a newer release" in out and "Polestar  pin v0.4.3.1" in out, "the report's lines")
print("\n%d failure(s)" % len(FAILS))
sys.exit(1 if FAILS else 0)
