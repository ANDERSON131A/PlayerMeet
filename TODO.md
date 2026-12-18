# PlayerMeet requirements checklist — v0.6 candidate

Checked means implemented and tested locally; not production certification.

## v0.6.1
- [x] Required offline command smoke from an empty data folder and packaged plugin.yml
- [x] Missing token recovery via reload, live messages and policy reload, malformed input rollback
- [ ] Real Paper global help and command registration smoke, client UI checks

## v0.6
- [x] config.yml, messages.yml, optional policies.yml and legacy properties fallback
- [x] Bot discovery, ownership-checked webhooks, fallback and permission recovery
- [x] Permission-aware Tab, clickable Chinese help, panel and user suggestions
- [x] Discord list and configurable canned replies
- [ ] Live client rendering, command conflicts, vanish-plugin compatibility
- [ ] Optional parity items for review: presence, join embeds, startup and shutdown announcements

## User-requested functionality
- [x] Bidirectional chat, explicit Discord/Minecraft binding/unlink
- [x] Linked guild nickname and avatar through managed webhook; fallback
- [x] Death/achievement code-block history, same-message updates, join/quit
- [x] Adaptive aggregation while own compatible message is latest; human boundary
- [x] Clickable exact-ID Tag suggestion; name/ID commands and tab completion of observed identities
- [ ] Full Discord-like member search / live membership autocomplete (vanilla chat UI constraints)
- [x] Attachment filename click, no raw CDN URL as visible label
- [x] Vault topmoney public panel and periodic edit; partial Bukkit-known accounts only
- [x] Temporary death notifications, adjustable TTL, configurable routing
- [x] Custom templates, custom push snapshots and panels, hot policy reload, diagnostics

## Architecture / reliability
- [x] Platform-neutral Java core, testable injected ports and SITL
- [x] Separate Paper and Discord adapters; offline test fixture isolated from artifact
- [x] Mock REST, actual local WebSocket, CLI handlers and reproducible tests
- [x] Persistent account links, queue, refs, TTL, deduplication; crash recovery
- [x] REST bounded rate cooldown, gateway resume, bounded chat history compensation
- [x] Per-destination FIFO async mutations; concurrent loopback HTTP proof
- [ ] Fully nonblocking inspection and identity reads; all-event recovery not possible
- [x] 24 virtual hour soak with codec restarts and disconnections
- [ ] Real 24-hour soak and resource profiling on actual server
- [ ] Actual Java 25 + official Paper API build and Paper/Purpur 26.x startup
- [ ] Authenticated Discord + actual Vault end-to-end validation
- [ ] Production version release based on above gates

## Repository
- [x] plan, dev/core, paper and main branches; Markdown design and README
- [x] PlayerMeet name; complete Git history, bundle, ZIP, offline candidate JAR
- [ ] Push to GitHub (blocked by VM networking)
