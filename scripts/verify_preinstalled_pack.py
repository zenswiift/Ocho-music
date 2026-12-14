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
all_dex = b"".join(dex)
missing = []
for pid, entry in providers:
    descriptor = ("L" + entry.replace(".", "/") + ";").encode()
    found = descriptor in all_dex
    print(f"{'OK' if found else 'MISSING'} {pid}: {entry}")
    if not found:
        missing.append((pid, entry))
print(f"Pack {pack_id} ({pack_name}) API {api}: {len(providers)} providers, {len(dex)} DEX files")
if missing:
    raise SystemExit("provider entry class(es) are absent from the embedded APK")
