# PlayerMeet — Paper / Purpur 26.x

This branch packages the independent Java core into a Paper plugin. The real Maven build targets Java 25 and Paper API 26.1.2.build.74-stable (the baseline; override with -Dpaper.version=... for a specific 26.x build). No external Discord SDK is required: JDK HTTP and WebSocket implement the transport/Gateway. The core remains platform-neutral; v0.5 adds bounded asynchronous mutations, reconnect history recovery, name Tag completion and a virtual 24h soak on top of v0.4 policy customization. See [v0.5 operations](OPERATIONS-v05.md).

**Verification status:** the official Paper API repository and Maven Central were unreachable in the development environment; only Java 21 was available. The official Java 25 Maven build and real Paper server load have NOT been performed. The offline candidate JAR was compiled against local minimal API signatures, not the real Paper API. It is a candidate, not a verified release. Use the official build below and test on a staging server before production.

## Official build

Install Java 25 JDK and Maven 3.9+, with internet access to repo.papermc.io and Maven Central. From repository root:

```sh
./paper/build.sh
# Optional version override:
# ./paper/build.sh -Dpaper.version=26.1.2.build.74-stable
```

Expected output: paper/target/PlayerMeet.jar. The JAR contains core + adapter classes and plugin.yml, with real Paper API declared provided (not bundled). Java 25 / Paper 26.x is the deployment target.

To rerun offline tests with Java 21+ (uses local signature fixtures for the Paper-specific files):
```sh
./paper/build-offline.sh
```
Output: paper/build/PlayerMeet-OFFLINE-CANDIDATE.jar. This artifact is explicitly not certified against Paper 26.x. The fixture classes are only compile-time inputs, never included in JAR. The tests execute core + adapter against actual loopback HTTP mock requests and use no Discord credentials.

## Development Debug CLI

Use [debug/README.md](debug/README.md) to invoke actual plugin handlers against a functional Paper fixture, loopback Mock Discord HTTP and WebSocket tests. `./paper/debug.sh list`, `selftest`, `shell`, `script`, `unit`, and `gateway-wire` are available. These classes are not included in the production plugin.

## Setup (staging server)

[0.6 設定、權限與切換方式](OPERATIONS-v06.md)

PlayerMeet was previously named AncraftBridge. If upgrading an old candidate, stop the server, remove the old JAR, back up and move `plugins/AncraftBridge/` to `plugins/PlayerMeet/` (do not overwrite an existing destination). No automatic migration. Existing permission nodes, environment variable and `/bridge` command are retained; `/playermeet` is an alias.

1. Create a Discord application and Bot via Discord Developer Portal. Enable Message Content Intent and install to your guild with bot and applications.commands scopes. Grant View Channel, Send Messages, Read Message History for configured channels. Do not grant Administrator. Grant Manage Webhooks in the chat channel for automatic player names and avatars.
2. Remove/disable existing Discord bridges (to avoid duplicate relays). Put the official Maven-built JAR into plugins/ and start server once, then stop.
3. Edit plugins/PlayerMeet/config.yml and set discord.chat to a text channel ID, or use a single guild with one #playermeet text channel. Customize messages.yml as needed. Put bot token in ANCRAFT_DISCORD_TOKEN environment variable or local configuration. Never commit secrets. Restart.
4. Check console and /bridge status (operator). Expected gateway status ready. Test sending game chat and Discord human chat. The game recipient must have ancraftbridge.chat.
5. For linking, use /playermeet link and click to copy /link XXXXX (five case-insensitive Base36 characters). The Discord slash option accepts the entire line or just the code. Ordinary pasted messages are public in the configured Discord chat channel, so prefer the native command. The code is one-time and expires (default 300s). /bridge unlink in game removes it. account-links.properties persists bindings. Linked profiles refresh when a player next sends chat.
6. Discord /topmoney creates a persistent live ranking panel (checkpointed) in the configured rankings channel. An empty discord.panel-admins permits guild managers. Set explicit user IDs to restrict it. Vault + a compatible economy provider is required. The snapshot scans Bukkit-known offline player accounts in bounded batches; it is **partial data**, not guaranteed all economy accounts. Without a provider the panel is empty/partial. Ranking refresh and scan are currently independent.
7. For a temporary alert, configure discord.alerts and events.ttl-seconds. Fixed history channel and adaptive chat channel are separate concepts; if targets overlap, incompatible outputs may break adaptive aggregation as intended.
8. Stop/restart and test permissions/interaction/links separately before live deployment.

## Features / routes

- Paper chat event -> semantic Event -> core delivery -> Bot or managed Webhook.
- Discord MESSAGE_CREATE -> typed mentions/attachment filename -> Adventure components on server thread.
- Click the Discord author name in game -> suggested /playermeet say <Discord ID> <message>. The player chooses whether to send; a cooldown and observed-user check are applied. Original client does not support arbitrary native Discord-style insertion.
- Paper death, advancement, join/quit -> core adaptive/fixed/temporary policies, with each destination configurable.
- Bot uses Gateway heartbeat, ACK, reconnect/resume, and REST status mapping. Slash commands are guild scoped; interaction responses are ephemeral, long-lived panels are ordinary bot messages.
- Verified paired account links use atomic file replacement. No token is written to logs or test fixtures.
- Vault queried only via optional reflection on server thread; no direct Vault binary required at build time.

## Important limits

- No real authenticated Discord session, WebSocket live test, live Vault provider, or Paper load test was performed here. Loopback fixture integration tests execute actual Plugin handlers, scheduler handoffs, command permissions, Vault reflection, HTTP and Gateway WebSocket wire paths; the fixture is not the real Paper runtime. Offline signature fixtures may differ from exact Paper/Adventure binary descriptors; official Maven compilation is mandatory for a release.
- v0.3 checkpoints managed refs, TTL, queued intents and finite dedup across process restart. Crash-window creates without proof of success are paused for operator inspection. This is a staging candidate, not an exactly-once system. See [Reliability](RELIABILITY.md).
- Endpoint REST calls run on one worker, not the server thread; delayed requests may delay unrelated outputs. Unknown creates pause an endpoint rather than blindly repeat; admin queue/retry/abandon commands support conservative recovery. Discord rate limits are handled per operation with authenticated global cooldown, not full route-bucket coordination.
- Gateway is a minimal single-shard implementation, not a full production Discord library. No privileged guild-member intent requested; fetch linked profile using REST.
- Attachment URLs may expire; only HTTPS Discord CDN URLs are accepted from incoming attachment metadata. No permanent file proxy. UI linking is clickable text, not in-game image rendering.
- Vault has no all-accounts enumeration contract; scan calls may still block if a provider performs slow I/O. Use a staging environment to measure per-tick budget.
- Only public channels configured by the operator; no private/group permission mirroring, multi-server orchestration, or automated migration from DiscordSRV.
- Reload boundaries and push-provider API are documented in [CUSTOMIZATION.md](CUSTOMIZATION.md).
