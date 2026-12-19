"""Build a test-only probe against the official plugin and run it in a disposable server."""
import argparse
import os
from pathlib import Path
import shutil
import subprocess
import sys
import tempfile

debug = Path(__file__).resolve().parent
parser = argparse.ArgumentParser()
parser.add_argument("--accept-eula", action="store_true", required=True)
parser.add_argument("--server-jar", type=Path, required=True)
parser.add_argument("--vault", type=Path, required=True)
parser.add_argument("--essentials", type=Path, required=True)
parser.add_argument("--classpath", type=Path, required=True, help="G1 Maven api.txt")
args = parser.parse_args()
plugin = debug.parent / "target/PlayerMeet.jar"
with tempfile.TemporaryDirectory(prefix="pm-economy-") as root:
    path = Path(root)
    classes = path / "classes"
    classes.mkdir()
    # Avoid passing non-ASCII Windows paths through the Java launcher.
    vault = path / "Vault.jar"
    shutil.copy2(args.vault, vault)
    cp = os.pathsep.join((str(plugin), str(vault), args.classpath.read_text(encoding="utf-8").strip()))
    subprocess.run(["javac", "-proc:none", "-encoding", "UTF-8", "-cp", cp, "-d", classes,
                    debug / "official/EconomyProbe.java"], check=True)
    shutil.copy2(debug / "official/economy-plugin.yml", classes / "plugin.yml")
    probe = path / "probe.jar"
    subprocess.run(["jar", "cf", probe, "-C", classes, "."], check=True)
    sys.exit(subprocess.call([sys.executable, debug / "real-server-smoke.py",
        "--plugin-jar", plugin, "--server-jar", args.server_jar, "--accept-eula",
        "--economy", vault, args.essentials, probe, "--timeout", "300"]))
