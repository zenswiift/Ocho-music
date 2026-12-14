#!/usr/bin/env python3
"""Check that every preinstalled .ochopck provider entry exists in its embedded APK DEX."""
import io
import struct
import zipfile
import zlib
from pathlib import Path

PACK = Path("app/src/main/assets/packs/ocho-essentials.ochopck")
raw = PACK.read_bytes()
if raw[:4] != b"MPCK":
    raise SystemExit("bad pack magic")
version, flags, api, index_len = struct.unpack_from(">HHII", raw, 4)
if version != 1:
    raise SystemExit(f"unsupported pack format: {version}")
index_raw = raw[80:80 + index_len]
index = zlib.decompress(index_raw) if flags & 8 else index_raw
p = 0

def take(fmt):
    global p
    size = struct.calcsize(">" + fmt)
    value = struct.unpack_from(">" + fmt, index, p)[0]
    p += size
    return value

def string():
    global p
    n = take("i")
    if n < 0 or p + n > len(index):
        raise ValueError("bad string length")
    value = index[p:p+n].decode("utf-8")
    p += n
    return value

def optional():
    global p
    n = take("i")
    if n == -1:
        return None
    if n < 0 or p + n > len(index):
        raise ValueError("bad optional string length")
    value = index[p:p+n].decode("utf-8")
    p += n
    return value

def options():
    for _ in range(take("i")):
        string(); string(); string()

index_version = take("H")
pack_id, pack_name, pack_version = string(), string(), string()
take("i")
string(); string()
optional(); optional()
take("q"); take("q")
code_path, code_sha = string(), string()
for _ in range(take("i")): string()
optional(); optional(); optional()
providers = []
for _ in range(take("i")):
    pid, pname, display, desc = string(), string(), string(), string()
    take("q")
    entry = string()
    take("i"); p += 1
    optional(); optional(); optional(); optional(); optional()
    for _ in range(take("i")):
        string(); string(); options()
    for _ in range(take("i")):
        for __ in range(6): string()
        options()
    providers.append((pid, entry))
for _ in range(take("i")):
    string(); take("q"); string()
if index_version >= 2:
    for _ in range(take("i")):
        string(); optional(); optional(); optional(); optional(); p += 1

payload = raw[80 + index_len:]
with zipfile.ZipFile(io.BytesIO(payload)) as pack_zip:
    apk_bytes = pack_zip.read(code_path)
with zipfile.ZipFile(io.BytesIO(apk_bytes)) as apk:
    dex = [apk.read(n) for n in apk.namelist() if n == "classes.dex" or (n.startswith("classes") and n.endswith(".dex"))]
if not dex:
    raise SystemExit(f"{code_path} contains no DEX files")
def read_uleb128(blob, offset):
    value = shift = 0
    while True:
        byte = blob[offset]
        offset += 1
        value |= (byte & 0x7f) << shift
        if byte < 0x80:
            return value, offset
        shift += 7

def defined_classes(blob):
    if not blob.startswith(b"dex\\n"):
        return set()
    string_count, string_off = struct.unpack_from("<II", blob, 0x38)
    type_count, type_off = struct.unpack_from("<II", blob, 0x40)
    class_count, class_off = struct.unpack_from("<II", blob, 0x60)
    strings = []
    for i in range(string_count):
        data_off = struct.unpack_from("<I", blob, string_off + i * 4)[0]
        _, data_off = read_uleb128(blob, data_off)
        end = blob.index(b"\\0", data_off)
        strings.append(blob[data_off:end].decode("utf-8", errors="replace"))
    type_descriptors = [
        struct.unpack_from("<I", blob, type_off + i * 4)[0]
        for i in range(type_count)
    ]
    result = set()
    for i in range(class_count):
        class_idx = struct.unpack_from("<I", blob, class_off + i * 32)[0]
        result.add(strings[type_descriptors[class_idx]])
    print(f"DEX {blob[:8]!r}: {len(blob)} bytes, {string_count} strings, {type_count} types, {class_count} class defs")
    print("  sample classes:", ", ".join(sorted(result)[:12]))
    print("  legacy pack classes:", ", ".join(sorted(x for x in result if x.startswith("Lcom/mochyy/pack/"))[:20]) or "(none)")
    return result

classes = set()
for blob in dex:
    classes.update(defined_classes(blob))
missing = []
for pid, entry in providers:
    descriptor = "L" + entry.replace(".", "/") + ";"
    found = descriptor in classes
    print(f"{'OK' if found else 'MISSING'} {pid}: {entry}")
    if not found:
        missing.append((pid, entry))
print(f"Pack {pack_id} ({pack_name}) API {api}: {len(providers)} providers, {len(dex)} DEX files")
if missing:
    raise SystemExit("provider entry class(es) are absent from the embedded APK")
