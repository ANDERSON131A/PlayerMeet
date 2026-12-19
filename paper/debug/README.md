# Paper Development Debug CLI

## Purpose & isolation

The CLI runs the actual plugin entrypoint, listeners, runtime, unchanged core, HTTP transport and Adventure rendering code against functional test fixtures. It is not a real Minecraft server. API fixtures provide the minimal signatures/behavior needed for this project, including event registration/cancellation, server-thread scheduler, players, components, Vault provider and local Discord HTTP mock.

The CLI, simulated Paper API, mock server and test classes are **not included in the plugin JAR**. Production constructors use actual Discord HTTP/WebSocket, not the injected fixture endpoints. The CLI is only a local development tool; it cannot invoke arbitrary Java classes or commands in a live server. The allowlist maps named calls to explicit methods or events.

## Build and run

From repository root, with Java 21+:

```bash
bash paper/debug/offline-gate.sh  # full checkout: suite, ExtraAudit, sample assertions, 4 upgrade/rollback drills
./paper/build-offline.sh       # compile + run the main suite only
./paper/debug.sh commands      # packaged aliases, permissions, help, Tab, reload from zero setup, rollback
./paper/debug.sh call BridgePlugin.onCommand bob /playermeet  # root menu and click actions
./paper/debug.sh list          # supported function/class entrypoints
./paper/debug.sh selftest      # Paper fixture integration groups
./paper/debug.sh unit          # HTTP adapter unit/integration tests
./paper/debug.sh gateway-wire  # actual WebSocket on loopback
./paper/debug.sh history      # paginated history + mention directory
./paper/debug.sh mutation-wire # concurrent actual HTTP regression
./paper/debug.sh call BridgePlugin.chat alice "hello" # one standalone call
./paper/debug.sh shell         # persistent interactive debug session
./paper/debug.sh script paper/debug/scenarios/sample.cli
```

CLI shell example:
```text
BridgePlugin.onEnable
BridgePlugin.onCommand alice status
BridgePlugin.chat alice Hello from Minecraft
BridgePlugin.death Steve died
BridgePlugin.death Alex fell
Gateway.ATTACHMENT 看我蓋的房子
BridgePlugin.death Luna lava
snapshot
VaultSnapshot.tick 30
Gateway.INTERACTION_TOPMONEY
Clock.advance 60000
snapshot
trace
BridgePlugin.onDisable
quit
```

Each CLI process uses a temporary data folder, local loopback HTTP, fixture token, local in-memory players and an explicit virtual clock. It cleans up after exit. The mock server allocates opaque message IDs and stores message versions/content; the CLI prints real scheduler state, mock messages, click actions and the HTTP operation trace.

## Test matrix

| Group | Coverage |
|---|---|
| P01 | missing configuration, successful onEnable, listener registration |
| P02 | operator status and command permission |
| P03 | ChatEvent: public relay, restricted viewers, cancellation at either stage and denied chat |
| P04 | death/achievement fanout and aggregation |
| P05 | Discord inbound -> Bukkit scheduler -> Adventure clickable mention and attachment; permission |
| P06 | human-message aggregation boundary |
| P07 | click suggestion -> command -> exact ping allowlist; cooldown and unknown target |
| P08 | own bot feedback loop suppressed |
| P09 | in-game link code, Discord slash interaction, replay/expiry and linked name |
| P10 | Vault reflection on fixture server thread, batched scan, slash permission, same-ID refresh |
| P11 | virtual-clock TTL expiry and permanent history |
| P12 | offline queue and reconnect resynchronization |
| P13 | HTTP 429 through real plugin runtime |
| P14 | HTTP 403 rejection and subsequent delivery |
| P15 | disable cancels scheduled jobs, instance restart, persisted link/unlink |
| P16 | actual loopback Webhook GET/POST/PATCH, linked nickname and avatar, same-author merge |
| P28 | mock stores the message but returns HTTP 503; retry waits for nonce evidence and keeps FIFO |
| P29 | restart with unknown remote result; permission and confirmation required to abandon |
| P30 | transient failure deleting a temporary alert; retry preserves permanent history |
| P31 | externally deleted STOP panel stays stopped across restart |
| P32 | multiple attachments without text, literal filenames, ignored foreign URL, no unintended pings |
| G01 | real JDK WebSocket client handshake, HELLO and IDENTIFY |
| G02 | actual heartbeat and ACK |
| G03 | reconnect and RESUME session / sequence |
| G04 | ordered dispatch, resumed state and fatal close |

Core regression and JSON scenarios remain unchanged and execute as part of build-offline. Actual output reports are under paper/reports/:
- adapter-tests.txt
- paper-fixture-tests.txt
- gateway-wire-tests.txt
- cli-sampling.txt
- offline-build.log
- artifact-validation.txt
- environment-probe.txt

## Real Paper staging smoke

Needs a real Paper 26.x server JAR, Java 25 JDK, and the plugin compiled against official Paper API:

```bash
./paper/build.sh
python3 paper/debug/real-server-smoke.py \
  --server-jar /path/to/paper.jar \
  --plugin-jar paper/target/PlayerMeet.jar \
  --accept-eula
```

Read and accept the Minecraft EULA before passing the flag. The script starts a temporary loopback server without Discord credentials, checks plugin enabling, console commands and configuration recovery, then stops it.

### Vault / EssentialsX

Use JDK 25 on PATH and the Maven classpath file from [G1](../../docs/STAGING.md). Test with Purpur 26.1.2 build 2591, Vault 1.7.3-b131 and EssentialsX 2.22.0:

```bash
python paper/debug/economy-smoke.py --accept-eula --server-jar "$PURPUR_JAR" \
  --vault "$VAULT_JAR" --essentials "$ESSENTIALSX_JAR" --classpath "$RUNNER_TEMP/api.txt"
```

The disposable probe uses three synthetic offline players and two seeded Essentials accounts. It invokes the installed `VaultSnapshot` with a controlled clock and a one-player batch, changes a balance through Vault, then unregisters and restores the economy service mid-scan. The probe is built separately; never install it on a persistent server. The corresponding Discord panel assertions use the offline fixture (P10, P17, P26, P27).

### Paired rollback drill

After building the offline suite, use `./paper/debug/upgrade.sh "$OLD_OFFLINE_JAR" --rollback` with a trusted prior local build. U5 starts a third JVM with the original JAR and original synthetic backup, independent of the upgraded copy. Each JVM has a separate mock destination. Restoring pending operations against a shared real destination requires reconciliation to avoid duplicate sends.

P19: reconnect history + named tags; P20: persisted cursor, denied REST isolation and retry. A01—A03: asynchronous core FIFO and in-flight checkpoint; W01: real concurrent loopback HTTP. S01: 24 simulated hours, not 24 real hours. H01—H05: recovery pagination, scope, cap and ambiguity.

### 0.6.1 requirements audit

After the offline build, run this additional check from the repository root. It uses the loopback fixture and virtual time. A1–A3 are assertions. OBSERVE lines report UX issues for review.

```bash
env -u ANCRAFT_DISCORD_TOKEN java -ea -cp paper/build/PlayerMeet-OFFLINE-CANDIDATE.jar:paper/build/stubs:paper/build/debug one.ancraft.bridge.paper.ExtraAudit
```

### Upgrade checks

Run `./paper/build-offline.sh` first. It runs two separate JVMs with the current test JAR. To exercise a previous release, use `./paper/debug/upgrade.sh /path/to/trusted-previous.jar`. The seed process runs the old code against synthetic data in a temporary directory. The verify process runs the new code against those files and the loopback Discord service. Both use the current offline test harness. No production folders or credentials are required.

The official-api job separately checks the Java 25 Maven JAR and executes AdventureSmoke against real dependencies. The manual Purpur job requires EULA consent and checks startup and console commands without credentials. Actual player clicks, live Discord and the Vault provider require separate staging verification.
