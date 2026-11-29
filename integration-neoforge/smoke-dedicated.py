#!/usr/bin/env python3
"""Boot the disposable unified dedicated server, check its commands, and stop cleanly.
CI only; never points at a real server directory or connects to a public address."""
import os
import pathlib
import secrets
import signal
import socket
import struct
import subprocess
import sys
import time

ROOT = pathlib.Path(__file__).resolve().parent
RUN = ROOT / "run" / "deathmatch-trial"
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

def main():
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
    with log.open("wb") as stream:
        process = subprocess.Popen(command, cwd=ROOT, stdin=subprocess.DEVNULL,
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
            print("PASS: unified dedicated server, PvP menu, Zombies commands and clean shutdown")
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
