#!/usr/bin/env bash
# Read-only preflight followed by optional native compile. Never produces a mod jar.
set -euo pipefail
cd "$(dirname "$0")"
if [[ $# != 3 ]]; then echo "Usage: $0 RC22.jar TaCZ.jar 21.1.x" >&2; exit 2; fi
rc=$(realpath "$1"); tacz=$(realpath "$2"); neo=$3
[[ "$neo" =~ ^21\.1\.[0-9]+$ ]] || { echo 'Specify the exact server NeoForge version (21.1.x)' >&2; exit 2; }
[[ -f "$rc" && -f "$tacz" ]] || { echo 'Missing reference jar' >&2; exit 2; }
expected=$(tr -d '\r\n' < ../BASELINE_SHA256.txt)
actual=$(sha256sum "$rc" | cut -d' ' -f1)
[[ "$expected" == "$actual" ]] || { echo 'RC22 fingerprint mismatch' >&2; exit 3; }
python3 - "$rc" "$tacz" <<'PY'
import sys,zipfile,tomllib
for path,mid,version in [(sys.argv[1],'pokecontracts','3.7.2-RC22'),(sys.argv[2],'tacz','1.2.0')]:
    with zipfile.ZipFile(path) as z:
        bad=z.testzip()
        if bad: raise SystemExit('Damaged entry: '+bad)
        info=tomllib.loads(z.read('META-INF/neoforge.mods.toml').decode())
        if not any(m['modId']==mid and m['version']==version for m in info['mods']):
            raise SystemExit('Unexpected reference mod: '+path)
        print('Verified:',mid,version,len(z.namelist()),'entries')
PY
java -version
if ! javac -version 2>&1 | grep -Eq '^javac 21([.]|$)'; then echo 'JDK 21 required' >&2; exit 4; fi
if ! command -v gradle >/dev/null; then echo 'Native compile blocked: Gradle unavailable' >&2; exit 5; fi
# Use exact server version; no guessed version and no writes to the original jars.
gradle --no-daemon compileJava "-Pneo_version=$neo" "-Ptacz_jar=$tacz"
