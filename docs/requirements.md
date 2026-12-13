# Implementation scope

RelayAI implements the Must Have requirements in [the official problem statement](../RELAY_PROBLEM_STATEMENT.md). The published seed definitions, node catalog, sample payloads, mock world, and verification scripts come from the official starter and are unchanged.

| Requirement | Implementation |
| --- | --- |
| Draft, publish, snapshot | Catalog-based validation, editable draft and runnable published copy, immutable run snapshot |
| Manual and webhook triggers | Authenticated REST endpoints; webhook secrets verified separately from platform tokens |
| Durable workflow execution | MySQL queue, expiring leases, attempts, scheduled retries and persisted delays |
| Nodes | HTTP, condition, delay, notify, AI, approval, order action |
| AI | Spring AI ChatClient with an OpenAI-compatible endpoint; JSON Schema validation and one repair |
| Human gates | Durable decisions, rejection cancellation, run-wide approval checks before sensitive dispatch |
| Operator console | Workflow JSON editor, sample inputs, run history and attempt traces, approval queue |
| Run protection | Node-visit cap, bounded external calls, per-step retries, keyed mock-world effects |

Optional cron scheduling, NL compilation, parallel branches, distinct user roles, real messaging integrations, wall-clock caps, and per-run token budgets are not implemented.
