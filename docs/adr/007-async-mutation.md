# ADR 007 — Per-destination asynchronous mutations

Keep a single serialized, platform-independent state machine and checkpoint writer. The optional AsyncTransport port returns a future; Engine admits one active mutation per destination, polls completed futures, and keeps the rest of that destination FIFO. Synchronous transports continue to work unchanged.

The checkpoint image overlays an uncertain marker on all in-flight creates and adaptive edits, including when a different endpoint commits. It is not an exactly-once protocol: a restart may require reconciliation/inspection rather than resend. In-flight confirmation after a disconnect or human boundary cannot activate a previous adaptive block. Fixed edits/deletes retain the existing replay-safe policy.

Paper: four bounded mutation I/O threads, 16 waiting tasks (configured destinations are fewer). Cache updates are synchronized and message-tail observations monotonic. Shutdown interrupts I/O and holds the checkpoint writer lock until mutation/engine threads terminate. Discord rate-limit cache remains shared. Reads used for adaptive/fixed planning, member resolution, panel inspection and resynchronization are still synchronous on the engine worker; the new independent mutation port is not complete isolation from all network latency. 
