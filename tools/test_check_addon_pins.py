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
fls = pins.get("foreverlootsparkles") or {"repo": None, "pkgs": [{}]}
check(fls["repo"] == "svengabr/ForeverLootSparkles" and fls["pkgs"][0].get("tag") == "v2.1.0"
      and fls["pkgs"][0].get("bytes") == 27113 and fls["pkgs"][0].get("follow") == ("v", "ForeverLootSparkles-v")
      and fls["pkgs"][0].get("suffix") == "-forever.zip", "Forever Loot Sparkles from its GitHub, its zips' own suffix: %s" % fls["pkgs"])
check(all(p.get("suffix") == ".zip" for a in pins.values() for p in a["pkgs"] if a["id"] != "foreverlootsparkles" and p["follow"]),
      "every other track ends .zip")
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
    # Forever Loot Sparkles: a newer 2.2.0 by its own zip name; a zip without the suffix and a prerelease are not its track
    "/repos/svengabr/ForeverLootSparkles/releases?per_page=100": [
        rel("v2.3.0", "ForeverLootSparkles-v2.3.0.zip", by="svengabr"),
        rel("v2.2.1-beta.1", "ForeverLootSparkles-v2.2.1-beta.1-forever.zip", pre=True, by="svengabr"),
        rel("v2.2.0", "ForeverLootSparkles-v2.2.0-forever.zip", size=28000, sha="e" * 64, by="svengabr"),
        rel("v2.1.0", "ForeverLootSparkles-v2.1.0-forever.zip", size=27113,
            sha="84feef6c7096fce387880bad14c3ba8ede5b8882e4d90de076bd2287629d06af", by="svengabr"),
    ],
    "/repos/svengabr/ForeverLootSparkles/license?ref=v2.2.0": {"license": {"spdx_id": "GPL-3.0"}, "path": "LICENSE"},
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
f = by.get(("foreverlootsparkles", "core"), {})
check(f.get("pin_check") == "ok" and f.get("state", "").startswith("NEWER: 2.2.0"), "Forever Loot Sparkles: its pin ok, 2.2.0 by its own "
      "zip name (not 2.3.0's plain .zip, not the beta): %s / %s" % (f.get("pin_check"), f.get("state")))
check(f.get("lines", [None])[0] == 'Pkg("v2.2.0", "ForeverLootSparkles-v2.2.0-forever.zip", 28_000L, "%s",' % ("e" * 64),
      "its pin lines: %s" % f.get("lines"))
check(f.get("license", "").startswith("GPL-3.0"), "its licence at the newest tag: %s" % f.get("license"))
check(sum(1 for c in calls if c.endswith("releases?per_page=100")) == 4, "one releases call per repo: %s" % calls)
check(all(c.startswith("/repos/") for c in calls), "only GitHub's read API paths")
out = cap.report(rows)
check("2 package(s) with a newer release" in out and "Polestar  pin v0.4.3.1" in out, "the report's lines")
# HELD (the user, 2026-11-30: Spoken's newer versions bring new AI voices): a newer Spoken is said as HELD, never as lines to bump
check(bool(sp.get("held")), "Spoken is held: %s" % sp.get("held"))
RELS["/repos/rusty-key/spoken-wow/releases?per_page=100"] = [rel("spoken/v3.14.0", "Spoken-3.14.0.zip", by="rusty-key")] + [
    rel(p["tag"], p["asset"], size=p["bytes"], sha=p["sha256"], by="rusty-key") for p in sp["pkgs"]]
h = {(r["id"], r["key"]): r for r in cap.check(text, fake)}[("spoken", "core")]
check(h["state"].startswith("HELD") and "3.14.0" in h["state"] and "lines" not in h, "a newer Spoken is HELD, no pin lines: %s" % h)
print("\n%d failure(s)" % len(FAILS))
sys.exit(1 if FAILS else 0)
