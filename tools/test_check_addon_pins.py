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
check(pole["repo"] == "fitzforge/polestar" and pole["version"] == "0.5.0.3", "Polestar's repo and version")
check(len(pole["pkgs"]) == 1 and pole["pkgs"][0]["tag"] == "v0.5.0.3" and pole["pkgs"][0]["bytes"] == 117752571
      and pole["pkgs"][0]["follow"] == ("v", "Polestar-"), "Polestar's pin and track: %s" % pole["pkgs"])
sp = pins["spoken"]
check([p["key"] for p in sp["pkgs"]] == ["core", "quests", "places", "readables", "bosses"], "Spoken's core and packs, each its key: %s"
      % [p["key"] for p in sp["pkgs"]])
check(sp["pkgs"][1]["follow"] == ("quests-audio/v", "SpokenQuestsAudioAll-"), "a pack's own track")
check(pins["manners"]["repo"] == "fpsacha/Manners" and pins["manners"]["pkgs"][0]["follow"] == ("v", "Manners-v"), "Manners from its GitHub")
fls = pins.get("foreverlootsparkles") or {"repo": None, "pkgs": [{}]}
check(fls["repo"] == "svengabr/ForeverLootSparkles" and fls["pkgs"][0].get("tag") == "v2.2.0"
      and fls["pkgs"][0].get("bytes") == 28288 and fls["pkgs"][0].get("follow") == ("v", "ForeverLootSparkles-v")
      and fls["pkgs"][0].get("suffix") == "-forever.zip", "Forever Loot Sparkles from its GitHub, its zips' own suffix: %s" % fls["pkgs"])
check(all(p.get("suffix") == ".zip" for a in pins.values() for p in a["pkgs"] if a["id"] != "foreverlootsparkles" and p["follow"]),
      "every other track ends .zip")
# Forever Smart Graphics (the owner, 2026-12-01; its plain v1.1.0 since 2026-12-02, v1.1.1 since 2026-12-13): its own GitHub releases, plain .zip names
fsg = pins.get("foreversmartgraphics") or {"repo": None, "pkgs": [{}]}
FSG_SHA = "bf4394cf607390c0fb35afa887c43a269f90572488d501c4242026346801d505"
FSG_B3_SHA = "da3061c9e96e426b2348270a89e9c3805df9f665d8ffb71a688a10836eb68b1d"
check(fsg["repo"] == "racha/forever-smart-graphics" and fsg["version"] == "1.1.1" and fsg["pkgs"][0].get("tag") == "v1.1.1"
      and fsg["pkgs"][0].get("asset") == "ForeverSmartGraphics-v1.1.1.zip" and fsg["pkgs"][0].get("bytes") == 223284
      and fsg["pkgs"][0].get("sha256") == FSG_SHA and fsg["pkgs"][0].get("follow") == ("v", "ForeverSmartGraphics-v")
      and fsg["pkgs"][0].get("suffix") == ".zip", "Forever Smart Graphics' pin and track: %s" % fsg["pkgs"])
# LevelSmith (feat/levelsmith, PR 668 rebased by us; 1.13.0 since 2026-12-09, 1.17.2 since 2026-12-21, 1.21.2 since 2026-12-23): bare tags, its DS Forever zip
ls = pins.get("levelsmith") or {"repo": None, "pkgs": [{}]}
LS_SHA = "b1300cf41da8b59f9c8e63c47d5cab5a73d448c2f69912db38f059db0b175775"
check(ls["repo"] == "tsnider92/LevelSmith" and ls["pkgs"][0].get("tag") == "1.21.2"
      and ls["pkgs"][0].get("asset") == "LevelSmith-DSForever-1.21.2.zip" and ls["pkgs"][0].get("bytes") == 152984
      and ls["pkgs"][0].get("sha256") == LS_SHA, "LevelSmith's pin: %s" % ls["pkgs"])
# a prerelease orders below its plain version; numbers padded (1.0 = 1.0.0)
check(cap.vkey("1.1.0") > cap.vkey("1.1.0-beta.3") > cap.vkey("1.0.9") and cap.vkey("1.1.0-beta.4") > cap.vkey("1.1.0-beta.3")
      and cap.vkey("1.1.0-rc1") > cap.vkey("1.1.0-beta.9") and cap.vkey("1.0") == cap.vkey("1.0.0") and cap.vkey("0.4.10") > cap.vkey("0.4.9"),
      "version order with prereleases")
check(cap.version_of("v1.1.0-beta.3") == "1.1.0-beta.3" and cap.version_of("spoken/v3.13.2") == "3.13.2"
      and cap.version_of("quests-audio/v2.5.0") == "2.5.0", "the version in a tag")
qt = pins["questtrail"]["pkgs"][0]
check(qt["url"] and qt["follow"] is None, "QuestTrail: a CurseForge pin, no track")

pin = pole["pkgs"][0]


def rel(tag, asset, size=1000, sha="b" * 64, pre=False, draft=False, by="fitzforge"):
    return {"tag_name": tag, "prerelease": pre, "draft": draft, "published_at": "2026-11-28T10:00:00Z",
            "assets": [{"name": asset, "size": size, "digest": ("sha256:" + sha) if sha else None, "uploader": {"login": by}}]}


RELS = {
    "/repos/fitzforge/polestar/releases?per_page=100": [
        rel("v0.5.1-beta.1", "Polestar-0.5.1-beta.1.zip", pre=True),
        rel("v0.5.0.9", "Polestar-0.5.0.9.zip", draft=True),
        rel("client-v9.0", "Polestar-9.0.zip"),
        rel("v0.5.0.10", "Polestar-0.5.0.10.zip", size=96000000, sha="c" * 64),
        rel("v0.4.5.2", "Polestar-0.4.5.2.zip"),
        rel("v0.5.0.3", "Polestar-0.5.0.3.zip", size=pin["bytes"], sha=pin["sha256"]),
    ],
    "/repos/fitzforge/polestar/license?ref=v0.5.0.10": {"license": {"spdx_id": "NOASSERTION"}, "path": "LICENSE"},
    # Spoken: nothing newer; its core's pinned asset edited on GitHub (another digest)
    "/repos/rusty-key/spoken-wow/releases?per_page=100": [
        rel(p["tag"], p["asset"], size=p["bytes"], sha=(p["sha256"] if p["key"] != "core" else "d" * 64), by="rusty-key") for p in sp["pkgs"]],
    "/repos/fpsacha/Manners/releases?per_page=100": [],
    # Forever Loot Sparkles: a newer 2.3.0 by its own zip name; a zip without the suffix and a prerelease are not its track
    "/repos/svengabr/ForeverLootSparkles/releases?per_page=100": [
        rel("v2.4.0", "ForeverLootSparkles-v2.4.0.zip", by="svengabr"),
        rel("v2.3.1-beta.1", "ForeverLootSparkles-v2.3.1-beta.1-forever.zip", pre=True, by="svengabr"),
        rel("v2.3.0", "ForeverLootSparkles-v2.3.0-forever.zip", size=29000, sha="e" * 64, by="svengabr"),
        rel("v2.2.0", "ForeverLootSparkles-v2.2.0-forever.zip", size=28288,
            sha="b546e46b0bc1c70c6bfd506678f1ac7e82fe1be8814e0aeba9d06d7fac437aec", by="svengabr"),
    ],
    "/repos/svengabr/ForeverLootSparkles/license?ref=v2.3.0": {"license": {"spdx_id": "GPL-3.0"}, "path": "LICENSE"},
    # Forever Smart Graphics: its plain pin, a newer beta on its track (never said for a plain pin), the old beta pin, an older plain
    # release, another add-on's zip
    "/repos/racha/forever-smart-graphics/releases?per_page=100": [
        rel("v1.2.0-beta.1", "ForeverSmartGraphics-v1.2.0-beta.1.zip", size=221000, sha="f" * 64, pre=True, by="racha"),
        rel("v1.1.1", "ForeverSmartGraphics-v1.1.1.zip", size=223284, sha=FSG_SHA, by="racha"),
        rel("v1.1.0-beta.3", "ForeverSmartGraphics-v1.1.0-beta.3.zip", size=216166, sha=FSG_B3_SHA, pre=True, by="racha"),
        rel("v1.1.0-beta.2", "OtherAddon-v1.1.0-beta.2.zip", pre=True, by="racha"),
        rel("v1.0.0", "ForeverSmartGraphics-v1.0.0.zip", by="racha"),
    ],
    # LevelSmith (feat/levelsmith, PR 668): bare version tags, its DS Forever zip beside its plain one in each release
    "/repos/tsnider92/LevelSmith/releases?per_page=100": [
        rel("1.21.2", "LevelSmith-DSForever-1.21.2.zip", size=152984, sha=LS_SHA, by="github-actions[bot]"),
        rel("1.12.0", "LevelSmith-DSForever-1.12.0.zip", by="github-actions[bot]"),
    ],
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
check(r["newest"]["version"] == "0.5.0.10", "the newest plain release on the track, numbers not text (0.5.0.10 > 0.5.0.9 draft, beta, other track): %s"
      % r["newest"])
check(r["state"].startswith("NEWER: 0.5.0.10"), "a newer one is said: " + r["state"])
check(r["lines"] == ['Pkg("v0.5.0.10", "Polestar-0.5.0.10.zip", 96_000_000L, "%s",' % ("c" * 64), 'version = "0.5.0.10"'],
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
check(f.get("pin_check") == "ok" and f.get("state", "").startswith("NEWER: 2.3.0"), "Forever Loot Sparkles: its pin ok, 2.3.0 by its own "
      "zip name (not 2.4.0's plain .zip, not the beta): %s / %s" % (f.get("pin_check"), f.get("state")))
check(f.get("lines", [None])[0] == 'Pkg("v2.3.0", "ForeverLootSparkles-v2.3.0-forever.zip", 29_000L, "%s",' % ("e" * 64),
      "its pin lines: %s" % f.get("lines"))
check(f.get("license", "").startswith("GPL-3.0"), "its licence at the newest tag: %s" % f.get("license"))
g = by.get(("foreversmartgraphics", "core"), {})
check(g.get("pin_check") == "ok" and g.get("state") == "up to date" and "lines" not in g,
      "Forever Smart Graphics: its plain pin ok and up to date; the older plain 1.0.0 is not newer, a later beta never said: %s / %s"
      % (g.get("pin_check"), g.get("state")))
lsr = by.get(("levelsmith", "core"), {})
check(lsr.get("pin_check") == "ok" and lsr.get("state") == "up to date", "LevelSmith: pin ok, up to date: %s / %s"
      % (lsr.get("pin_check"), lsr.get("state")))
check(sum(1 for c in calls if c.endswith("releases?per_page=100")) == 6, "one releases call per repo (LevelSmith the 6th): %s" % calls)
check(all(c.startswith("/repos/") for c in calls), "only GitHub's read API paths")
out = cap.report(rows)
check("2 package(s) with a newer release" in out and "Polestar  pin v0.5.0.3" in out, "the report's lines")
# a newer plain 1.2.0 out: said as NEWER with its pin lines
RELS["/repos/racha/forever-smart-graphics/releases?per_page=100"] = [
    rel("v1.2.0", "ForeverSmartGraphics-v1.2.0.zip", size=222000, sha="a" * 64, by="racha"),
    rel("v1.1.1", "ForeverSmartGraphics-v1.1.1.zip", size=223284, sha=FSG_SHA, by="racha")]
g2 = {(r["id"], r["key"]): r for r in cap.check(text, fake)}[("foreversmartgraphics", "core")]
check(g2["state"] == "NEWER: 1.2.0" and g2["lines"][1] == 'version = "1.2.0"', "a plain 1.2.0 is newer than the 1.1.0 pin: %s" % g2)
# A PRERELEASE PIN still works as it did for v1.1.0-beta.3 (the registry text with the old beta pin put back): a newer beta on its
# track is NEWER PRERELEASE while no plain release is newer; the plain 1.1.0 out is NEWER; the beta pin alone is nothing to bump
BETA_TEXT = text.replace('version = "1.1.1",', 'version = "1.1.0-beta.3",').replace(
    'Pkg("v1.1.1", "ForeverSmartGraphics-v1.1.1.zip", 223_284L, "%s",' % FSG_SHA,
    'Pkg("v1.1.0-beta.3", "ForeverSmartGraphics-v1.1.0-beta.3.zip", 216_166L, "%s",' % FSG_B3_SHA)
check(BETA_TEXT != text and BETA_TEXT.count('Pkg("v1.1.0-beta.3"') == 1, "the beta pin text put back for the prerelease checks")
RELS["/repos/racha/forever-smart-graphics/releases?per_page=100"] = [
    rel("v1.1.0-beta.4", "ForeverSmartGraphics-v1.1.0-beta.4.zip", size=217000, sha="f" * 64, pre=True, by="racha"),
    rel("v1.1.0-beta.3", "ForeverSmartGraphics-v1.1.0-beta.3.zip", size=216166, sha=FSG_B3_SHA, pre=True, by="racha"),
    rel("v1.1.0-beta.2", "OtherAddon-v1.1.0-beta.2.zip", pre=True, by="racha"),
    rel("v1.0.0", "ForeverSmartGraphics-v1.0.0.zip", by="racha")]
gb = {(r["id"], r["key"]): r for r in cap.check(BETA_TEXT, fake)}[("foreversmartgraphics", "core")]
check(gb.get("pin_check") == "ok" and gb.get("state", "").startswith("NEWER PRERELEASE: 1.1.0-beta.4")
      and gb.get("lines", [None])[0] == 'Pkg("v1.1.0-beta.4", "ForeverSmartGraphics-v1.1.0-beta.4.zip", 217_000L, "%s",' % ("f" * 64),
      "a beta pin: beta.4 on its track is said, the older plain 1.0.0 is not: %s" % gb)
RELS["/repos/racha/forever-smart-graphics/releases?per_page=100"] = [
    rel("v1.1.0", "ForeverSmartGraphics-v1.1.0.zip", size=218000, sha="a" * 64, by="racha"),
    rel("v1.1.0-beta.3", "ForeverSmartGraphics-v1.1.0-beta.3.zip", size=216166, sha=FSG_B3_SHA, pre=True, by="racha")]
gb2 = {(r["id"], r["key"]): r for r in cap.check(BETA_TEXT, fake)}[("foreversmartgraphics", "core")]
check(gb2["state"] == "NEWER: 1.1.0" and gb2["lines"][1] == 'version = "1.1.0"', "the plain 1.1.0 is newer than a 1.1.0-beta.3 pin: %s" % gb2)
# only the pin itself: up to date
RELS["/repos/racha/forever-smart-graphics/releases?per_page=100"] = [
    rel("v1.1.1", "ForeverSmartGraphics-v1.1.1.zip", size=223284, sha=FSG_SHA, by="racha")]
g3 = {(r["id"], r["key"]): r for r in cap.check(text, fake)}[("foreversmartgraphics", "core")]
check(g3["state"] == "up to date" and "lines" not in g3 and g3.get("pin_check") == "ok", "the pin alone: nothing to bump: %s" % g3)
# HELD (the user, 2026-11-30: Spoken's newer versions bring new AI voices): a newer Spoken is said as HELD, never as lines to bump
check(bool(sp.get("held")), "Spoken is held: %s" % sp.get("held"))
RELS["/repos/rusty-key/spoken-wow/releases?per_page=100"] = [rel("spoken/v3.14.0", "Spoken-3.14.0.zip", by="rusty-key")] + [
    rel(p["tag"], p["asset"], size=p["bytes"], sha=p["sha256"], by="rusty-key") for p in sp["pkgs"]]
h = {(r["id"], r["key"]): r for r in cap.check(text, fake)}[("spoken", "core")]
check(h["state"].startswith("HELD") and "3.14.0" in h["state"] and "lines" not in h, "a newer Spoken is HELD, no pin lines: %s" % h)
print("\n%d failure(s)" % len(FAILS))
sys.exit(1 if FAILS else 0)
