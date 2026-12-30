# 1.0.0 Source Snapshot

Prepared2026-10-13 from the user's signed-off integration candidate
0be925c14f9c (MD5d4e377b9ef7e667cb2a3d0f407140584, reported revisiond7ed255f).
File-only export: no inherited Git objects, branches, reflogs or history.
The old private ds-forever repository is NOT this source or public history.
Public destination approved by the user: Jreese702/DS-Forever; this local tree
has no Git remote and does not create or publish that repository.

Companion and launcher Java/Kotlin production files are unchanged from the
accepted APK inputs. The changes for release preparation are build metadata,
repo-relative companion layout, explicit release signing, native bootstrap
portability, licence/README documentation, and DS-owned replacements for the
previous promotional banners/wallpaper. Native generator/runtime policy remains
the accepted4M/ALGORITHM3 implementation.

CascLib source:38a34665624b8775bb875274b36191b21c38d97b; included patch_casclib.py
and casc_jni.cpp. Rebuilt libcasc.so matches the accepted binary byte-for-byte.
Recast source:6dc1667f580357e8a2154c28b7867bea7e8ad3a7; included generator/JNI.
Rebuilt libinteriors.so is identical to the accepted binary after excluding only
its build-ID note; the shipped binary is not rewritten to remove that note.

Original fetch_components.sh SHA-256:
78bfda279467f9f7f9c23d476c81cea9f1e3769ed3b26b47982170ca14143bd1.
Original components.sha256 SHA-256:
b2f139280749e08fdcf417820b06a36dcce764e30a4028528d892755ca0c163b.
Both remain unchanged. All four runtime archives are fetched/verified, ignored
from Git and inventoried in the APK; full-source/rights gaps are separately
listed in RELEASE_NOTICES.md and do not vanish because checksums match.

Private real-game fixtures, baseline images, review sheets, device logs,
credentials and extracted art are not included in this clean source snapshot.
The full D suite is run externally with a byte-matched private verification tree;
public builds need no game installation or private test corpus.

Public version1.0.0/code1000 is distinct from the accepted private2.2.2/code222
artifact. It requires its own exact-checksum installation/publication approval.
No main merge, push, publication or device operation is implied by this file.

## Third-party add-on pins (ThirdPartyAddons.kt), 2026-11-29

Not part of the source or the APK: downloaded on the device (and by DS Forever Desktop on the PC) from each
publisher's own release, pinned by tag, asset name, exact size and SHA-256 (GitHub's own asset digest, read from
api.github.com; QuestTrail's from the downloaded file, CurseForge publishes none). The Polestar 0.4.3.1, Spoken
3.13.2 (+ Quests 2.5.0 / Places 2.1.0 / Readables 2.3.0 / Bosses 1.0.0) and Manners 1.12.6 pins come from PR 628
by divinesitcom and were rechecked against the GitHub API on 2026-11-29. Manners moved to v1.15.6 on 2026-11-30 (test 1548); Polestar to v0.4.4.2 and Manners to v1.15.14 on 2026-12-03 (test 1573); Manners to v1.15.21 and Forever Loot Sparkles to v2.2.0 on 2026-12-06 (test 1604); Manners to v1.15.23 on 2026-12-07 (test 1606); Manners to v1.15.25 on 2026-12-08 (test 1610); Polestar to v0.4.5.2, Manners to v1.15.26, Forever Smart Graphics to v1.1.1 and LevelSmith to 1.17.0 on 2026-12-13 (test 1665); Polestar to v0.5.0.2 and Manners to v1.15.27 on 2026-12-15 (test 1673); Manners to v1.15.28 on 2026-12-18 (test 1684); Polestar to v0.5.0.3, Manners to v1.16.3 and LevelSmith to 1.17.2 on 2026-12-21 (test 1690); LevelSmith to 1.21.2 on 2026-12-23 (the next test build); Polestar to v0.5.1, Manners to v1.17.0 and Forever Loot Sparkles to v2.3.0 on 2026-12-25 (test 1701); Manners to v1.17.3 on 2026-12-30 (test 1710). Every pin is a plain release (no draft,
no prerelease); Forever Smart Graphics (test builds only) was the owner's pick of the prerelease v1.1.0-beta.3 until its plain v1.1.0 (2026-12-02); v1.1.1 since 2026-12-13. The release-time helper `tools/check_addon_pins.py` lists each pinned add-on's newest upstream
release (version, size, digest, licence) against the pin.

| Add-on | Version (tag) | Asset | Bytes | SHA-256 | Source | Licence |
|---|---|---|---|---|---|---|
| Polestar (was v0.5.0.3) | v0.5.1 | Polestar-0.5.1.zip | 78,527,894 | b0e25a8f6e8e354f6c16d5fda062148c34aa00df2f7819ff516dd3918150762b | github.com/fitzforge/polestar releases (now Polestar-Guides/polestar; GitHub forwards) | GPL-3.0 (Polestar_Nav GPL-3.0-or-later), with its section 7 exceptions; its node spawn data MIT (Lvcid; Wuild), in its LICENSE-NODES.txt |
| Spoken | spoken/v3.13.2 | Spoken-3.13.2.zip | 72,638,495 | d3861be4c71648ed48de56e1bb62e127a3f140f4f7b275fa76c3182e398c4808 | github.com/rusty-key/spoken-wow releases | MIT (Rusty Key) |
| Spoken Quests | quests-audio/v2.5.0 | SpokenQuestsAudioAll-2.5.0.zip | 1,479,966,451 | bbe702b71f00f8c3586b6fd1c7d74ba67581449513b558627dfdc9787b0eb790 | github.com/rusty-key/spoken-wow releases | MIT (Rusty Key) |
| Spoken Places (was Zones) | places-audio/v2.1.0 | SpokenPlacesAudio-2.1.0.zip | 456,216,109 | dc61d74619f40d7f91fa2ab8e547046a43dadac82d6095e07dd82ea335196e4b | github.com/rusty-key/spoken-wow releases | MIT (Rusty Key) |
| Spoken Readables (was Books) | readables-audio/v2.3.0 | SpokenReadablesAudio-2.3.0.zip | 475,448,118 | 7ef8d681a54b8b36c3096763795d45ec85f086df1135a70668f9fe7695bebbfa | github.com/rusty-key/spoken-wow releases | MIT (Rusty Key) |
| Spoken Bosses (new, opt-in) | bosses-audio/v1.0.0 | SpokenBossesAudio-1.0.0.zip | 157,070,901 | 9d023d923bbf7894d0f92fec025ff99bbfb64cba42b86d1659874f422e1e71d6 | github.com/rusty-key/spoken-wow releases | MIT (Rusty Key) |
| Manners (was v1.17.0) | v1.17.3 | Manners-v1.17.3.zip | 19,601,747 | f28ba0075def0f3f08287f080b0683a7ffad9a9db2f056d6aaead2041a4b74ab | github.com/fpsacha/Manners releases (was CurseForge's CDN) | MIT (Sacha); bundled Ace3, LibStub, LibDataBroker, LibDBIcon, LibRangeCheck, LibSharedMedia (LGPL-2.1), and since 1.15.19 four fonts (Cinzel, Alegreya, MedievalSharp, IM Fell English; SIL OFL 1.1, each licence beside it in its Fonts folder), listed in its THIRD-PARTY-NOTICES.md |
| Forever Loot Sparkles (optional, off; was v2.2.0) | v2.3.0 | ForeverLootSparkles-v2.3.0-forever.zip | 28,689 | 456214d0ae4a70d8a898c3140ba49c321795c09ca0ddc0f53aaf5260587340f9 | github.com/svengabr/ForeverLootSparkles releases | GPL-3.0-or-later (Sven, "conoar" on CurseForge; LICENSE is the GPL-3.0 text) |
| Forever Smart Graphics (TEST BUILDS ONLY; was v1.1.0) | v1.1.1 | ForeverSmartGraphics-v1.1.1.zip | 223,284 | bf4394cf607390c0fb35afa887c43a269f90572488d501c4242026346801d505 | github.com/racha/forever-smart-graphics releases | MIT (HouseLegend) |
| LevelSmith (optional, off; was 1.17.2) | 1.21.2 | LevelSmith-DSForever-1.21.2.zip | 152,984 | b1300cf41da8b59f9c8e63c47d5cab5a73d448c2f69912db38f059db0b175775 | github.com/tsnider92/LevelSmith releases | All rights reserved (Pythagorean): download for your own play, no redistribution; fetched from the author's release on the player's Install, never in the APK |
| QuestTrail (unchanged) | 3.2.1 | QuestTrail-3.2.1.zip | 7,656,314 | 3e1c72b7a159d2d895d8bee46c059d49c02fe0d54e3098b4abe5342fd98ad8b2 | CurseForge file CDN, file 9234965 | MIT (Krom) |

Forever Loot Sparkles (added 2026-11-30; CurseForge project 1729017, its .toc's X-Curse-Project-ID; the repo's README
names the author's CurseForge account, conoar): off until the player presses Install. It sets the game's CVar
outlineModeShowLootEffectWhenDisabled to 1 at login and after a graphics preset change; the game keeps that setting
after the add-on is removed (its card says how to switch it back). DS Forever writes no CVar for it. The pin is 2.0 or
newer on purpose: 1.2.0 - 1.3.1 changed the soft-target / interact-key settings (self-cast and interact key issues);
2.0.0 removed that. The SHA-256 is GitHub's digest and was recomputed from one download of the pinned zip.

Forever Smart Graphics (added 2026-12-01; CurseForge project 1812448, its .toc's X-Curse-Project-ID; by HouseLegend, MIT):
installed for everyone ONLY in a test build (an APK built with `tools/build_release.py --test-build`, BuildConfig.TEST_BUILD);
a release build never installs it by itself (since 2026-12-03 its Settings > Add-ons card offers Install there). The owner pinned the prerelease v1.1.0-beta.3 to measure it, then its plain
release v1.1.0 (2026-12-02, "Review and pin 1.1.0"). It writes the
game's graphics CVars (hidden engine ones too), the Target FPS switch and, with its FPS cap option, maxFPS / useMaxFPS
(render scale up to 200 %; never in combat); it sends nothing off the device. While it is installed and switched on with
its smart mode on, DS Forever's own frame limit steps aside (render size and low-memory graphics never do, since 2026-12-03). The
SHA-256 is GitHub's digest and was recomputed from one download of the pinned zip (the review of its Lua:
C:/dsf-work/thirdparty-review/fsg-1.1.0b3/REVIEW.md, and of 1.1.0 against it:
C:/dsf-work/thirdparty-review/fsg-1.1.0/REVIEW.md, on the build PC).

## Browser login helper (wow-session-bridge.exe), 2026-11-18

Source: `tools/wow-session-bridge/` = WoW Forever for Android
(jaredgei/wow-forever-android) at v2.4.5, commit
aba66f9c54bf16b4b7440af2e452232f8fc2caea, every file byte-identical to
upstream's blob (git hash-object checked), plus DS Forever's `build_dsf.sh`
and `wow-session-bridge.sha256`. Upstream's prebuilt helper (8e7585fb, later
dropped by upstream in 1f2446b) is NOT used, run or copied.

Toolchain: LLVM-MinGW 20261104 (Clang 23.1.5, ARM64 Windows UCRT), official
release https://github.com/mstorsjo/llvm-mingw/releases/tag/20261104:
- llvm-mingw-20261104-ucrt-x86_64.zip (Windows host, used by build_dsf.sh
  under Git Bash): SHA-256
  552191b5754c49a5a20723276a6fc56541ea1922c4c50b7b669022333fc1b40f
  (matches GitHub's published asset digest).
- llvm-mingw-20261104-ucrt-ubuntu-22.04-x86_64.tar.xz (upstream's pin in its
  release workflow): SHA-256
  919380403de87dca3c581c2053230cd298af5e891286628ba0613b7fed370926
  (matches upstream's pin and GitHub's digest); cross-check build in WSL.

Output: `app/src/main/assets/wow-session-bridge.exe` (git-ignored, as
upstream), 0098d642a594d5a541537c3c1a96b5bc317227efb961267d5c3b8cc740d3af51.
The Windows build, a repeat Windows build and the Linux/WSL build with
upstream's pinned toolchain are byte-identical, and equal to the hash
upstream's own v2.4.5 release CI printed for this source (run 44308379224,
head aba66f9c). The portable C protocol tests (`test.sh`) pass. The app build
refuses any helper with other bytes (`checkSessionBridge`, app/build.gradle.kts).
Rebuild: `sh tools/wow-session-bridge/build_dsf.sh` (Git Bash).

Changed by DS Forever, 2026-11-23 (the user's ruling: Browser login hands the
game account to the game, as the PC Battle.net app does). bridge.c, protocol.c,
protocol.h, test_protocol.c, test_integration.py and README.md are NO LONGER
byte-identical to upstream's aba66f9c: the launcher sends one more frame after
the token ("-" or "<REGION>:<name>"), and the helper writes GAME_ACCOUNT and
REGION beside the credential, or removes both as before (each changed source file
says so at its top, and every change is marked "DS Forever"). That follows nyrda/scuffle
5efccb44 bridge/auth_bridge.c (MIT; the same commit as the device ID). The
same toolchain still builds upstream's unchanged sources to 0098d642... (checked
again on 2026-11-23). The changed sources build to
099b867e195bb10f0ac0f184dcfd46eb7c1143457443c566b71ac73c15f98b7b, the new pin
in `wow-session-bridge.sha256`; a repeat build is byte-identical. Upstream's CI
printed no hash for this source. `test.sh` passes with the new frame tests.
The Wine integration test was updated but not run: there is no Wine on this PC.

Changed by DS Forever, 2026-12-05 (the user's pick: China (mainland) accounts,
opt-in). bridge.c's socket timeout is 40 minutes (was 15): China's NetEase
sign-in page gets a 30-minute window (as YipShuKim/wow-forever-android
99186331 raised the helper to 30), and the launcher's own deadline (35 minutes
for China, 10 for every other region, unchanged) always ends an attempt first.
Nothing else changed. The same toolchain builds it to
4239b16b9a986e0b097912186769262774fef7e0910d7e71ae89d1af919e0d52, the new pin
in `wow-session-bridge.sha256`; a repeat build is byte-identical, and the
sources before this change still build to 099b867e... (checked 2026-12-05).

## DNS shim (libgamenative_dns_v4mapped.so), 2026-11-20

Source: `app/src/main/cpp/gamenative_dns_v4mapped.c`. The prebuilt
`app/src/main/jniLibs/arm64-v8a/libgamenative_dns_v4mapped.so` is committed
(not built by Gradle). The gethostbyname()/gethostbyname_r() overrides are
from WoW Forever for Android v2.4.3, commit
17c46d533d88e4bb7567a70e196e6be40b862635 (from jaredgei/wow-forever-android#85
by @Demineo04), adapted to DS Forever's WOWFOREVER_HOSTNAME.

Rebuild (Git Bash, NDK 27.2.12479018; the same command reproduces the
previous committed .so byte-for-byte from its source,
af9a7fd5dd986e26beb41903e075623b57afe57a3048831862b49e7e7b3f9e49):

    T=$LOCALAPPDATA/Android/Sdk/ndk/27.2.12479018/toolchains/llvm/prebuilt/windows-x86_64/bin
    O=app/src/main/jniLibs/arm64-v8a/libgamenative_dns_v4mapped.so
    $T/aarch64-linux-android26-clang -shared -O2 -fPIC -Wl,-z,max-page-size=16384 \
        -o $O app/src/main/cpp/gamenative_dns_v4mapped.c -ldl
    $T/llvm-strip --strip-unneeded $O

Output: 8bcb8f56aa0e1c2ad02861be9ab0a2cd2b4d7322dfdf230687093309d9e3196d.
Host test: `wsl -e sh tools/dns-shim/test.sh` (Linux/glibc, LD_PRELOAD).

Changed by DS Forever, 2026-12-23 (issue 753; the owner's pick "Only after it
crashes"): a constructor that turns Android's file handle check (bionic's fdsan)
off in the process when the launcher set DSF_FDSAN_OFF=1, which `FileCheckGuard.kt`
does only on a device where the game crashed on that check twice in a row before
the world. DS Forever's own code. The same command still built the unchanged
source to the previous committed bytes, fe752fbd6a2584c37920698719f70c8c3f0f74566025da4ba4d781d88079a00e
(checked 2026-12-23). The new library is ELF64 AArch64 with the same exported and
imported symbols, the same needed libraries and 16 KB segment alignment.

## Idle-memory page-out (libdsf-pageout.so, NativeHeap.pageOutSelf), 2026-11-23

Sources: `dsforever/src/main/jni/dsf/dsf_pageout.h`, `dsf_pageout_hook.c` and the
page-out half of `dsf_heap.c`; `companion/.../PageOut.kt`. DS Forever's own
code, written from the Linux man pages madvise(2) (MADV_PAGEOUT), mincore(2) and
proc(5). The idea (a process paging out its own idle memory into the device's
existing zram on request) was seen in DroidDeck (GPL-3.0); none of DroidDeck's
code or text is used. A few design choices match its published description
(SIGURG installed only while at its default, 1 MiB chunks, 32 MiB per request,
chunks that come straight back skipped for a while); the code differs throughout
(sigqueue with our own value, mincore instead of pagemap, no worker thread, an
allow list of Wine helpers, our own request and answer files). Built from source by the dsforever ndkBuild
(no prebuilt binary is committed). Host tests: `wsl -e bash tools/pageout/test.sh`.

The game client's cold-only mode (the user's pick 2026-11-23, "Yes, carefully"; `dsf_pageout.h` po_g_run,
`dsf_pageout_hook.c` po_gserve, `dsf_heap.c` pageOutSignalGame, `companion/.../GamePageOut.kt`) is DS Forever's own
code from the same man pages plus rt_tgsigqueueinfo(2). DroidDeck's published description also trims the game's cold
memory with a cap per pass (256 MiB), a critical level at half its floor and a 10 s spacing; those numbers match
(and unlike DroidDeck, ours never drops the cold-only check when memory is critical), the rest differs (a two-step probe-and-commit idle check with mincore instead of a single trim, our own request file and
answer line, the request sent to an idle thread of the game, the character select trigger from DS Forever's own
signals). No DroidDeck code or text is used.

WHAT THE LIBRARY DOES INSIDE THE GAME'S PROCESS (the ToS note): it reads `/proc/self/maps` (address ranges and their
kinds), `/proc/self/cmdline` and `/proc/self/comm` (to know it is the game client), asks mincore(2) which of its own
pages are resident and calls madvise(MADV_PAGEOUT) on its own private anonymous ranges, then writes one answer line to
DS Forever's private folder. It never reads or writes the game's memory contents, never hooks, patches or calls a game
function and looks up no game symbol; its only entry points are its constructor and a SIGURG handler that serves only
DS Forever's own signal value. The kernel brings every paged-out page back unchanged on its next touch.

## Proton without its 32-bit Windows files, 2026-11-20

The shipped `proton-11.0-90624-arm64ec.wcp` is the pinned original (tools/components.sha256, unchanged, still fetched and
checked by the unchanged tools/fetch_components.sh) rewritten by `tools/trim_proton_i386.py`, a port of WoW Forever for
Android v2.4.4 commit 55b0bd234c3af27f9c157936589c999f4805025a (issue #89). It drops the 1012 files of
lib/wine/i386-windows (the directory entry stays) and the 49 32-bit PE files of prefixPack.txz; every other entry is copied
with the same order, permissions and links. 125,790,679 B -> 64,738,601 B.

Trimmed SHA-256, pinned in tools/components-trimmed.sha256 and checked by tools/build_release.py (which refuses the
untrimmed original): 4512cd6dd092e038d99a8856076a7a339dab81499135d85e74db3cad2ef4614a. Made on Windows with Python 3.13.3
and the zstandard module 0.25.0 (level 19, single-threaded); two runs were byte-identical. Another zstd/xz build may give
other bytes: the release check then fails and the pin must be renewed from a verified run.

## Opt-in test graphics driver (turnip-test-mesa-26.3.1.zip), 2026-11-23

Source: the official Mesa 26.3.1 release tarball, https://archive.mesa3d.org/mesa-26.3.1.tar.xz,
SHA-256 4e4e438eac7b840a9383988cbb7c08dad8041da544b9319fc26d319fa7348961 (the value in
https://docs.mesa3d.org/relnotes/26.3.1.html). Its detached signature was verified on
2026-11-24: gpg "Good signature" from Dylan Baker, key 71C4B75620BC75708B4BDB254C95FAAB3EB073EC (4C95FAAB3EB073EC); the
tarball's SHA-256 matches the release notes' value. ONE local change: `tools/turnip-test/0001-android-export-vk_icd-entrypoints.diff`
(made by `mkpatch.py`): vulkan-android.sym / vulkan-icd-android-symbols.txt also export the three
vk_icd* loader entrypoints the Vulkan wrapper loads through. The IR3 scheduler fix our default driver
carries by hand is upstream (2f8dc9eaba06, in 26.3.0; ir3_sched.c:531 in 26.3.1) and is not re-applied;
the default driver's CODEX_* scheduler diagnostics are not carried.

Toolchain: WSL Ubuntu 26.04, Android NDK r27c 27.2.12479018 (clang 18.0.3), target
aarch64-linux-android29, meson 1.10.1, ninja 1.13.2, `--wrap-mode=nofallback` (no Meson download;
NEEDED: libhardware, liblog, libnativewindow, libsync, libm, libz, libdl, libc). Recipe:
`tools/turnip-test/build_mesa.sh`, then `python -I tools/turnip-test/pack.py <input> <out>`, which
reproduces the shipped zip byte-for-byte from the build's library, the diff and Mesa's licence texts.

Output: libvulkan_freedreno.so d93b06280c1d4bada8117cceb812f1b10165a2a44918bc236f11703f7459d8b0
(14,423,088 B); zip 3272d6189aa4202898457503236dad88980691fc0347fe56c60888cc73d09a33 (2,698,400 B),
pinned in tools/components-test-drivers.sha256 and checked by app/build.gradle.kts (checkTestDrivers)
and tools/build_release.py. meta.json name "Turnip-Test-Mesa-26.3.1" (its unpack folder),
driverVersion "26.3.1-dsf-icd", minApi 29. The launcher's TU_DEBUG=noconform (kept so only the driver changes
between A/B runs) names no option in 26.3.1: `parse_debug_string` (src/util/u_debug.c) skips unknown names silently,
and 26.3.1 reports Vulkan 1.4 on every a7xx and 1.3 on a6xx without it (src/freedreno/vulkan/tu_device.cc).
The C++ runtime (LLVM libc++) is linked statically from the NDK (`-static-libstdc++`; licenses/ndk/).

## Opt-in test graphics driver: DD-Turnip 1.1.0 (dd-turnip-1.1.0.zip), 2026-12-02

Source: DroidDeck's DD-Turnip v1.1.0 source, DD-Turnip-v1.1.0-source.tar.xz (29,859,212 B, SHA-256
3738919052d479f603dabd79263ae06ae0a8a8af28f20976c44293d2751e7590 = GitHub's asset digest) from
https://github.com/Droid-Deck/Drivers-CI/releases/tag/DD-Turnip-v1.1.0, downloaded and checked 2026-12-02 on the owner's pick
"Download + rebuild": Mesa 27.0.0-devel at 15c6fd6181711ab13fe71fe711085287027f80df (mesa/) and the DD-Turnip patch set (drivers/).
DroidDeck's prebuilt android library (release zip 2910f39c...0b6, library 8ff59dfd...e9c7) exports HMI only, none of the vk_icd*
entrypoints our Vulkan wrapper loads through, so it is NOT shipped; its release zip supplies only NOTICE and the licence texts.

Recipe: `tools/dd-turnip/build_dd_turnip.sh` (WSL Ubuntu, Android NDK r27c 27.2.12479018, target aarch64-linux-android29,
meson 1.10.1, ninja 1.13.2, `--wrap-mode=nofallback`, our Mesa 26.3.1 Meson options plus `-Dvideo-codecs=` and DroidDeck's C flags).
It checks the tarball's hash, extracts it fresh, applies the DD-Turnip ANDROID series in series.json's order (20 entries: 13 edit
scripts run with `python3 -E -s` from a copy of the patches folder, 5 .patch files with `git apply`; the scripts were read first:
exact-anchor text edits of named Mesa files, no network, no subprocess), then ONE local change, tools/turnip-test/mkpatch.py's vk_icd
export diff (checked byte-equal to the 26.3.1 driver's). DroidDeck's own build scripts are not run.
Then `python -I tools/dd-turnip/pack.py <unpacked release zip> <pack-input> <out>`.

Output: libvulkan_freedreno.so 47740e6885ce1fd138bfc714460253abb2e8edfcbbe894a448cf8c20e2f3bba7 (8,956,416 B; ELF aarch64; NEEDED
libhardware, liblog, libnativewindow, libsync, libm, libz, libdl, libc; exports HMI, vk_icdGetInstanceProcAddr,
vk_icdGetPhysicalDeviceProcAddr, vk_icdNegotiateLoaderICDInterfaceVersion); zip
1277587035ce5a2a79d7a8023d9844df832bed129d3715fc4267b29bfcd015e1 (2,662,972 B), pinned in tools/components-test-drivers.sha256 and
checked by app/build.gradle.kts (checkTestDrivers) and tools/build_release.py. meta.json name "DD-Turnip-1.1.0-DSF-ICD" (its unpack
folder), driverVersion "DD-Turnip-v1.1.0-dsf-icd", minApi 29. Two clean builds gave the same library; two packs the same zip.
Corresponding Source: the tarball above plus the diff; DS Forever will host its own copy of the tarball beside the release that
carries this driver (until then: DroidDeck's release).

## GNAudio sound path (gnaudio-guest-20261130.tzst), 2026-12-05

Source of the binary: GameNative's own payload, `app/src/main/assets/gamenative-audio-guest.tzst` at their PR 2476 merge commit
c1dc119eeb41a19a6a1616431e0855e0124d9482 (utkarshdalal/GameNative), fetched with curl from raw.githubusercontent.com on 2026-12-05;
its git blob id ae8ae53000624f4aa6db06772ee06ddff699633d equals the one GitHub's API lists for that path, so the bytes are theirs.
SHA-256 c31153e6ddbfc14503d973a37917ee73629996553b7798d37fd9a5b0600877d8 (203,417 B), renamed only. Members (tar.zst):
`alsa-lib/libasound_module_pcm_gamenative.so` (459,224 B, SHA-256 d489f1c604ea1d2236e19bd049505731f26eab4380a7cb3e4b6c8595658e308f,
aarch64 bionic, 16 KB-aligned LOAD segments) and `gamenative.conf` (1,774 B). Not rebuilt by DS Forever: building it needs the Rust
aarch64-linux-android target, not installed here. The plugin's source is https://github.com/GameNative/gamenative-audio (LGPL-2.1-or-later);
GameNative's PR names the payload revision `7b3af448`, not in the public history, whose described change ("PCM capture defaults to
off") is master commit fae5e10ab9ca3983d982de4d0f89fe451577049e. Matching the binary to that revision (rebuild + `--check`) is a
release-preparation item (RELEASE_NOTICES.md). Licence texts: licenses/gnaudio/ (COPYING and NOTICE at fae5e10).

## Opt-in new Proton (proton-11.0-3-arm64ec.wcp), 2026-12-28, TEST BUILDS ONLY

GameNative's Proton 11.0-3 (release proton-11.0-3-20261226), trimmed by tools/trim_proton_i386.py: see
licenses/proton-gamenative-11.0-3/SOURCE.txt. With it dxvk-3.2.1-gn2-dsf.wcp: system32's d3d11.dll and dxgi.dll (ARM64X) of GameNative's
https://downloads.gamenative.app/dxwrapper/dxvk-3.2.1-gn2-arm64ec.wcp (SHA-256
3d04ee1cc0eaf17278ffa7a60649cfe2651a7810eee8f77fdbb49ddd96e51760; source github.com/GameNative/dxvk; zlib/libpng licence, in the
archive), repacked by DS Forever. Both packed only with -PdsfTestBuild=true (app/src/labwine/assets); tools/build_release.py
refuses a release APK that carries it.
