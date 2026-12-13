# RelayAI API notes

The [official contract](API_CONTRACT.md) is unchanged. All platform endpoints require `Authorization: Bearer <RELAY_TOKEN>`. Webhooks use `X-Relay-Secret` instead.

- `PUT /workflows/{id}` saves the complete editable definition. The path and body ID must match. `GET /workflows/{id}` returns the draft as `definition`; `runnable` says whether a published copy exists. `POST /workflows/{id}/publish` replaces that copy.
- `GET /fixtures/payloads` exposes the official annotated demo inputs to authenticated users.
- `GET /runs?workflowId=...` returns up to 200 recent runs. `GET /runs/{id}` includes visit and attempt numbers plus the trace. AI prompts and HTTP headers are omitted from trace inputs to avoid exposing sensitive data.
- `POST /runs/{id}/cancel` stops future dispatch. A call already in flight cannot be rolled back.
- `GET /approvals?status=pending` lists actionable decisions. Use `approved`, `rejected`, or `cancelled` to inspect past decisions.
- `http_request` can read mock orders or post to the mock shipping/email/chat routes. To refund or replace an order, use an `order_action` after an approval. The URL in official fixtures at `http://localhost:9210` follows the configured `MOCK_WORLD_URL` at runtime.
