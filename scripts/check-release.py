#!/usr/bin/env python3
"""The last check before evadeclient.com goes live (run by .github/workflows/release.yml, and by hand before a push).

Checks that site/ is a consistent, intact release:
  * every file version.json lists exists in site/ at a plain path, with the SHA-256 (and size) it lists;
  * the versions in version.json match the source (gradle.properties, installer/build.gradle, clips/build.gradle);
  * the release signature: if the launcher on the site carries a release key, or the source does, version.json must
    come with version.json.sig signed by one of those keys. A launcher with a key refuses an unsigned list, so
    publishing one without a valid signature would stop every such launcher from updating. This refuses that.

    python3 scripts/check-release.py            # integrity and versions; checks a signature if one is there
    python3 scripts/check-release.py --signed   # also requires version.json.sig to verify (after signing)

Needs only Python 3 and the openssl command (3.0 or later, for Ed25519). Exits 1 with the reasons on any failure.
"""
import base64
import hashlib
import json
import os
import re
import subprocess
import sys
import tempfile
import zipfile

ROOT = os.path.normpath(os.path.join(os.path.dirname(os.path.abspath(__file__)), ".."))
SITE = os.path.join(ROOT, "site")
MANIFEST_SRC = "installer/src/main/java/net/evadeclient/installer/ReleaseManifest.java"
MANIFEST_CLASS = "net/evadeclient/installer/ReleaseManifest.class"
SAFE_FILE = re.compile(r"[A-Za-z0-9][A-Za-z0-9._-]*(/[A-Za-z0-9][A-Za-z0-9._-]*)*")
# A raw 32-byte Ed25519 key in base64 is 43 characters and one "=".
KEY = re.compile(rb"(?<![A-Za-z0-9+/=])[A-Za-z0-9+/]{43}=(?![A-Za-z0-9+/=])")
SPKI_HEADER = bytes.fromhex("302a300506032b6570032100")

problems, notes = [], []


def read(path):
    with open(os.path.join(ROOT, path), encoding="utf-8") as f:
        return f.read()


def sha256(path):
    h = hashlib.sha256()
    with open(path, "rb") as f:
        for chunk in iter(lambda: f.read(1 << 20), b""):
            h.update(chunk)
    return h.hexdigest()


def kb(path):
    return f"{os.path.getsize(path) // 1024} KB"


def entries(node, where="version.json"):
    """Every {"file": ..., "sha256": ...} object in the release list, with where it sits."""
    if isinstance(node, dict):
        if "file" in node:
            yield where, node
        for k, v in node.items():
            yield from entries(v, f"{where}.{k}")


def check_files(manifest):
    seen = 0
    for where, e in entries(manifest):
        f, sha = e.get("file"), e.get("sha256")
        if not isinstance(f, str) or ".." in f or not SAFE_FILE.fullmatch(f):
            problems.append(f"{where}: file {f!r} isn't a plain path on the site")
            continue
        path = os.path.join(SITE, f)
        if not os.path.isfile(path):
            problems.append(f"{where}: {f} is listed but isn't in site/")
            continue
        if not isinstance(sha, str) or not re.fullmatch(r"[0-9a-fA-F]{64}", sha):
            problems.append(f"{where}: {f} has no SHA-256")
            continue
        actual = sha256(path)
        if actual != sha.lower():
            problems.append(f"{where}: {f} is {actual}, but version.json lists {sha}")
        if "size" in e and e["size"] != kb(path):
            problems.append(f"{where}: {f} is {kb(path)}, but version.json lists {e['size']}")
        seen += 1
    notes.append(f"{seen} listed files match their SHA-256")


def source_version(path, pattern):
    m = re.search(pattern, read(path), re.M)
    return m.group(1).strip() if m else None


def check_versions(m):
    want = {
        "client (gradle.properties mod_version)": (m.get("version"), source_version("gradle.properties", r"^mod_version=(.+)$")),
        "launcher (installer/build.gradle)": ((m.get("installer") or {}).get("version"),
                                              source_version("installer/build.gradle", r"^version = '([^']+)'")),
        "Clips (clips/build.gradle)": ((m.get("clips") or {}).get("version"),
                                       source_version("clips/build.gradle", r"^version = '([^']+)'")),
    }
    for name, (listed, src) in want.items():
        if listed != src:
            problems.append(f"{name}: version.json lists {listed!r}, the source says {src!r}. Rebuild with scripts/build-site.sh")
    v = m.get("version")
    # Every Minecraft version ships the same Evade release (one changelog, one version number).
    for mc, b in (m.get("versions") or {}).items():
        if not isinstance(b, dict) or b.get("version") != v:
            problems.append(f"versions.{mc}: Evade {(b or {}).get('version')!r}, but the main build is {v!r}. Rebuild with scripts/build-site.sh (JDK25 set)")
    # The launcher's Versions page offers every Minecraft version in GameVersions.java: each needs its build here.
    gv = open(os.path.join(ROOT, "installer/src/main/java/net/evadeclient/installer/GameVersions.java"), encoding="utf-8").read()
    for mc in re.findall(r'new Version\("([0-9.]+)"', gv):
        if mc != m.get("minecraft") and mc not in (m.get("versions") or {}):
            problems.append(f"versions.{mc}: missing from version.json, but the launcher offers Minecraft {mc}. Rebuild with scripts/build-site.sh (JDK25 set)")
    latest = os.path.join(SITE, m.get("file") or "downloads/evade-client-latest.jar")
    numbered = os.path.join(SITE, "downloads", f"evade-client-{v}.jar")
    if os.path.isfile(numbered) and os.path.isfile(latest) and sha256(numbered) != sha256(latest):
        problems.append(f"downloads/evade-client-{v}.jar differs from {m.get('file')}")


def source_keys():
    src = read(MANIFEST_SRC)
    m = re.search(r"PUBLIC_KEYS\s*=\s*\{([^}]*)\}", src)
    if not m:
        problems.append(f"{MANIFEST_SRC}: PUBLIC_KEYS not found")
        return []
    keys = re.findall(r'"([^"]*)"', m.group(1))
    for k in keys:
        try:
            ok = len(base64.b64decode(k, validate=True)) == 32
        except Exception:
            ok = False
        if not ok:
            problems.append(f"{MANIFEST_SRC}: {k!r} isn't a base64 32-byte Ed25519 key")
    return [k for k in keys if k]


def shipped_keys(manifest):
    """Release keys inside the launcher jar the site serves (what launchers out there will actually enforce)."""
    f = ((manifest.get("installer") or {}).get("jar") or {}).get("file")
    path = os.path.join(SITE, f) if f else None
    if not path or not os.path.isfile(path):
        return []
    try:
        with zipfile.ZipFile(path) as z:
            data = z.read(MANIFEST_CLASS)
    except (KeyError, zipfile.BadZipFile):
        problems.append(f"{f}: no {MANIFEST_CLASS} in it, so its release keys can't be checked")
        return []
    keys = []
    for raw in KEY.findall(data):
        try:
            if len(base64.b64decode(raw)) == 32:
                keys.append(raw.decode())
        except Exception:
            pass
    return keys


def verify(body_path, sig_b64, key_b64):
    der = SPKI_HEADER + base64.b64decode(key_b64)
    pem = "-----BEGIN PUBLIC KEY-----\n" + base64.b64encode(der).decode() + "\n-----END PUBLIC KEY-----\n"
    with tempfile.TemporaryDirectory() as d:
        kp, sp = os.path.join(d, "k.pem"), os.path.join(d, "s.bin")
        with open(kp, "w") as f:
            f.write(pem)
        try:
            sig = base64.b64decode(sig_b64.strip(), validate=True)
        except Exception:
            return False
        with open(sp, "wb") as f:
            f.write(sig)
        r = subprocess.run(["openssl", "pkeyutl", "-verify", "-pubin", "-inkey", kp, "-rawin",
                            "-in", body_path, "-sigfile", sp], capture_output=True)
        return r.returncode == 0


def check_signature(manifest, require):
    body = os.path.join(SITE, "version.json")
    sig_path = os.path.join(SITE, "version.json.sig")
    src, shipped = source_keys(), shipped_keys(manifest)
    keys = list(dict.fromkeys(shipped + src))
    sig = open(sig_path).read() if os.path.isfile(sig_path) else None

    if sig is None:
        if shipped:
            problems.append("the launcher on the site enforces signatures, but there is no version.json.sig: "
                            "every launcher with the key would stop updating")
        elif require:
            problems.append("--signed: version.json.sig is missing")
        elif src:
            notes.append("unsigned: the source has release keys, so this must be signed before it is published")
        else:
            notes.append("unsigned (no launcher checks signatures yet)")
        return

    if not keys:
        notes.append("version.json.sig present; no launcher has a key yet, so nothing can check it")
        return
    good = [k for k in keys if verify(body, sig, k)]
    if not good:
        problems.append("version.json.sig doesn't match version.json for any release key. "
                        "Sign the final version.json (after every other change to it)")
    else:
        notes.append(f"version.json.sig verifies with key {good[0][:8]}...")
    missing = [k for k in shipped if k not in src]
    if missing:
        notes.append(f"the launcher on the site has {len(missing)} key(s) the source doesn't; it will be replaced by the next launcher build")


def main():
    require = "--signed" in sys.argv[1:]
    try:
        with open(os.path.join(SITE, "version.json"), "rb") as f:
            manifest = json.loads(f.read().decode("utf-8"))
    except Exception as e:
        print(f"site/version.json can't be read: {e}")
        return 1
    check_files(manifest)
    check_versions(manifest)
    check_signature(manifest, require)
    for n in notes:
        print(f"  ok    {n}")
    for p in problems:
        print(f"  FAIL  {p}")
    print("Release check: " + ("FAILED" if problems else "passed"))
    return 1 if problems else 0


if __name__ == "__main__":
    sys.exit(main())
