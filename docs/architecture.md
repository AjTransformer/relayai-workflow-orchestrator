# Architecture

RelayAI is a Java 17 / Spring Boot modular monolith. The static console calls the REST controllers on the same origin. The API and scheduler use the same MySQL database; no queue state is held only in memory.

```mermaid
flowchart LR
    Console --> API
    Webhook --> API
    API --> DB[(MySQL)]
    Worker --> DB
    Worker --> Executors
    Executors --> World[Official Python mock world]
    Executors --> Model[Spring AI / model provider]
```

Workflow validation loads the node catalog packaged from the official fixture at build time. The trigger service snapshots the current published definition. A worker claims one ready job, prepares the visit and resolves templates, runs the external work outside DB transactions, then checkpoints the result. The executor registry dispatches typed nodes; executors cannot alter run state or create approvals. The run engine alone interprets outcomes, checks the database-backed approval gate, and advances a declared edge.

The console has no access to model or database credentials. The demo API uses one operator identity; the operator token is stored only in browser session storage. AI calls have no tools and do not receive system credentials. See [recovery and idempotency](recovery-and-idempotency.md) for the boundaries of mock-world guarantees.
