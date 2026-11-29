#!/usr/bin/env python3
"""Boot the disposable unified dedicated server, check its commands, and stop cleanly.
CI only; never points at a real server directory or connects to a public address."""
import argparse
import os
import shutil
import urllib.request
import pathlib
import secrets
import signal
import socket
import struct
import subprocess
import sys
import time
import tomllib
import zipfile
import hashlib

ROOT = pathlib.Path(__file__).resolve().parent
RUN = ROOT / "run" / "deathmatch-trial"
VERSION = "21.1.249"
PACKAGE = ROOT / "build/libs/REAPXR-0.1.0-alpha1-experimental.jar"
READY = "ready for /reapxr_pvp_trial start (all PvP maps available)"
STOPPED = "REAPXR unified trial shutdown complete"
ERRORS = ("Deathmatch trial boot failed", "Trial tick failed",
          "Trial shutdown recovery failed", "Trial warmup release failed")

def port():
    with socket.socket() as sock:
        sock.bind(("127.0.0.1", 0))
        return sock.getsockname()[1]

def read_exact(sock, count):
    data = bytearray()
    while len(data) < count:
        chunk = sock.recv(count - len(data))
        if not chunk:
            raise EOFError("RCON disconnected")
        data.extend(chunk)
    return bytes(data)

def receive(sock):
    size, = struct.unpack("<i", read_exact(sock, 4))
    if not 10 <= size <= 65536:
        raise ValueError("Invalid RCON frame")
    data = read_exact(sock, size)
    if data[-2:] != b"\0\0":
        raise ValueError("Invalid RCON terminator")
    rid, kind = struct.unpack("<ii", data[:8])
    return rid, kind, data[8:-2].decode("utf-8", errors="replace")

def send(sock, rid, kind, value):
    body = struct.pack("<ii", rid, kind) + value.encode() + b"\0\0"
    sock.sendall(struct.pack("<i", len(body)) + body)

def installed_command():
    # NeoForge's real installer, not ModDevGradle's development classpath.
    installer = RUN / "neoforge-installer.jar"
    url = f"https://maven.neoforged.net/releases/net/neoforged/neoforge/{VERSION}/neoforge-{VERSION}-installer.jar"
    with urllib.request.urlopen(url, timeout=120) as source, installer.open("wb") as target:
        shutil.copyfileobj(source, target)
    with (RUN / "install.log").open("wb") as output:
        try:
            subprocess.run(["java", "-jar", str(installer), "--installServer"], cwd=RUN,
                           stdout=output, stderr=subprocess.STDOUT, check=True, timeout=600)
        except (subprocess.CalledProcessError, subprocess.TimeoutExpired):
            print((RUN / "install.log").read_text(errors="replace")[-14000:], file=sys.stderr)
            raise
    installer.unlink()
    if not (RUN / "run.sh").is_file():
        raise RuntimeError("NeoForge installer did not produce run.sh")
    mods = RUN / "mods"
    mods.mkdir(exist_ok=True)
    # Exact same dependency versions used by the native tests.
    dependencies = ROOT / "build" / "experimental-dependencies"
    curios = list(dependencies.glob("*.jar"))
    if len(curios) != 1:
        raise RuntimeError("Expected exactly one pinned Curios artifact")
    with zipfile.ZipFile(curios[0]) as z:
        info = tomllib.loads(z.read("META-INF/neoforge.mods.toml").decode())
        actual = next(m["version"] for m in info["mods"] if m["modId"] == "curios")
    with zipfile.ZipFile(PACKAGE) as z:
        info = tomllib.loads(z.read("META-INF/neoforge.mods.toml").decode())
        required = next(d["versionRange"] for d in info["dependencies"]["reapxr"] if d["modId"] == "curios")
    if actual != "9.5.1+1.21.1" or required != f"[{actual}]":
        raise RuntimeError(f"Curios dependency mismatch: {actual} vs {required}")
    expected = PACKAGE.with_suffix(".jar.sha256").read_text().split()[0]
    if hashlib.sha256(PACKAGE.read_bytes()).hexdigest() != expected:
        raise RuntimeError("Alpha1 candidate digest mismatch")
    for jar in [PACKAGE, ROOT / ".gradle/reapxr/tacz-neoforge-1.21.1-1.2.0.jar", curios[0]]:
        shutil.copyfile(jar, mods / jar.name)
    (RUN / "user_jvm_args.txt").write_text("-Xmx3G\n-Dreapxr.experimental=true\n")
    return ["bash", "./run.sh", "nogui"]


def main():
    global RUN
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--installed", action="store_true", help="Test the assembled JAR on a fresh NeoForge installation")
    args = parser.parse_args()
    if args.installed:
        RUN = ROOT / "run" / "installed-alpha1"
    if RUN.exists():
        raise RuntimeError("Refusing to overwrite an existing trial directory")
    RUN.mkdir(parents=True)
    (RUN / "eula.txt").write_text("eula=true\n")
    server_port, rcon_port = port(), port()
    while rcon_port == server_port:
        rcon_port = port()
    password = secrets.token_hex(24)
    (RUN / "server.properties").write_text(
        f"server-ip=127.0.0.1\nserver-port={server_port}\n"
        f"enable-rcon=true\nrcon.port={rcon_port}\nrcon.password={password}\n"
        "online-mode=true\nenable-query=false\nlevel-name=world\n"
        "level-type=minecraft:flat\nview-distance=3\nsimulation-distance=3\n"
        "spawn-protection=0\nmax-players=2\n")
    log = RUN / "boot-smoke.log"
    command = ["./gradlew", "--no-daemon", "--console=plain", "runDeathmatchTrialServer",
               "-Pneo_version=21.1.249",
               f"-Ptacz_jar={ROOT / '.gradle/reapxr/tacz-neoforge-1.21.1-1.2.0.jar'}"]
    if args.installed:
        command = installed_command()
    with log.open("wb") as stream:
        process = subprocess.Popen(command, cwd=RUN if args.installed else ROOT, stdin=subprocess.DEVNULL,
                                   stdout=stream, stderr=subprocess.STDOUT, start_new_session=True)
        try:
            deadline = time.monotonic() + 240
            while time.monotonic() < deadline:
                output = log.read_text(errors="replace")
                if any(marker in output for marker in ERRORS):
                    raise RuntimeError("Unified server reported a runtime failure")
                if process.poll() is not None:
                    raise RuntimeError("Server exited before readiness")
                if READY in output:
                    break
                time.sleep(1)
            else:
                raise TimeoutError("Unified server readiness timeout")
            with socket.create_connection(("127.0.0.1", rcon_port), timeout=10) as sock:
                send(sock, 1, 3, password)
                rid, kind, _ = receive(sock)
                if rid != 1 or kind != 2:
                    raise RuntimeError("RCON authentication rejected")
                send(sock, 2, 2, "reapxr_trial_menu")
                rid, _, result = receive(sock)
                if rid != 2 or "/reapxr" not in result:
                    raise RuntimeError("Military menu not advertised")
                send(sock, 3, 2, "help reapxr_zombies")
                rid, _, result = receive(sock)
                if rid != 3 or "reapxr_zombies" not in result:
                    raise RuntimeError("Zombies commands unavailable")
                send(sock, 4, 2, "stop")
            if process.wait(timeout=90) != 0:
                raise RuntimeError("Dedicated server did not stop successfully")
            output = log.read_text(errors="replace")
            if STOPPED not in output or any(marker in output for marker in ERRORS):
                raise RuntimeError("Missing clean shutdown proof")
            if args.installed:
                # The candidate must be discovered as REAPXR, not a native-test mod.
                if "0.1.0-alpha1" not in output or "REAPXR native tests" in output:
                    raise RuntimeError("Installed alpha1 identity not verified")
            print("PASS: " + ("installed alpha1 JAR" if args.installed else "unified dedicated server")
                  + ", PvP menu, Zombies commands and clean shutdown")
        finally:
            if process.poll() is None:
                os.killpg(process.pid, signal.SIGTERM)
                try:
                    process.wait(timeout=10)
                except subprocess.TimeoutExpired:
                    os.killpg(process.pid, signal.SIGKILL)
                    process.wait()
            # Remove the ephemeral RCON password from the properties before retaining logs.
            props = RUN / "server.properties"
            props.write_text("\n".join(line for line in props.read_text().splitlines()
                                       if not line.startswith("rcon.password=")) + "\n")

if __name__ == "__main__":
    try:
        main()
    except Exception as exc:
        print("Dedicated smoke failed:", exc, file=sys.stderr)
        log = RUN / "boot-smoke.log"
        if log.is_file():
            print(log.read_text(errors="replace")[-18000:], file=sys.stderr)
        sys.exit(1)
