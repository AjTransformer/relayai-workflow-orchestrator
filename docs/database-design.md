# Database design

Flyway applies three migrations to MySQL 8.4. The persistence layer uses Spring JDBC for explicit transactions and locking queries; Flyway owns all DDL.

- **workflows**: one row per definition ID, with editable draft and frozen published JSON. Editing a published workflow does not disable its previous runnable copy.
- **runs**: immutable definition and input snapshots plus current node, visit, status, timestamps and failure reason.
- **jobs**: at most one row per run. Readiness and lease expiration use database time. The owner token changes on every claim.
- **steps**: keyed by run, visit and attempt. Retries keep the visit; a backward edge creates a new visit.
- **approvals**: at most one approval per run visit, linked to the exact attempt that opened it. Decisions include actor and time.
- **ai_invocations**: one row per provider invocation within a step attempt, with token counts and a validation diagnostic when applicable.

Trigger creation writes the run and job together. Checkpoint and approval decisions write steps, run state, and the next job in the same transaction. The run trace reads a single transactional snapshot of its constituent rows.
