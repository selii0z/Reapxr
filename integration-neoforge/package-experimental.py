#!/usr/bin/env python3
"""Build a separate, dedicated-server experiment from validated compiled outputs."""
import hashlib
import json
import pathlib
import sys
import tomllib
import zipfile

ROOT = pathlib.Path(__file__).resolve().parent
BUILD = ROOT / "build"
OUTPUT = BUILD / "libs" / "REAPXR-0.1.0-alpha16-experimental.jar"
TRIAL = "fr/reapxr/nativetest/"
HOSTS = {"DeathmatchTrial", "MultiPvpWorkspace", "GeneratedPvpWorkspace",
         "PvpTrialTerrain", "PvpChunkTickets", "TrialZombieTerrain"}
MIXINS = ("reapxr.inventory.mixins.json", "reapxr.curios.mixins.json")
DIMENSION = "data/reapxr_native_tests/dimension/pvp_trial.json"
MARKER = "reapxr/experimental-build.marker"

def main():
    # The diagnostic input is not modified or relabelled as playable.
    diagnostic = BUILD / "libs" / "REAPXR-diagnostic-0.1.0-dev.jar"
    entries = {}
    def add(name, data):
        if name in entries:
            raise ValueError(f"Duplicate packaged entry: {name}")
        entries[name] = data
    with zipfile.ZipFile(diagnostic) as z:
        if z.testzip() is not None or b"REAPXR-Gameplay: disabled" not in z.read("META-INF/MANIFEST.MF"):
            raise ValueError("Invalid diagnostic input")
        for name in z.namelist():
            if not name.endswith("/"):
                add(name, z.read(name))
    for name in HOSTS:
        root = BUILD / "classes/java/nativeTest" / TRIAL
        primary = root / (name + ".class")
        if not primary.is_file():
            raise ValueError(f"Missing compiled host: {name}")
        for path in [primary, *sorted(root.glob(name + "$*.class"))]:
            add(TRIAL + path.name, path.read_bytes())
    for path in sorted((BUILD / "classes/java/optionalMixins").rglob("*.class")):
        name = path.relative_to(BUILD / "classes/java/optionalMixins").as_posix()
        if "/mixin/" in name and "/client/" not in name:
            add(name, path.read_bytes())
    for name in MIXINS:
        config = json.loads((ROOT / "optional-mixins" / name).read_text())
        config["plugin"] = "fr.reapxr.games.neoforge.ExperimentalMixinPlugin"
        add(name, json.dumps(config, indent=2).encode())
    add(DIMENSION, (ROOT / "src/nativeTest/resources" / DIMENSION).read_bytes())
    add(MARKER, b"Experimental dedicated host; automatic dedicated activation; test server only.\n")
    meta = entries["META-INF/neoforge.mods.toml"].decode()
    meta = meta.replace('version="0.1.0-dev"', 'version="0.1.0-alpha16"')
    meta = meta.replace("Development bootstrap; gameplay disabled pending native validation.",
                        "Experimental test arenas. Dedicated test server only; automatic activation.")
    meta += '\n[[dependencies.reapxr]]\nmodId="curios"\ntype="required"\nversionRange="[9.5.1+1.21.1]"\nordering="AFTER"\nside="BOTH"\n'
    for name in MIXINS:
        meta += f'\n[[mixins]]\nconfig="{name}"\n'
    entries["META-INF/neoforge.mods.toml"] = meta.encode()
    entries["META-INF/MANIFEST.MF"] = (
        "Manifest-Version: 1.0\r\nREAPXR-Gameplay: experimental\r\n"
        "Implementation-Version: 0.1.0-alpha16\r\n\r\n").encode()
    forbidden = ("com/tacz/", "fr/pokecontracts/", "net/minecraft/",
                 "net/neoforged/", "top/theillusivec4/curios/")
    if any(n.startswith(forbidden) for n in entries):
        raise ValueError("Foreign dependency bundled")
    for n in entries:
        if n.startswith(TRIAL) and n.split("/")[-1].split("$")[0].removesuffix(".class") not in HOSTS:
            raise ValueError("Native test leaked into package")
    required = {MARKER, DIMENSION, *MIXINS,
                "fr/reapxr/games/neoforge/ExperimentalMixinPlugin.class",
                "fr/reapxr/games/neoforge/mixin/InventoryPacketsMixin.class",
                "fr/reapxr/games/neoforge/mixin/PlayerTravelDropMixin.class",
                "fr/reapxr/games/neoforge/curios/mixin/CuriosPacketsMixin.class"}
    if not required.issubset(entries):
        raise ValueError("Missing experimental guards or resources")
    parsed = tomllib.loads(meta)
    if [(m["modId"], m["version"]) for m in parsed["mods"]] != [("reapxr", "0.1.0-alpha16")]:
        raise ValueError("Wrong experimental mod metadata")
    curios = [dep for dep in parsed["dependencies"]["reapxr"] if dep["modId"] == "curios"]
    if len(curios) != 1 or curios[0]["versionRange"] != "[9.5.1+1.21.1]":
        raise ValueError("Curios dependency must match the installed literal mod version")
    OUTPUT.parent.mkdir(parents=True, exist_ok=True)
    staged = OUTPUT.with_suffix(".tmp")
    try:
        with zipfile.ZipFile(staged, "w", compression=zipfile.ZIP_DEFLATED) as z:
            for name, data in sorted(entries.items()):
                info = zipfile.ZipInfo(name, (1980, 1, 1, 0, 0, 0))
                info.compress_type = zipfile.ZIP_DEFLATED
                z.writestr(info, data)
        with zipfile.ZipFile(staged) as z:
            if z.testzip() is not None or set(z.namelist()) != set(entries):
                raise ValueError("Archive verification failed")
        staged.replace(OUTPUT)
    finally:
        staged.unlink(missing_ok=True)
    digest = hashlib.sha256(OUTPUT.read_bytes()).hexdigest()
    OUTPUT.with_suffix(".jar.sha256").write_text(f"{digest}  {OUTPUT.name}\n")
    print("Experimental candidate assembled; packaged boot verification still required:", OUTPUT)

if __name__ == "__main__":
    try:
        main()
    except Exception as exc:
        print("Experimental packaging blocked:", exc, file=sys.stderr)
        sys.exit(1)
