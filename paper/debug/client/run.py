"""Run the G2 protocol probe from the repository root with --accept-eula."""
import argparse
import hashlib
import json
import os
from pathlib import Path
import shutil
import socket
import subprocess
import tempfile
import threading
import uuid

HERE = Path(__file__).resolve().parent
TEMP = Path(tempfile.gettempdir()) / "opencode"
JAVA = Path.home() / "tools/jdk25.0.5_1/bin/java.exe"
SERVER = TEMP / "pm-g2-purpur2591.jar"
PLUGIN = HERE.parents[1] / "target/PlayerMeet.jar"
os.environ.pop("ANCRAFT_DISCORD_TOKEN", None)


def run(root, plugin, expected_hash, classpath):
    (root / "plugins").mkdir()
    shutil.copyfile(plugin, root / "plugins/PlayerMeet.jar")
    shutil.copyfile(SERVER, root / "server.jar")
    for name, expected in [
        ("plugins/PlayerMeet.jar", expected_hash.lower()),
        ("server.jar", "2e5dc42c32c138aabfda5387b3ca3960a34ec82f46b35a4c311eb199626831e1"),
    ]:
        digest = hashlib.sha256((root / name).read_bytes()).hexdigest()
        print(name, digest, flush=True)
        if digest != expected:
            raise ValueError("G2 jar mismatch: " + name)
    shutil.copyfile(HERE / "probe.cjs", root / "probe.cjs")
    if classpath:
        classes = root / "classes"
        classes.mkdir()
        subprocess.run([JAVA.with_name("javac.exe"), "-proc:none", "-encoding", "UTF-8",
                        "-cp", classpath.read_text(encoding="utf8").strip(), "-d", classes,
                        HERE / "Conflict.java"], check=True)
        (classes / "plugin.yml").write_text(
            "name: G2Conflict\nmain: staging.Conflict\nversion: '1'\napi-version: '26.1'\n"
            "depend: [PlayerMeet]\ncommands:\n  discord:\n    description: G2 alias conflict\n")
        subprocess.run([JAVA.with_name("jar.exe"), "cf", root / "plugins/G2Conflict.jar",
                        "-C", classes, "."], check=True)
    subprocess.run(["npm.cmd", "install", "--cache", "./npm-cache", "--ignore-scripts",
                    "--no-audit", "--no-fund", "minecraft-protocol@1.68.0",
                    "minecraft-data@3.120.0", "prismarine-nbt@2.8.0"],
                   cwd=root, check=True, timeout=90)
    subprocess.run([JAVA, "-version"], check=True)
    subprocess.run(["node", "-v"], check=True)
    (root / "eula.txt").write_text("eula=true\n")
    (root / "server.properties").write_text(
        "server-ip=127.0.0.1\nserver-port=25593\nonline-mode=false\nenforce-secure-profile=false\n"
        "view-distance=3\nsimulation-distance=3\nlevel-seed=731\nmax-players=2\n"
        "white-list=true\nenforce-whitelist=true\n")
    players = []
    for name in ["G2Guest", "G2Admin", "G2Limited"]:
        raw = hashlib.md5(("OfflinePlayer:" + name).encode()).digest()
        players.append(dict(name=name, uuid=str(uuid.UUID(bytes=raw, version=3))))
    (root / "whitelist.json").write_text(json.dumps(players))
    (root / "ops.json").write_text(json.dumps([dict(players[1], level=4, bypassesPlayerLimit=False)]))
    with socket.socket() as guard:
        guard.bind(("127.0.0.1", 25593))
    proc = subprocess.Popen([JAVA, "-Xms512M", "-Xmx2G", "-Dstdout.encoding=UTF-8",
                             "-Dstderr.encoding=UTF-8", "-jar", "server.jar", "--nogui"],
                            cwd=root, stdin=subprocess.PIPE, stdout=subprocess.PIPE,
                            stderr=subprocess.STDOUT, text=True, encoding="utf8", errors="replace")
    ready = threading.Event()
    startup = []

    def drain():
        for line in proc.stdout:
            if not ready.is_set():
                startup.append(line)
            if any(s in line for s in ("Done (", "Enabling PlayerMeet", "Starting Minecraft server on",
                                        "Running Purpur", "ERROR", "logged in with entity", "Stopping server")):
                print(line.strip(), flush=True)
            if "Done (" in line:
                ready.set()
        ready.set()

    threading.Thread(target=drain, daemon=True).start()
    try:
        if not ready.wait(180) or proc.poll() is not None or not any("Enabling PlayerMeet" in s for s in startup):
            raise RuntimeError("Startup failed\n" + "".join(startup[-20:]))
        result = subprocess.run(["node", "probe.cjs"] + (["--conflict"] if classpath else []),
                                cwd=root, timeout=90)
        print("client exit", result.returncode, flush=True)
        result.check_returncode()
    finally:
        if proc.poll() is None:
            try:
                proc.stdin.write("stop\n")
                proc.stdin.flush()
                proc.wait(timeout=45)
            except (BrokenPipeError, subprocess.TimeoutExpired):
                proc.kill()
                proc.wait()
                raise
        print("server exit", proc.returncode, flush=True)
    if proc.returncode:
        raise RuntimeError("server exit failure")


if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("--accept-eula", required=True, action="store_true")
    parser.add_argument("--plugin", type=Path, default=PLUGIN)
    parser.add_argument("--sha256", required=True, help="Expected Maven-built plugin SHA-256")
    parser.add_argument("--conflict-classpath", type=Path, help="G1 api.txt: add alias owner and restricted player")
    args = parser.parse_args()
    TEMP.mkdir(exist_ok=True)
    with tempfile.TemporaryDirectory(dir=TEMP, prefix="pm-wire-") as folder:
        run(Path(folder), args.plugin, args.sha256, args.conflict_classpath)
