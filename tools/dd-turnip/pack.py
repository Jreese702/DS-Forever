"""Package DroidDeck's DD-Turnip 1.1.0 (prebuilt, unmodified) in DS Forever's driver-zip layout.

Run: python -I tools/dd-turnip/pack.py <the unpacked DD-Turnip-v1.1.0.zip folder: android/, LICENSES/, NOTICE, manifest.json> <output dir>

The driver library is copied byte for byte (its sha256 is checked against the release's own manifest.json and the pin below); only
meta.json is ours: its "name" is the adrenotools folder DS Forever unpacks into (no spaces), the other fields are DroidDeck's.
Layout matches turnip-test-mesa-26.3.1.zip: flat entries, meta.json, licence texts, NOTICE, SOURCE.txt.
The entries' times are fixed, so the same input gives the same zip (pinned in tools/components-test-drivers.sha256).
Reads the input as data only; nothing in it is run.
"""
import hashlib, json, os, sys, zipfile

B = sys.argv[1]
OUT = sys.argv[2]
ZIP = os.path.join(OUT, "dd-turnip-1.1.0.zip")
DT = (2026, 12, 2, 0, 0, 0)
SO_SHA = "8ff59dfd971df76eac00217adf18b816e0062fb7126aadfe7191d167389fe9c7"
RELEASE_ZIP_SHA = "2910f39c5e642425227adf106a7863d217622e694be96bece6d800392905d0b6"
MESA_COMMIT = "15c6fd6181711ab13fe71fe711085287027f80df"


def sha(p):
    return hashlib.sha256(open(p, "rb").read()).hexdigest()


so = os.path.join(B, "android", "libvulkan_freedreno.so")
manifest = json.load(open(os.path.join(B, "manifest.json"), encoding="utf-8"))
up_meta = json.load(open(os.path.join(B, "android", "meta.json"), encoding="utf-8"))
so_sha = sha(so)
if so_sha != SO_SHA or manifest["drivers"]["android"]["sha256"] != SO_SHA:
    sys.exit(f"libvulkan_freedreno.so is {so_sha}, not DD-Turnip v1.1.0's {SO_SHA}")
if manifest["mesa"]["commit"] != MESA_COMMIT or up_meta.get("libraryName") != "libvulkan_freedreno.so":
    sys.exit("not the DD-Turnip v1.1.0 release this script was written for")

meta = {
    "schemaVersion": 1,
    "name": "DD-Turnip-1.1.0",
    "description": "OPT-IN TEST: DroidDeck's DD-Turnip v1.1.0 (" + up_meta["description"] + "), unmodified. GPL-3.0; see NOTICE and SOURCE.txt.",
    "author": up_meta["author"],
    "packageVersion": up_meta["packageVersion"],
    "vendor": up_meta["vendor"],
    "driverVersion": up_meta["driverVersion"],
    "minApi": up_meta["minApi"],
    "libraryName": up_meta["libraryName"],
}

source_txt = f"""DD-Turnip-1.1.0 - source and provenance record

Binary: DroidDeck's DD-Turnip v1.1.0 Android driver, UNMODIFIED
  release asset DD-Turnip-v1.1.0.zip (sha256 {RELEASE_ZIP_SHA}),
  android/libvulkan_freedreno.so sha256 {so_sha}
  (the release manifest.json's value; byte-identical to the DD-Turnip-Emu v1.1.0 library)
  Only meta.json differs from the release: "name" is DS Forever's adrenotools folder,
  "description" says so; author, vendor, driverVersion, minApi, libraryName are DroidDeck's.
Built from: Mesa 27.0.0-devel at {MESA_COMMIT}
  (https://gitlab.freedesktop.org/mesa/mesa) with the DD-Turnip patch set.
Corresponding Source (GPL-3.0 section 6): DD-Turnip-v1.1.0-source.tar.xz, published with the
  driver at https://github.com/Droid-Deck/Drivers-CI/releases/tag/DD-Turnip-v1.1.0
  (Mesa at that commit in mesa/, the patches and build scripts in drivers/).
Licences: Mesa is under the MIT license, with the exceptions its files name (texts here:
  MIT, Apache-2.0, BSL-1.0, SGI-B-2.0, GPL-2.0-only, GPL-1.0-or-later, the Linux-Syscall-Note
  exception, Mesa's docs/license.rst as mesa-docs-license.rst). The DD-Turnip patch set, and
  so this driver, is distributed under the GNU General Public License version 3
  (LICENSE-GPL-3.0.txt). DroidDeck's own NOTICE is included unchanged.
Exports: HMI only (no vk_icd* entrypoints).
"""

os.makedirs(OUT, exist_ok=True)
if os.path.exists(ZIP):
    os.remove(ZIP)


def add(z, name, data):
    zi = zipfile.ZipInfo(name, DT)
    zi.compress_type = zipfile.ZIP_DEFLATED
    zi.external_attr = 0o644 << 16
    z.writestr(zi, data, compresslevel=9)


lic = os.path.join(B, "LICENSES")
mesa = os.path.join(lic, "mesa")
with zipfile.ZipFile(ZIP, "w") as z:
    add(z, "libvulkan_freedreno.so", open(so, "rb").read())
    add(z, "meta.json", json.dumps(meta, indent=2) + "\n")
    add(z, "NOTICE", open(os.path.join(B, "NOTICE"), "rb").read())
    add(z, "LICENSE-GPL-3.0.txt", open(os.path.join(lic, "GPL-3.0.txt"), "rb").read())
    for f in ("Apache-2.0", "BSL-1.0", "GPL-1.0-or-later", "GPL-2.0-only", "MIT", "SGI-B-2.0"):
        add(z, "LICENSE-" + f, open(os.path.join(mesa, f), "rb").read())
    add(z, "LICENSE-Linux-Syscall-Note", open(os.path.join(mesa, "exceptions", "Linux-Syscall-Note"), "rb").read())
    add(z, "mesa-docs-license.rst", open(os.path.join(mesa, "license.rst"), "rb").read())
    add(z, "SOURCE.txt", source_txt)

print(ZIP, os.path.getsize(ZIP), sha(ZIP))
print("so", os.path.getsize(so), so_sha)
