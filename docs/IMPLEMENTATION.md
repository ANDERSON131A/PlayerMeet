# Java 21 Core — Implementation and validation status

## Run

```bash
./build.sh
```

The build compiles all core and test sources offline using Java 21, creates a core JAR, executes a regression suite, declarative SITL scenarios and a demo. It fails nonzero upon a test failure. Java compiler/jar tool module fallback is included for runtime images without javac/jar launchers.

## Public API

- `Model`: immutable events, semantic parts, profile, content, refs, rules, panels, capabilities, results, provider snapshots.
- `Ports`: pluggable Clock, Transport, Provider, Authorization.
- `Engine`: accept(Event), pump(), reload(Configuration), observe(Message), deleted(Ref), disconnect/reconnect, command, retryUncertain.
- `Identity`: profile, link (requires proof from caller), unlink, canonical, resolve, mention (permission, expiry, optional ping cooldown).
- `State`: detached state snapshot used by SITL to recreate the runtime.
- `ConfigLoader`: strict JSON decoding and typed policy validation.
- `World`: virtual transport/provider/clock/authorization; tests only, not packaged into core JAR.
- `ScenarioRunner`: data-driven JSON scenario execution, step/seed/trace on failure.

Integration pattern: create host adapters, inject them into Engine, accept normalized event, call pump on a dedicated serialized host worker, propagate observation events, call pump after scheduled time or incoming work. Epoch timestamps/durations are milliseconds. All IDs are opaque, ref includes endpoint. No platform-specific API imported. Core methods should be called on one host worker (the engine does not start real threads or timers).

## Test status

See reports/regression.txt, reports/scenarios.txt, reports/demo.txt. Each T01–T36 test covers a representative assertion of its plan case; not every combination of all subconditions in the planning matrix has been independently implemented. Additional seed-based model regression, malformed config tests and 10k event stress are included.

## v0.3 durability update

Core gained a platform-neutral Checkpoint port and StateCodec v1; no files/network in core. The platform adapter is responsible for the actual atomic file or database store. The v0.2 gaps below document the original implementation; for current v0.3 checkpoint semantics see [ADR 005](adr/005-durable-checkpoints.md). Regression now also includes durable byte-level restarts, disk write failures, ambiguous create/edit outcome, failed endpoint inspection and retention bounds. For identity-only host mutations call Engine.checkpoint() explicitly. No exactly-once guarantee.

## v0.2 historical gaps (do not claim production readiness)

- Core is a functional MVP/SITL library, not a production-ready integration plugin. No real Paper or Discord adapter, no real webhook/account verification challenge, no remote mention or attachment UI E2E.
- State snapshots are in-memory copies; no durable transaction/outbox database, crash-safe fsync, process-level persistence, schema migration or post-remote/pre-local-commit crash test. Unknown result reconciles when transport supports it; otherwise endpoint pauses for explicit retry/reconciliation. Real store must be designed before production.
- Cooperative pump uses synchronous injected Port methods, no real executor/backpressure thread pool or asynchronous timeouts. A blocked Port call can block the worker; production adapters need bounded async calls. Tests simulate faults, not a hung real network.
- Debounce delays eligible work and preserves observed human boundaries; does not yet coalesce pending transport operations into a single flush. All non-owned messages are boundaries; config rejects unsupported alternative policies.
- Link policies currently one-to-one ordered pair, not multi-realm identity graph; verified challenge and profile refresh/attachment URL refresh handled by future adapter. Rendering supports semantic parts and size estimate; no platform-specific client rendering in core.
- Public routes only (safe default), no configurable private cross-platform ACL model. Advanced interaction actions/replies are model descriptors, not complete execution workflows.
- Reload is atomic for validation/replacement; older already queued intents drain with their captured rule, removed panel schedules cancel. Full pending revision migration, interval rescheduling and capability/provider schema negotiation remain pending.
- Memory retention for dedup, trace, historical managed refs is unbounded over long runtime (queue itself bounded). Add retention and production metrics before permanent deployment.
- No gradle wrapper because the environment had no Gradle and dependencies must remain offline; the JAR is standard and can be consumed by Gradle/Maven later.
- ADR and the original P0–P6 plan remain as targets. P6 explicitly deferred. Do not label all DoD complete until the remaining hardening work has been tested.
