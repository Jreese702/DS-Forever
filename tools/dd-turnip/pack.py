"""Package DD-Turnip 1.1.0 as rebuilt by DS Forever, in DS Forever's driver-zip layout.

Run: python -I tools/dd-turnip/pack.py <the unpacked DD-Turnip-v1.1.0.zip folder: LICENSES/, NOTICE, manifest.json>
                                       <build_dd_turnip.sh's pack-input folder> <output dir>

The library is OURS: built by tools/dd-turnip/build_dd_turnip.sh from DroidDeck's DD-Turnip-v1.1.0-source.tar.xz (sha256 pinned
below) with the DD-Turnip android patch series kept and our vk_icd export patch on top. DroidDeck's release zip supplies only the
notice and licence texts. meta.json is ours: "name" is the adrenotools folder DS Forever unpacks into (a NEW name, so a device that
unpacked the earlier prebuilt test zip unpacks this one fresh); driverVersion says it is our rebuild.
Layout matches turnip-test-mesa-26.3.1.zip: flat entries, meta.json, licence texts, NOTICE, our diff, SOURCE.txt.
The entries' times are fixed, so the same input gives the same zip (pinned in tools/components-test-drivers.sha256).
Reads its inputs as data only; nothing in them is run.
"""
import hashlib, json, os, sys, zipfile

REL, B, OUT = sys.argv[1], sys.argv[2], sys.argv[3]
ZIP = os.path.join(OUT, "dd-turnip-1.1.0.zip")
DT = (2026, 12, 2, 0, 0, 0)
NAME = "DD-Turnip-1.1.0-DSF-ICD"
VERSION = "DD-Turnip-v1.1.0-dsf-icd"
SOURCE_SHA = "3738919052d479f603dabd79263ae06ae0a8a8af28f20976c44293d2751e7590"
SOURCE_SIZE = 29859212
RELEASE_ZIP_SHA = "2910f39c5e642425227adf106a7863d217622e694be96bece6d800392905d0b6"
PREBUILT_SO_SHA = "8ff59dfd971df76eac00217adf18b816e0062fb7126aadfe7191d167389fe9c7"
MESA_COMMIT = "15c6fd6181711ab13fe71fe711085287027f80df"
DIFF = "0001-android-export-vk_icd-entrypoints.diff"


def sha(p):
    return hashlib.sha256(open(p, "rb").read()).hexdigest()


manifest = json.load(open(os.path.join(REL, "manifest.json"), encoding="utf-8"))
if manifest["mesa"]["commit"] != MESA_COMMIT or manifest["tag"] != "DD-Turnip-v1.1.0":
    sys.exit("not the DD-Turnip v1.1.0 release this script was written for")
so = os.path.join(B, "libvulkan_freedreno.so")
so_sha = sha(so)
series = open(os.path.join(B, "series-android.txt"), encoding="utf-8").read().split()
here = os.path.dirname(os.path.abspath(__file__))
diff = open(os.path.join(B, DIFF), "rb").read()
if diff != open(os.path.join(here, "..", "turnip-test", DIFF), "rb").read():
    sys.exit("the build's vk_icd diff is not tools/turnip-test's")

meta = {
    "schemaVersion": 1,
    "name": NAME,
    "description": "OPT-IN TEST: DroidDeck's DD-Turnip v1.1.0 (Mesa 27.0.0-devel 15c6fd6181 + the DD-Turnip patch set), rebuilt by "
                   "DS Forever from DroidDeck's source with one local change exporting the vk_icd* loader entrypoints. GPL-3.0; "
                   "see NOTICE and SOURCE.txt.",
    "author": "DroidDeck (DD-Turnip), Mesa contributors; DS Forever local build (vk_icd export patch only)",
    "packageVersion": "1",
    "vendor": "Mesa",
    "driverVersion": VERSION,
    "minApi": 29,
    "libraryName": "libvulkan_freedreno.so",
}

source_txt = f"""{NAME} - source and build record

Built by DS Forever from DroidDeck's DD-Turnip v1.1.0 source:
  DD-Turnip-v1.1.0-source.tar.xz ({SOURCE_SIZE} B, sha256 {SOURCE_SHA}),
  https://github.com/Droid-Deck/Drivers-CI/releases/tag/DD-Turnip-v1.1.0
  = Mesa 27.0.0-devel at {MESA_COMMIT} (mesa/) plus the DD-Turnip patch set (drivers/).
Kept: the DD-Turnip patch series for the android target, applied in series.json's order:
  {chr(10).join('  ' + s for s in series).lstrip()}
Local change: {DIFF} (in this zip; tools/turnip-test/mkpatch.py).
  Exports vk_icdGetInstanceProcAddr, vk_icdGetPhysicalDeviceProcAddr and
  vk_icdNegotiateLoaderICDInterfaceVersion next to HMI. No other source change.
Recipe: tools/dd-turnip/build_dd_turnip.sh (DS Forever's repository), then tools/dd-turnip/pack.py.
Toolchain: Android NDK r27c (27.2.12479018), target aarch64-linux-android29, meson 1.10.1,
  --wrap-mode=nofallback, -Dplatform-sdk-version=29, the same Meson options as our Mesa 26.3.1
  test driver plus -Dvideo-codecs= and DroidDeck's C flags (-D__ANDROID__ -Wno-error ...).
libvulkan_freedreno.so sha256 {so_sha}
  (DroidDeck's own prebuilt android library, NOT shipped here, is {PREBUILT_SO_SHA};
  their release zip {RELEASE_ZIP_SHA} supplied NOTICE and the licence texts)
Corresponding Source (GPL-3.0 section 6): the source tarball above plus {DIFF}. DS Forever
  will host its own copy of the tarball beside the release that carries this driver; until
  then it is DroidDeck's, at the release above.
Licences: Mesa is under the MIT license, with the exceptions its files name (texts here:
  MIT, Apache-2.0, BSL-1.0, SGI-B-2.0, GPL-2.0-only, GPL-1.0-or-later, the Linux-Syscall-Note
  exception, Mesa's docs/license.rst as mesa-docs-license.rst). The DD-Turnip patch set, and
  so this driver, is distributed under the GNU General Public License version 3
  (LICENSE-GPL-3.0.txt). DroidDeck's NOTICE is included unchanged.
"""

os.makedirs(OUT, exist_ok=True)
if os.path.exists(ZIP):
    os.remove(ZIP)


def add(z, name, data):
    zi = zipfile.ZipInfo(name, DT)
    zi.compress_type = zipfile.ZIP_DEFLATED
    zi.external_attr = 0o644 << 16
    z.writestr(zi, data, compresslevel=9)


lic = os.path.join(REL, "LICENSES")
mesa = os.path.join(lic, "mesa")
with zipfile.ZipFile(ZIP, "w") as z:
    add(z, "libvulkan_freedreno.so", open(so, "rb").read())
    add(z, "meta.json", json.dumps(meta, indent=2) + "\n")
    add(z, "NOTICE", open(os.path.join(REL, "NOTICE"), "rb").read())
    add(z, "LICENSE-GPL-3.0.txt", open(os.path.join(lic, "GPL-3.0.txt"), "rb").read())
    for f in ("Apache-2.0", "BSL-1.0", "GPL-1.0-or-later", "GPL-2.0-only", "MIT", "SGI-B-2.0"):
        add(z, "LICENSE-" + f, open(os.path.join(mesa, f), "rb").read())
    add(z, "LICENSE-Linux-Syscall-Note", open(os.path.join(mesa, "exceptions", "Linux-Syscall-Note"), "rb").read())
    add(z, "mesa-docs-license.rst", open(os.path.join(mesa, "license.rst"), "rb").read())
    add(z, DIFF, diff)
    add(z, "SOURCE.txt", source_txt)

print(ZIP, os.path.getsize(ZIP), sha(ZIP))
print("so", os.path.getsize(so), so_sha)
