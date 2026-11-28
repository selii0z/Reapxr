#!/usr/bin/env python3
"""Portable native compile / diagnostic packaging, never a playable release. Python >= 3.11."""
import argparse
import hashlib
import os
import pathlib
import re
import shutil
import subprocess
import sys
import tempfile
import tomllib
import urllib.request
import zipfile

ROOT = pathlib.Path(__file__).resolve().parent
EXPECTED = 'REAPXR-diagnostic-0.1.0-dev.jar'
TACZ_API = ('com/tacz/guns/api/TimelessAPI.class', 'com/tacz/guns/api/item/IGun.class',
            'com/tacz/guns/api/entity/IGunOperator.class', 'com/tacz/guns/api/event/common/EntityHurtByGunEvent.class')


TACZ_FILE = 'tacz-neoforge-1.21.1-1.2.0.jar'
TACZ_URL = f'https://cdn.modrinth.com/data/SzzJttH8/versions/O2Pfsh6w/{TACZ_FILE}'
TACZ_SHA256 = 'b01384895b51a32e65ae9e2de6b99fa92b2f9285c2dafcac2112932fc93bff21'


def pinned_tacz():
    cache = ROOT / '.gradle' / 'reapxr'
    cache.mkdir(parents=True, exist_ok=True)
    target = cache / TACZ_FILE
    if target.is_file():
        with target.open('rb') as stream:
            if hashlib.file_digest(stream, 'sha256').hexdigest() == TACZ_SHA256:
                return target
    with tempfile.NamedTemporaryFile(dir=cache, delete=False) as temp:
        staged = pathlib.Path(temp.name)
    try:
        with urllib.request.urlopen(TACZ_URL, timeout=120) as source, staged.open('wb') as dest:
            shutil.copyfileobj(source, dest)
        with staged.open('rb') as stream:
            if hashlib.file_digest(stream, 'sha256').hexdigest() != TACZ_SHA256:
                raise ValueError('Official TaCZ download failed SHA-256 verification')
        staged.replace(target)
    finally:
        staged.unlink(missing_ok=True)
    return target


def check_version(version):
    if not re.fullmatch(r'21\.1\.[0-9]+', version):
        raise ValueError('Specify exact NeoForge 21.1.x version, not a range')


def metadata(z):
    if z.testzip() is not None:
        raise ValueError('Corrupt JAR')
    names = z.namelist()
    if len(names) != len(set(names)):
        raise ValueError('Duplicate JAR entries')
    return tomllib.loads(z.read('META-INF/neoforge.mods.toml').decode('utf-8'))


def check_tacz(path):
    with zipfile.ZipFile(path) as z:
        info = metadata(z)
        if not any(m.get('modId') == 'tacz' and m.get('version') == '1.2.0' for m in info.get('mods', [])):
            raise ValueError('Expected standalone TaCZ 1.2.0 JAR with literal mod metadata')
        if not set(TACZ_API).issubset(z.namelist()):
            raise ValueError('TaCZ API classes missing')


def check_diagnostic(path):
    with zipfile.ZipFile(path) as z:
        info = metadata(z)
        if [(m.get('modId'),m.get('version')) for m in info.get('mods', [])] != [('reapxr','0.1.0-dev')]:
            raise ValueError('Unexpected packaged mod identity')
        names = set(z.namelist())
        required = {'fr/reapxr/games/neoforge/ReapxrMod.class',
                    'fr/reapxr/games/neoforge/ReapxrDiagnosticHooks.class',
                    'fr/reapxr/games/zombies/ZombieRun.class', 'reapxr/guns.tsv'}
        if not required.issubset(names) or not any(n.startswith('assets/reapxr/') and n.endswith('.png') for n in names):
            raise ValueError('Incomplete diagnostic package')
        if any(n.startswith(('com/tacz/', 'fr/pokecontracts/', 'net/minecraft/', 'net/neoforged/', 'top/theillusivec4/curios/')) for n in names):
            raise ValueError('Foreign dependency bundled')
        if any(n.endswith('.mixins.json') for n in names) or info.get('mixins'):
            raise ValueError('Diagnostic package must not activate mixins')
        if b'REAPXR-Gameplay: disabled' not in z.read('META-INF/MANIFEST.MF').splitlines():
            raise ValueError('Missing diagnostic marker')


def main():
    p = argparse.ArgumentParser(description=__doc__)
    p.add_argument('--neo-version', default='21.1.249', help='Exact NeoForge version (default: AllTheMons server 21.1.249)')
    p.add_argument('--tacz-jar', type=pathlib.Path, help='Use a local TaCZ 1.2.0 JAR instead of the pinned download')
    wrapper = ROOT / ('gradlew.bat' if os.name == 'nt' else 'gradlew')
    p.add_argument('--gradle', default=str(wrapper), help='Gradle executable (default: project wrapper)')
    p.add_argument('--diagnostic-jar', action='store_true', help='Explicitly package non-playable diagnostic mod after native compilation')
    p.add_argument('--preflight-only', action='store_true')
    args = p.parse_args()
    try:
        check_version(args.neo_version)
        tacz_jar = args.tacz_jar.resolve(strict=True) if args.tacz_jar else pinned_tacz()
        check_tacz(tacz_jar)
        version = subprocess.run(['javac','-version'], capture_output=True,text=True,check=True)
        if not re.search(r'\bjavac 21(?:\.|\s|$)', version.stdout+version.stderr):
            raise ValueError('JDK 21 required')
        gradle = shutil.which(args.gradle)
        if not gradle:
            raise ValueError('Gradle executable unavailable; restore the project wrapper or pass --gradle')
        print('Preflight OK: exact NeoForge version, TaCZ 1.2.0 API, JDK 21 and Gradle located.',flush=True)
        if args.preflight_only:
            return 0
        cmd = [gradle, '--no-daemon', 'clean', 'compileJava', 'compileOptionalMixinsJava', 'processResources',
               f'-Pneo_version={args.neo_version}', f'-Ptacz_jar={tacz_jar}',
               '-Pdiagnostic_jar='+str(args.diagnostic_jar).lower()]
        if args.diagnostic_jar:
            cmd.append('jar')
        subprocess.run(cmd,cwd=ROOT,check=True)
        if args.diagnostic_jar:
            artifact = ROOT / 'build/libs' / EXPECTED
            check_diagnostic(artifact)
            print('Diagnostic package verified (NOT playable):', artifact)
        else:
            print('Native compile successful; no JAR requested.')
        return 0
    except (OSError,ValueError,KeyError,zipfile.BadZipFile,subprocess.CalledProcessError) as ex:
        print('Native build blocked:',ex,file=sys.stderr)
        return 1

if __name__ == '__main__':
    sys.exit(main())
