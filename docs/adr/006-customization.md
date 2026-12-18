# ADR 006 — Safe customization, live policy reload and provider snapshots

Use literal templates compiled to semantic parts. Only {message}, {actor}, {event}, {source} placeholders, exactly one {message}; no evaluation, no expansion of user text and no synthesized mention/action targets. StateCodec v2 adds template to captured rules, reads real v1 checkpoints; newer checkpoint files cannot be opened by the old binary.

Panel providers publish bounded snapshots via platform-neutral registry. No user callback runs on the core worker, no server API off-thread. Built-in online/economy snapshots, optional namespaced custom providers; configured panels only. Values finite numeric rows; labels untrusted text. Use rank or metrics output and optional title.

Reload only policies.json with same startup credentials, endpoints and authorization. Require no pending intents to avoid reassigning queued refs; stage a new Engine on a detached snapshot, validate then save and switch. Changed panel cadence refreshed without changing ref; removed panels leave old remote messages as historical data. Slash registration separately reconciles marked commands, does not intentionally overwrite foreign names. No atomic transaction with Discord command registry.

Discord limiter learns route/bucket and major resource key from response headers, respects global/shared 429 and reset-after, bounded cache, no sleep on game thread. Same core worker remains serialized; full parallel destination execution is a future change requiring a different checkpoint protocol.
