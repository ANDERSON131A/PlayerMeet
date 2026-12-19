#!/usr/bin/env python3
"""Staging-only Paper load check; requires an official server and plugin JAR and Java 25."""
import argparse, os, pathlib, queue, shutil, subprocess, tempfile, threading, time
parser=argparse.ArgumentParser()
parser.add_argument("--server-jar",required=True,type=pathlib.Path)
parser.add_argument("--plugin-jar",required=True,type=pathlib.Path)
parser.add_argument("--economy",nargs=3,type=pathlib.Path,metavar=("VAULT","ESSENTIALSX","PROBE"))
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
with tempfile.TemporaryDirectory(prefix="playermeet-paper-real-") as root:
    path=pathlib.Path(root)
    shutil.copy2(args.server_jar,path/"server.jar")
    (path/"plugins").mkdir()
    shutil.copy2(args.plugin_jar,path/"plugins/PlayerMeet.jar")
    if args.economy:
        for jar,name in zip(args.economy,("Vault","Essentials","EconomyProbe")):
            shutil.copy2(jar,path/f"plugins/{name}.jar")
        (path/".pm-disposable").touch()
        users=path/"plugins/Essentials/userdata"
        users.mkdir(parents=True)
        for i,name in enumerate(("PMAlpha","PMBeta"),1):
            (users/f"00000000-0000-4000-8000-{i:012d}.yml").write_text(
                f"last-account-name: {name}\nmoney: '125.50'\n",encoding="utf-8")
    (path/"eula.txt").write_text("eula=true\n")
    (path/"server.properties").write_text("server-ip=127.0.0.1\nserver-port=25591\nonline-mode=true\nview-distance=3\nsimulation-distance=3\nmotd=PlayerMeet isolated smoke test\n")
    env=dict(os.environ);env.pop("ANCRAFT_DISCORD_TOKEN",None)
    import socket
    guard=socket.socket()
    try:
        guard.bind(("127.0.0.1",25591))
    except OSError:
        guard.close()
        parser.error("Port 127.0.0.1:25591 is already in use; free it or stop the other server first")
    guard.close()
    proc=subprocess.Popen([args.java,"-Xms512M","-Xmx2G","-Dfile.encoding=UTF-8","-Dstdout.encoding=UTF-8","-Dstderr.encoding=UTF-8","-jar","server.jar","--nogui"],cwd=path,stdin=subprocess.PIPE,stdout=subprocess.PIPE,stderr=subprocess.STDOUT,text=True,encoding="utf-8",errors="replace",bufsize=1,env=env)
    lines=queue.Queue()
    def pump():
        try:
            for line in proc.stdout: lines.put(line)
        except (ValueError,OSError): pass
    pumper=threading.Thread(target=pump,daemon=True); pumper.start()
    deadline=time.monotonic()+args.timeout; ready=False; enabled=False; configured=False; failed=False
    config=path/"plugins/PlayerMeet/config.yml"
    def break_config():
        config.rename(config.with_suffix(".backup"))
        config.write_text("discord:\n   token: ''\n",encoding="utf-8")
    def restore_config():
        config.with_suffix(".backup").replace(config)
    checks=[
        ("help", ("/help", "/minecraft:", "/bukkit:", "Help:")),
        ("bukkit:help bridge", ("開啟 PlayerMeet", "/bridge help")),
        ("playermeet", ("/playermeet reload",)),
        ("discord help admin", ("/discord reload",)),
        ("bridge reload", ("Bridge not configured",)),
        ("playermeet status", ("Bridge not configured",)),
        ("playermeet:bridge help admin", ("/playermeet:bridge reload", "/bridge reload")),
        ("playermeet ?", ("/playermeet abandon",)),
        ("discord help invalid", ("用法 /discord help [admin]",)),
        ("bridge unknown", ("未知指令。輸入 /bridge help",)),
        ("bridge link", ("你沒有權限執行這個指令",)),
        ("playermeet reload typo", ("用法 /playermeet reload",)),
        ("bridge reload", ("修正後可重新 reload",), break_config),
        ("playermeet status", ("設定載入失敗",)),
        ("discord reload", ("Bridge not configured",), restore_config),
        ("bridge status", ("Bridge not configured",)),
    ]
    if args.economy: checks.append(("pmeconomyprobe",("PM_ECONOMY_PASS",)))
    index=0
    def issue():
        cmd,_,*actions=checks[index]
        for action in actions: action()
        print("CONSOLE >",cmd,flush=True)
        proc.stdin.write(cmd+"\n")
        proc.stdin.flush()
    try:
        while time.monotonic()<deadline and proc.poll() is None:
            try: line=lines.get(timeout=.2)
            except queue.Empty:
                if not pumper.is_alive() and lines.empty():
                    raise SystemExit(f"FAIL: console pump ended before server was ready; check {index}/{len(checks)}")
                continue
            print(line,end="",flush=True)
            if args.economy and ("PM_ECONOMY_FAIL" in line or "Error occurred while enabling EconomyProbe" in line):
                raise SystemExit("FAIL: economy probe")
            if "Enabling PlayerMeet" in line: enabled=True
            if "Error occurred while enabling PlayerMeet" in line or "Could not load" in line and "PlayerMeet" in line: failed=True
            if "Done (" in line and not ready:
                ready=True
                issue()
                continue
            if ready and any(marker in line for marker in checks[index][1]):
                index+=1
                if index==len(checks):
                    configured=True
                    break
                issue()
        if not (ready and enabled and configured and not failed):
            raise SystemExit(f"FAIL: server startup or command check {index}/{len(checks)}")
    finally:
        if proc.poll() is None:
            try: proc.stdin.write("stop\n");proc.stdin.flush();proc.wait(timeout=30)
            except (BrokenPipeError,subprocess.TimeoutExpired):
                proc.kill();proc.wait()
                raise SystemExit("FAIL: server did not stop normally")
    if proc.returncode!=0: raise SystemExit(f"FAIL: server exited with {proc.returncode}")
    print(f"PASS: {index} console checks and normal shutdown (unconfigured, no live Discord)")
