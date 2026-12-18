# ADR 005 — Durable checkpoints and conservative recovery

Status: implemented increment for v0.3.

Keep Java 21 core and serialized cooperative worker. Introduce a platform-neutral Checkpoint port and versioned, bounded binary state codec; no platform libraries, filesystem or clock calls in core. Paper supplies atomic, checksummed files (force data then atomic rename, attempt directory fsync), single-writer lock, restrictive file permissions and stable scope hash. Existing account-links.properties remains authority for verified associations.

Checkpoint before external mutation and after result. A create in a pre-send checkpoint is marked uncertain: after crash, reconcile if possible, otherwise block its destination; never automatically repeat. Edit/delete may be replayed against the same ref, adaptive edits recheck tail. Do not promise exactly-once. Pairs between remote/local state cannot be committed atomically. A disk failure pauses delivery, does not silently reset state. Pending work is bounded; ordinary historic refs are reclaimed, dedup/trace/profile caches bounded. Retain pending keys even outside dedup window.

Choice: use standard JDK atomic files initially instead of SQLite to preserve offline reproducibility and no external dependency. Whole-state checkpoint I/O can be expensive; benchmark live throughput, move to incremental transactional DB behind port if needed. File scope changes require stopped operator migration. State includes chat content and metadata; privacy/backup retention is operator responsibility. Never store Discord credentials in the state payload. Tests cover byte roundtrip, cross-instance restore, crash-window replay/unknown, and atomic adapter file behavior.
