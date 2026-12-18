# PlayerMeet v0.5 Reliability — operation and recovery

## Deployment and storage

This is a staging candidate. Use the official Maven Java 25/Paper API build, then test on real Paper with your real Vault provider and a test Discord guild. The offline JAR is compiled against local test signatures.

Data under plugins/PlayerMeet:
- bridge.properties: bot credentials, channel IDs, feature defaults (keep private).
- account-links.properties: authoritative verified account relationships; atomic replacement.
- runtime-state.bin: versioned/checksummed checkpoint, contains queued message content, profile and remote message references. Restrict access and backup securely. No credential fields. Never upload live server data.
- runtime-state.bin.lock: OS writer lock, stale file name is harmless after the writer exits.
- optional policies.json: custom routes and ranking policy. Copy paper/examples/policies.json, replace every channel ID using bridge.properties. All source/destinations must be configured. Discord inbound only from configured chat and only to MC; panel providers economy/online/configured custom.* on configured destinations. Custom routes replace default route generation; inbound and rank global gates still apply. Format support plain/codeblock; no arbitrary Java/commands; custom providers are allowlisted.

Stop server before backup or property configuration changes. Policy-only reload is permitted; see CUSTOMIZATION.md. Back up both state and link files together. Changing guild/channel/webhook ID changes checkpoint scope and prevents unsafe replay into a different destination. Rotating token without changing scope is allowed; if using a different bot identity, old bot messages cannot be edited. No automatic scope migration yet: inspect/drain/delete old alerts/panels and preserve an offline backup before starting a new state. Do not delete the state as a routine fix. Corrupt or unknown-version state is refused. Atomic replacement required; directory fsync is attempted, not guaranteed on all filesystems. Use a local filesystem, not network shares.

## Runtime and operator commands

- /playermeet status: connection, accepted worker queue, core pending/uncertain count, dropped ingress.
- /playermeet queue: bounded summary and first 20 uncertain operations; admin only.
- /playermeet retry: attempt existing operation reconciliation; never resends unknown creates.
- /playermeet abandon op-123 confirm: explicitly remove a specific unknown operation, preserving dedup marker; inspect the actual Discord channel first. If it was delivered, old orphan alerts need manual cleanup. If it was not delivered, this abandons it, not a resend.
- /bridge remains backward-compatible. Admin permission ancraftbridge.admin.

Checkpoint before external mutation and after confirmed outcome. If write fails, do not send further external mutations until storage is writable. A process crash before/after a create or adaptive edit leaves a conservative unknown entry: the Discord adapter's nonce/reconciliation cache is session-limited, so restart usually requires operator inspection rather than blind re-send. Fixed edit/delete replay uses the same ref, adaptive revalidates tail and pauses if the result is unknown; on restart old adaptive groups are conservatively closed. A normal restart resumes managed fixed history, rank panel, TTL and already accepted queued messages. MC display is best-effort scheduler delivery; events still in the adapter ingress queue before core acceptance are not guaranteed durable.

## Bounds and limitations

- 4,096 core intents + 4,096 adapter ingress tasks (overload counted/dropped; missed inbound events cannot be universally recovered); 8,192 TTL reservations; 32,768 recent dedup keys plus current queued keys; trace 4,096; profile, ping and transport caches 16,384. Dedup outside retained horizon is not guaranteed.
- Full checkpoint max 64 MiB; capped collections/strings, fail closed if too large. Checkpoint is rewritten atomically, not a transactional incremental SQL store. Test write amplification/disk latency on a realistic server and migrate behind the Storage Port if needed.
- Core state worker is serialized; asynchronous mutation requests now run concurrently across destinations with per-destination FIFO. Some inspection/member lookup reads remain synchronous and may delay the state worker. Global and learned route/bucket cooldown implemented; full bucket scheduler remains open.
- Vault queries still on server thread (bounded batch, retained rank rows <=100, provider may block); server known account list may be incomplete.
- Retention bounds are not a proof of heap usage in every topology. 35k deterministic core stress runs and subprocess crash test are local; no 24-hour real-server soak, no actual Discord credentials used. Official CI configured but not run here.
- Bounded chat MESSAGE_CREATE recovery is supported; no universal recovery of Gateway event types, no durable dead-letter retry for terminal 403/unsupported, no Web UI, no arbitrary runtime registration outside configured provider keys. Keep dashboard/alerts monitored in staging.
