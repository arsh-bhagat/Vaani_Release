"""Inspect matched release outputs after :app:bundleRelease. No device or external packages needed."""
from pathlib import Path
from hashlib import sha256
from struct import unpack_from
from xml.etree import ElementTree
from zipfile import ZipFile

build = Path(__file__).resolve().parents[1] / "app/build"
manifest = build / "intermediates/merged_manifest/release/processReleaseMainManifest/AndroidManifest.xml"
bundle = build / "outputs/bundle/release/app-release.aab"
android = "{http://schemas.android.com/apk/res/android}"
root = ElementTree.parse(manifest).getroot()
target = int(root.find("uses-sdk").get(android + "targetSdkVersion"))
permissions = {node.get(android + "name") for node in root if node.tag.startswith("uses-permission")}
forbidden = {"android.permission." + key for key in (
    "READ_PHONE_STATE", "READ_EXTERNAL_STORAGE", "WRITE_EXTERNAL_STORAGE", "MANAGE_EXTERNAL_STORAGE",
    "ACCESS_BACKGROUND_LOCATION", "READ_CONTACTS", "READ_SMS", "RECEIVE_SMS",
    "BLUETOOTH", "BLUETOOTH_ADMIN", "BLUETOOTH_ADVERTISE", "BLUETOOTH_SCAN", "BLUETOOTH_CONNECT"
)}
if target < 36 or permissions & forbidden:
    raise SystemExit(f"Review target {target} and restricted declarations {permissions & forbidden}")
application = root.find("application")
if (application.get(android + "allowBackup") != "false" or
        application.get(android + "usesCleartextTraffic") != "false" or
        application.get(android + "debuggable", "false") != "false" or
        application.get(android + "dataExtractionRules") != "@xml/data_extraction_rules"):
    raise SystemExit("Release application security settings changed")
if root.get("package") != "com.bithead.shelter":
    raise SystemExit("Unexpected release application ID")
paths = ElementTree.parse(build.parent / "src/main/res/xml/file_paths.xml").getroot()
if len(paths) != 1 or paths[0].tag != "cache-path" or paths[0].get("path") != "exports/":
    raise SystemExit("FileProvider may expose more than custody exports")
print(f"Target API {target}. Permissions:", *sorted(permissions), sep="\n")


def inspect_elf(name, data):
    if data[:4] != b"\x7fELF" or data[4] not in (1, 2) or data[5] != 1:
        raise ValueError(f"Unsupported ELF header in {name}")
    wide = data[4] == 2
    offset = unpack_from("<Q" if wide else "<I", data, 32 if wide else 28)[0]
    stride, count = unpack_from("<HH", data, 54 if wide else 42)
    # Android 16 KB page-size devices use 64-bit ABIs. Still inspect and report all 32-bit loads.
    page = 16384 if wide else 4096
    alignments = []
    for i in range(count):
        header = unpack_from("<IIQQQQQQ" if wide else "<IIIIIIII", data, offset + i * stride)
        if header[0] != 1:  # PT_LOAD
            continue
        position, address = header[2:4] if wide else header[1:3]
        alignments.append(header[-1])
        if (position - address) % page:
            raise ValueError(f"Non-congruent segment in {name}")
    if not alignments or min(alignments) < page:
        raise ValueError(f"Insufficient PT_LOAD alignment in {name}: {alignments}")
    print(f"{min(alignments):#x} {name}")


with ZipFile(bundle) as archive:
    libs = [name for name in archive.namelist() if name.endswith(".so")]
    if not libs or "base/assets/vosk-model-small-en-us-0.15.zip" not in archive.namelist():
        raise SystemExit("Expected native libraries and bundled English model")
    model = sha256()
    with archive.open("base/assets/vosk-model-small-en-us-0.15.zip") as stream:
        for chunk in iter(lambda: stream.read(65536), b""):
            model.update(chunk)
    if model.hexdigest() != "30f26242c4eb449f948e42cb302dd7a686cb29a3423a8367f99ff41780942498":
        raise SystemExit("Bundled English model checksum mismatch")
    for name in sorted(libs):
        inspect_elf(name, archive.read(name))
    print(f"Inspected {len(libs)} native libraries.")
