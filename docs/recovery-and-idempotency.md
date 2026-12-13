# Recovery and idempotency

Claims use `FOR UPDATE SKIP LOCKED` and expire after 45 seconds. No lock is held across an external request. Before preparing or checkpointing a step, the engine locks its run and checks the owner and lease. A replaced or expired owner cannot overwrite a newer checkpoint.

The engine persists the attempt before calling a dependency. A successful checkpoint stores its output and advances or ends the run atomically. If Relay dies after the mock world commits but before Relay checkpoints, the next worker marks the attempt interrupted, resolves the same input from the immutable snapshot and prior outputs, and sends the same key: `run_id:node_id:visit`. The mock world returns its cached result without repeating the effect. A new loop visit receives a new key.

Transient HTTP failures retry up to three attempts, with 500 ms then 1 s backoff. Timed delays write a future readiness timestamp instead of sleeping in the worker. On restart, they finish at the original deadline. HTTP access is limited to the mock world's supported non-sensitive routes; refund and replacement routes are reachable only through the gated order executor.

The guarantee depends on a destination retaining its idempotency records. The official mock world keeps them in memory, so keep it running during a Relay crash drill. A worker interruption can repeat an AI invocation; the adapter does not claim exactly-once inference or billing.
