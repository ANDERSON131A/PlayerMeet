#!/usr/bin/env python3
"""Staging-only Paper load check; requires an official server and plugin JAR and Java 25."""
import argparse, os, pathlib, queue, shutil, subprocess, tempfile, threading, time
parser=argparse.ArgumentParser()
parser.add_argument("--server-jar",required=True,type=pathlib.Path)
parser.add_argument("--plugin-jar",required=True,type=pathlib.Path)
parser.add_argument("--accept-eula",action="store_true",help="You have read and accept the Minecraft EULA")
parser.add_argument("--java",default="java")
parser.add_argument("--timeout",type=int,default=180)
args=parser.parse_args()
if not args.accept_eula: parser.error("Explicit --accept-eula required; read https://aka.ms/MinecraftEULA first")
for jar in (args.server_jar,args.plugin_jar):
    if not jar.is_file(): parser.error(f"Missing JAR: {jar}")
if "OFFLINE-CANDIDATE" in args.plugin_jar.name: parser.error("Use official Maven-built plugin, not the offline candidate")
version=subprocess.run([args.java,"-version"],capture_output=True,text=True,check=True)
if 'version "25' not in version.stderr+version.stdout: parser.error("Java 25 required")
with tempfile.TemporaryDirectory(prefix="ancraft-paper-real-") as root:
    path=pathlib.Path(root)
    shutil.copy2(args.server_jar,path/"server.jar")
    (path/"plugins").mkdir()
    shutil.copy2(args.plugin_jar,path/"plugins/AncraftBridge.jar")
    (path/"eula.txt").write_text("eula=true\n")
    (path/"server.properties").write_text("server-ip=127.0.0.1\nserver-port=25591\nonline-mode=true\nview-distance=3\nsimulation-distance=3\nmotd=ANCRAFT isolated smoke test\n")
    env=dict(os.environ);env.pop("ANCRAFT_DISCORD_TOKEN",None)
    proc=subprocess.Popen([args.java,"-Xms512M","-Xmx2G","-jar","server.jar","--nogui"],cwd=path,stdin=subprocess.PIPE,stdout=subprocess.PIPE,stderr=subprocess.STDOUT,text=True,bufsize=1,env=env)
    lines=queue.Queue()
    threading.Thread(target=lambda:[lines.put(line) for line in proc.stdout],daemon=True).start()
    deadline=time.monotonic()+args.timeout; ready=False; enabled=False; configured=False; failed=False
    try:
        while time.monotonic()<deadline and proc.poll() is None:
            try: line=lines.get(timeout=.2)
            except queue.Empty: continue
            print(line,end="",flush=True)
            if "Enabling AncraftBridge" in line: enabled=True
            if "Error occurred while enabling AncraftBridge" in line or "Could not load" in line and "AncraftBridge" in line: failed=True
            if "Done (" in line and not ready:
                ready=True;proc.stdin.write("bridge status\n");proc.stdin.flush()
            if ready and "Bridge not configured" in line: configured=True;break
        if not (ready and enabled and configured and not failed):
            raise SystemExit("FAIL: real server startup / plugin command smoke")
        print("PASS: real Paper server loaded plugin and /bridge status responded (unconfigured, no live Discord)")
    finally:
        if proc.poll() is None:
            try: proc.stdin.write("stop\n");proc.stdin.flush();proc.wait(timeout=30)
            except (BrokenPipeError,subprocess.TimeoutExpired): proc.kill();proc.wait()
