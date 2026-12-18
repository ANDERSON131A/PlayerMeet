# PlayerMeet v0.5 production-readiness candidate

## Recovery
- `chat.recover-history=true` (default) plus Discord-to-Minecraft chat enabled.
- Initial install establishes current tail as baseline; does not broadcast existing history. Subsequent resumes, new READY after disconnection, and periodic 30-second checks recover recent configured chat channel messages, using independently scheduled REST reads.
- The cursor is scope-bound and checksummed in `history.cursor`; back it up with runtime-state.bin/account-links.properties while stopped. No token stored. Corrupt cursor pauses history only. Inspect/restore a known-good backup before restart; don't erase casually. If opt-out is toggled off then on with existing cursor, the missed range remains eligible for recovery.
- Read Message History and View Channel are required. Verify channel guild before accepting REST message objects. Reverse pagination traverses newest-to-oldest, then delivers eligible messages oldest-first. Cap 500 newer messages (including bot messages); gaps beyond that fail visibly and do not advance the cursor. Resolve manually, e.g. archive history and intentionally establish a new baseline while stopped if lost range cannot be recovered.
- Own/foreign bot messages and webhook posts are not forwarded. Live Gateway and REST share core event dedup keys. Durable checkpoint precedes cursor commit; no blind skip on full queue, 403, malformed page or failed write. On initial baseline failure later success establishes baseline, so initial lost messages before baseline may not be recovered.
- `/playermeet recover-history` and `/playermeet diagnose` report recovery progress and retry. Counts describe committed recovered accepts in current process, not guaranteed Minecraft display. Already delivered live messages can appear before recovered older messages; deleted messages and edits absent from REST cannot be restored. Replay under changed inbound rules can be different. MC scheduling remains best effort.

## Tag
- Click existing Minecraft chat action to suggest an exact-ID `/bridge say` command; alternatively use `/playermeet tag 小明 hello`. Tab completion shows observed names and IDs. Spaces become underscores; ambiguous display names fail closed (use ID or unique observed username). Cache limited to 4096 actual observed identities, not the full guild roster; no member-list intent required. Name/ID matching uses only configured guild observations; it does not imply current guild membership. Chat permission still required, cooldown retained, explicit user allowlist only.
- Command acceptance feedback is now produced after core intake, not after queue submission. Acceptance is not a confirmed Discord delivery.

## Isolation and soak
- Up to four concurrent Discord mutation requests, one mutation per destination, FIFO per destination. Write-ahead uncertain markers preserved across asynchronous completion and crashes. Other endpoint writes can progress while one POST waits. Some REST inspection/identity reads still block the serialized core worker; shared global rate limits still affect all authenticated routes.
- Vault batches have a soft 2 ms row-loop budget; individual provider calls and initial offline-player enumeration can still block the server thread. Main-thread provider calls are required unless the provider documents thread safety.
- 24 virtual hours with 12 disconnect/reconnect cycles, 24 binary checkpoint restarts, 4320 inputs; real 24-hour process/real Paper soak remains a release gate.
- Actual Java 25 official Maven API build, Paper launch, authenticated Discord and real Vault still required. Use build.sh, debug/real-server-smoke.py, and a staging Discord guild.
