# DS Forever 1.0.0: Component Inventory And Publication Holds

Prepared2026-10-13. This inventories actual inputs and preserves notices. It is
not legal clearance or an assertion that the source/rights gaps below are closed.
Application fork: GPL-3.0; LICENSE retained. Ancestry: WoW Forever for Android,
GameNative, Pluvia and Winlator contributors; inherited THIRD_PARTY_NOTICES kept.
No old private repository history is part of this source snapshot.
Contributed changes ported in: PR 615 by RenaeTheRaven (frame limit with native frame generation, 30 fps choice,
ResampleQuality, staged heartbeat, fixed X surface, render size); PR 628 by divinesitcom (newer third-party add-on
pins and the checks before an add-on goes in); see THIRD_PARTY_NOTICES.

## Four Pinned Runtime Archives

All are ignored build inputs. Original tools/fetch_components.sh and pinned
tools/components.sha256 are unchanged. The exact files are also checked inside
the release APK. Profile/metadata and available archive licence files are copied
verbatim under licenses/; their presence does not establish matching source.

| Archive | Observed provenance and terms | Remaining source/notice work |
|---|---|---|
| proton-11.0-90624-arm64ec.wcp | Archive profile calls this Wine11.0 with local ARM64 copied-syscall/NLS patches;90624 is NOT an upstream Proton version. WINE-COPYING.LIB is LGPL-2.1. Upstream credit points to The412Banner/proton-wine e5fa703ed7f7329e20d7ede481ab185cf8b1a8b2. | Archive the exact local patches, build recipes and full matching source; audit other embedded Wine/prefix components. An upstream tag/link alone is insufficient. |
| dxvk-2.4.1-wow-aarch64-test.wcp | DXVK2.4.1 ARM64; credited revision0cf05780abd7250c2cd713b7749cf32180157cf5, zlib/libpng. Eight archive notices cover DXVK, MinGW, LLVM and libdisplay-info. | Verify exact compiler/build recipes and any test modifications; preserve every relevant dependent notice. |
| turnip-wow-scheduler-test.zip | Mesa fe067b17d9, scheduler/diagnostic/ICD patches. Archive includes MIT, Apache2, SGI-B2, BSL1 and GPL notices. Mesa says individual file terms apply. | Supply exact patches and build configuration for this driver; establish which compiled pieces/terms apply. |
| turnip-V32-RP6sched.zip | Metadata: whitebelyash turnip/gen8 9c7e022, barycentric scheduler and vk_icd export patches. Archive contains ONLY meta.json and driver binary, no licence text. | Missing exact notice/source/patch bundle; short revision is not a verified full commit. Resolve before public redistribution. |

### Opt-in test driver (2026-11-23)

Built by DS Forever, pinned in its own tools/components-test-drivers.sha256 (the
four originals above and fetch_components.sh stay unchanged). Used only when a
player picks Settings > General > Graphics driver > "Test: Mesa 26.3.1"; the
default "Recommended" is the four archives above, exactly as before.

| Archive | Observed provenance and terms | Remaining source/notice work |
|---|---|---|
| turnip-test-mesa-26.3.1.zip | Official Mesa 26.3.1 ([archive.mesa3d.org](https://archive.mesa3d.org/mesa-26.3.1.tar.xz), sha256 4e4e438e...8961, the 26.3.1 release notes' value) + one local patch exporting the vk_icd* entrypoints on Android (tools/turnip-test/ and in the zip). NDK r27c, API 29, KGSL only; no Meson subproject linked. Archive includes Mesa's licence texts (licenses/turnip-test-mesa-26.3.1/). | Source, patch and recipe recorded. The tarball's detached release signature was verified on 2026-11-24 (gpg: Good signature, Dylan Baker, key 71C4B75620BC75708B4BDB254C95FAAB3EB073EC); its sha256 matches the release notes. |

Banners-Turnip Standard v27.0.0-20261123 was downloaded and inspected but is NOT
bundled: it lacks the vk_icd* exports, needs API 30 symbols despite minApi 28,
ships no licence texts, and its build recipes are GPL-3.0.

### Opt-in test driver: DD-Turnip 1.1.0 (2026-12-02)

Built by DS Forever from DroidDeck's source, pinned in tools/components-test-drivers.sha256. Used only when a player on an Adreno
7xx GPU picks Settings > General > Graphics driver > "DD-Turnip 1.1.0"; never a default.

| Archive | Observed provenance and terms | Remaining source/notice work |
|---|---|---|
| dd-turnip-1.1.0.zip | DroidDeck DD-Turnip v1.1.0 source ([release](https://github.com/Droid-Deck/Drivers-CI/releases/tag/DD-Turnip-v1.1.0), DD-Turnip-v1.1.0-source.tar.xz sha256 37389190...7590, GitHub's asset digest) = Mesa 27.0.0-devel 15c6fd6181 + the DD-Turnip patch set (android series kept) + our vk_icd export patch (tools/turnip-test/, in the zip). NDK r27c, API 29, KGSL only; no Meson subproject. GPL-3.0 (patch set and driver), Mesa MIT with per-file exceptions. Archive includes DroidDeck's NOTICE and every licence text (licenses/dd-turnip-1.1.0/). | Source, patch and recipe recorded (tools/dd-turnip/). GPL-3.0 section 6: before a PUBLIC release that carries this zip, host our copy of the source tarball beside that release (or ship a written offer) so the source stays available as long as we distribute the binary. |

Download sources: [upstream components-v1](https://github.com/jaredgei/wow-forever-android/releases/tag/components-v1)
for the first three, and the original
[V32 URL](https://raw.githubusercontent.com/arusiasotto/wow-forever-a840/main/driver/turnip-V32-RP6sched.zip).
The mutable V32 URL fails closed if the pinned hash changes.

Primary source references checked for inventory:
[Wine licence at credited revision](https://github.com/The412Banner/proton-wine/blob/e5fa703ed7f7329e20d7ede481ab185cf8b1a8b2/COPYING.LIB),
[DXVK licence](https://github.com/doitsujin/dxvk/blob/0cf05780abd7250c2cd713b7749cf32180157cf5/LICENSE),
[Mesa per-component terms](https://github.com/mirror/mesa/blob/fe067b17d9/docs/license.rst).
These support licence identification, NOT verification of all custom binary inputs.

## Source-Built Companion JNI

- libcasc.so: CascLib38a34665624b8775bb875274b36191b21c38d97b (Ladislav Zezula,
  MIT). licenses/CascLib-MIT.txt. JNI code and patch_casclib.py are included;
  bootstrap patches a copy of pinned public source, never game files.
- libinteriors.so: included C++/JNI plus Recast6dc1667f580357e8a2154c28b7867bea7e8ad3a7
  (Mikko Mononen, zlib-style). licenses/Recast-zlib.txt. Native bootstrap is
  reproducible from listed inputs; bit-for-bit reproduction is not claimed.
- libfigure.so, libfiguredraw.so: included C++/JNI only (companion/tools/figure_native).
- libdsfwhisper.so: included JNI plus whisper.cpp v1.9.5 d1be6fde11ac6e0407606b4e42fe72d34add8037
  (The ggml authors, MIT). licenses/whisper.cpp-MIT.txt. The Whisper base model
  weights (OpenAI, MIT) are downloaded at runtime on the player's press and are
  not in the APK.
- Android/system zlib and C++ runtime notices still apply as applicable; NDK
  build recipes and exact compiler version are recorded in the build receipt.

## Actual Launcher Inputs And Outstanding Rights

Included native/prebuilt files and runtime archives are hashed by APK_INVENTORY.json
when the exact APK is built. Gradle dependencies are separately listed in the
release dependency report; final APK entries, not inherited descriptions, decide
what ships.

- redirect.tzst and libkgslshim.so ship in the approved test payload. Upstream
  THIRD_PARTY_NOTICES labels these proprietary/source-withheld. Obtain explicit
  DS redistribution permission/source terms or an independently tested replacement
  before public release; an inherited aggregation argument is not permission.
- box64 archives (0.4.2), PulseAudio runtime/archive (including13.0 native libs),
  libsndfile and libltdl need release-matching source/revision/build recipes and
  their applicable GPL/LGPL/MIT notices. Generic project links do not close this.
- gnaudio-guest-20261130.tzst (Sound path: Direct, opt-in, 2026-12-05): GameNative's GNAudio ALSA plugin, LGPL-2.1-or-later,
  shipped as GameNative built it. Before public release: host the gamenative-audio source beside the release and match the binary
  to its revision (GameNative's `7b3af448` is not public; master fae5e10 is its described change). THIRD_PARTY_NOTICES: "GNAudio".
  1.0.47 (2026-12-06): the release attaches `gamenative-audio-fae5e10-source.tar.gz` (GitHub's archive of GameNative/gamenative-audio
  at fae5e10ab9ca3983d982de4d0f89fe451577049e, "Default the PCM capture to off"; 257070 B, SHA-256 2d409381224bf54b303beb269fadb3c85e7f7d9623327838b4e284fe44b62cd8): the described
  revision, the nearest public source; it is NOT proven identical to the shipped binary's revision `7b3af448`.
- liblsfg-vk-layer.so: inherited notices distinguish MIT early releases from
  GPL later versions. Determine the exact shipped binary's revision/terms.
- libahbimage/libasurface_renderer/libevshim/libgnoverlay/DNS shim: inventory
  source availability, authorship and applicable notices for these prebuilts.
- Samsung perfsdk jar is an inherited source input with proprietary terms.
  The shrunk-Dex inventory must distinguish retained classes from stripped ones;
  resolve any retained SDK redistribution terms.
- Bricolage Grotesque fonts, input-control pictures, cursor/notification artwork
  and achievement audio need their own exact provenance/notices. Kenney's input
  prompt attribution is retained, but does not license arbitrary unknown assets.
  The official Bricolage OFL1.1 notice is now included under licenses/fonts/;
  exact binary revision provenance remains to be matched. NDK distribution and
  toolchain notices are included under licenses/ndk/.
- libsteambootstrap and steamhost/eahost/rgschost archives must not be described
  as shipped unless the exact APK inventory finds them. Inherited sections are
  preserved as historical attribution, not substituted for that inventory.

## Third-Party Add-ons Downloaded At Setup (Never In The APK)

Settings > Add-ons downloads these from their own publishers' releases only when the player installs them
(Polestar: the quest-guide prompt), each checked for its pinned size and SHA-256 before it goes in. None is
inside the APK or redistributed by DS Forever; each package's own licence and notice files go into the game's
AddOns with it. Pins as of 2026-12-18 (sizes and digests are GitHub's own, read from the GitHub API; the
Polestar, Spoken and Manners pins were brought up to date by PR 628 by divinesitcom):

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

Manners' GitHub v1.11.0 asset digest equals the old CurseForge pin's (20dc080b...), so the source move keeps the
same publisher.

Manners v1.17.3 (2026-12-30, test 1710; was v1.17.0; the owner's pick): GitHub's size and digest from the GitHub API, recomputed
from one download of the pinned zip, and the package compared with the one before: the same six folders, saved variables and
licences, no new CVar, binding or macro write, and every name DS Forever uses still there. It adds icon frames for its looks.

Polestar v0.5.1, Manners v1.17.0 and Forever Loot Sparkles v2.3.0 (2026-12-25, test 1701; were v0.5.0.3, v1.16.3 and v2.2.0; the owner's pick): GitHub's sizes and
digests from the GitHub API, each recomputed from one download of the pinned zip, and each package compared with the one before. The same
folders, saved variables and licences, no new CVar, binding or macro write, and every name DS Forever uses still there
(tools/test_polestar_tab.py's pin guard, run on the 0.5.1 source). Polestar's walking maps are 3D now, and its download is a third
smaller. Forever Loot Sparkles gained a Russian translation, nothing else. Manners lends the key a player gave it per action
bar page through a secure frame of its own; only keys assigned to Manners, as before.

LevelSmith 1.21.2 (2026-12-23, the next test build; was 1.17.2; the owner's pick, with the Guide tab's buttons of DS Forever
PR 749 by its author, tsnider92): GitHub's size and digest from the GitHub API, recomputed from one download of the pinned zip,
and its files compared with the source at its tag (only the version its build writes in differs). The same two folders and
LevelSmithDB, every name DS Forever calls still there, and no CVar, binding or macro write and no secure frame. New in the game:
a start card, a trainer arrow and a profession picker of LevelSmith's own on the top screen. DS Forever does not hide them; the
card comes by itself only from level 5 with no profession learned, or once a profession is chosen in the picker.

Polestar v0.5.0.3, Manners v1.16.3 and LevelSmith 1.17.2 (2026-12-21, test 1690; were v0.5.0.2, v1.15.28 and 1.17.0; the owner's
pick at the 1.0.62 publish: into a test build first): GitHub's sizes and digests from tools/check_addon_pins.py, each recomputed
from one download of the pinned zip, and each package compared with the one before. The same folders and saved variables in all
three, every name DS Forever uses still there (for Polestar tools/test_polestar_tab.py's pin guard, run on the 0.5.0.3 source), and
no new CVar, binding or macro write. Polestar routes through doorways, lifts and passages. Manners' Achievements module now starts
switched off for a player who never chose. LevelSmith no longer hooks the game's item tooltip, which had the game refuse clicks on
bag items ("LevelSmith has been blocked from an action").

Manners v1.15.28 (2026-12-18, the next test build; was v1.15.27, held since 1.0.58 for a test build, the owner's pick 12-18;
the newest Manners release): GitHub's size and digest from the GitHub API, recomputed from one download of the pinned zip; every
licence file unchanged. The same six folders, 952 files and saved variables (MannersDB; MannersAchievementsDB), every name PadMap
uses still there; no new CVar, binding or macro write (every such line the same as 1.15.27's). Its own thank-you lines, Shadow
Protection kept for yourself, and food picked by the smallest stack, all options of its own; nothing PadMap reads. It unpacks to
105 MB (its .tga textures, as 1.15.27 did), past DS Forever Desktop's old x1.5 + 50 MB limit ("Manners failed (the package unpacks
too large)"); Desktop now takes the Thor's own limit (x1.5 + 50 MB, or x8, never past 4 GB), after the pinned size and SHA-256.

Polestar v0.5.0.2 and Manners v1.15.27 (2026-12-15, test 1673; were v0.4.5.2 and v1.15.26; Manners 1.15.28 is out and not taken,
the owner's pick): GitHub's sizes and digests from tools/check_addon_pins.py and the GitHub API, each recomputed from one download
of the pinned zip; every licence file unchanged from the version before (Polestar's data licences only recount their records).
Polestar brings two folders fewer and none new: Polestar_GroupFinder is folded into Polestar (its own login check names a leftover
copy to delete) and Polestar_Arcade now ships on its own (its saved variables Polestar_ArcadeDB and Polestar_TetrisDB go with it);
an older GroupFinder goes to the backup when 0.5.0.2 moves in, and an Arcade a player has stays where it is (0.5.0.2 still loads it). Its releases now live at Polestar-Guides/polestar (GitHub
forwards the old address). Every name DS Forever calls in it is still there (tools/test_polestar_tab.py's pin guard and the
device's pre-install list, both run on the 0.5.0.2 source). Manners: the same six folders and saved variables, every name PadMap
uses still there. Neither adds a CVar, binding or macro write (each source compared with the pinned one).

Polestar v0.4.5.2, Manners v1.15.26, Forever Smart Graphics v1.1.1 and LevelSmith 1.17.0 (2026-12-13, test 1665; were
v0.4.4.2, v1.15.25, v1.1.0 and 1.13.0): GitHub's sizes and digests from tools/check_addon_pins.py, each recomputed from one
download of the pinned zip; every licence file unchanged from the version before. Polestar adds four folders:
Polestar_GroundTrail and Polestar_GroupFinder (load on demand, their features off by default), Polestar_Language (one new
saved variable, PolestarLanguageEarly) and Polestar_trTR (Turkish, load on demand). Every name DS Forever calls in it is still
there (tools/test_polestar_tab.py's pin guard and the device's pre-install list, both run on the 0.4.5.2 source); its one new
macro write is its own "PolestarTarget macro" option, off by default; no new CVar or binding writes. Manners, Forever Smart
Graphics and LevelSmith: the same folders and saved variables, every name DS Forever uses still there, and no CVar, binding or
macro writes beyond the version before (each source compared with the pinned one).

Manners v1.15.6 (2026-11-30, test 1548; was v1.12.6): GitHub's size and digest from tools/check_addon_pins.py, MIT as before;
its source at the tag was read for what DS Forever's PadMap calls (MannersPrompt's macro and macrotext, MannersOptions,
MannersAPI:ModuleWelcomeOpen / DismissModuleWelcome, profile.moduleWelcome1125): unchanged, the same six folders.

Polestar v0.4.4.2 and Manners v1.15.14 (2026-12-03, test 1573; were v0.4.3.1 and v1.15.6): GitHub's sizes and digests
from tools/check_addon_pins.py, each recomputed from one download of the pinned zip; licences as before (Polestar
GPL-3.0-only, its LICENSE unchanged; 0.4.4 adds LICENSE-NODES.txt for its MIT node spawn data, kept in its Polestar
folder; Manners MIT, its THIRD-PARTY-NOTICES.md unchanged). Polestar adds one folder, Polestar_FreeMode (load on
demand). Every name DS Forever calls in either is still there (tools/test_polestar_tab.py's pin guard on the 0.4.4.2
source; the same read of the Manners 1.15.14 source); no new saved variables and no new CVar writes in either.

Manners v1.15.21 and Forever Loot Sparkles v2.2.0 (2026-12-06, test 1604; were v1.15.14 and v2.1.0): GitHub's sizes and
digests from tools/check_addon_pins.py and the GitHub API; each new version's source at its tag read through the GitHub
API. Manners: MIT as before; the same six folders and saved variables; MannersPrompt's macro and macrotext,
MannersOptions, MannersAPI:ModuleWelcomeOpen / DismissModuleWelcome and profile.moduleWelcome1125 unchanged (its module
chooser now opens on the General page); no new CVar or binding writes; a worn trinket of your own is a bare "/use 13" or
"/use 14", never taken by Smart Y. Its Manners folder adds four fonts under the SIL Open Font License 1.1 (Cinzel,
Alegreya, MedievalSharp, IM Fell English), each with its licence file beside it, listed in its THIRD-PARTY-NOTICES.md.
Forever Loot Sparkles 2.2.0 adds a French translation only (Locales.lua); it still sets only
outlineModeShowLootEffectWhenDisabled, with no new CVar writes and nothing about targeting or the interact key; its
LICENSE unchanged (GPL-3.0 text).

Manners v1.15.25 (2026-12-08, test 1610; was v1.15.23, released 2026-12-08): GitHub's size and digest, read from
the GitHub API; the source compared with 1.15.23 through GitHub's compare of the two tags. MIT as before; the same six
folders and saved variables; MannersPrompt's macro and macrotext, MannersOptions, MannersAPI:ModuleWelcomeOpen /
DismissModuleWelcome and profile.moduleWelcome1125 unchanged; no new CVar or binding writes. Changed: the cure-in-a-fight
person row (its line and tooltip name the modifier, the row sits below the buttons when attached under the prompt), the
thank and companion emote echoes counted per thank, an options-window switch fix, a battleground debug line.

Manners v1.15.23 (2026-12-07, test 1606; was v1.15.21): GitHub's size and digest, checked against one download of
the release asset; the package compared file by file with 1.15.21. MIT as before; the same six folders and saved
variables; MannersPrompt's macro and macrotext, MannersOptions, MannersAPI:ModuleWelcomeOpen / DismissModuleWelcome
and profile.moduleWelcome1125 unchanged; no new CVar or binding writes. New: in a fight, Manners_Combat's cure
button gains a small secure button for you and each party member who needs the cure (its own option, "A button for
each person in my party"); three menu textures added.

Newer releases (2026-11-29): the app reads GitHub's release metadata for the installed Polestar, Spoken,
Manners, Forever Loot Sparkles and Forever Smart Graphics packages (at most every 6 hours, metadata only; plain releases only) and shows "A newer version is out" in Settings > Add-ons.
A newer version is downloaded only when the player presses Update, is checked for GitHub's size and digest and
the same install checks, is marked as not tested by DS Forever, and can be undone ("Go back" to the pinned,
tested version). DS Forever Desktop always takes the pins above.

## Artwork And Publication Boundary

The Blizzard promotional banners and Wine wallpaper were replaced with existing
DS-owned launcher icon/stone assets in this release snapshot. wf_logo, generated
game art/geometry, QuestieDB, Polestar (downloaded at setup from its own
GPL-3.0 release, never in the APK), PC fixtures/review pictures, credentials, captures
and old private Git history are absent. Extracted notices/profile metadata are
not game-derived pictures/data. Source and APK zero-art checks are necessary,
but they do not clear the remaining proprietary/source/asset rights listed above.

Third-party, credited (not game-derived): `assets/thirdparty/sreyes/` carries four
dungeon maps by Santiago Reyes (Atlas de Azeroth: Forever, https://sreyesmaps.com/),
downloaded from his own map pages and shipped byte for byte (watermark and credits
untouched, sha256 pinned in SreyesMaps.kt), credited under each map. His terms
(https://sreyesmaps.com/post/proyecto-atlas-de-azeroth-forever): free use by all
projects and add-ons; keep the watermarks and credits; credit him; no profiting
from selling the maps or from EULA-banned services. See THIRD_PARTY_NOTICES. The
zero-art check allows exactly these four files.

No repo creation, push or publication is authorised by this inventory. Final
public release is held until those issues and the user's separate approval are
resolved. Do not promise an upstream source offer on behalf of DS Forever.
