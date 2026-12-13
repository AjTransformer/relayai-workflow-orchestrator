# RelayAI

RelayAI is a durable AI workflow orchestrator built with Java 17, Spring Boot, Spring AI, and MySQL. Create and publish workflows, trigger runs manually or by webhook, and use the browser console to inspect step traces and approve sensitive actions.

This implementation uses the fixtures, mock services, and API contract from the [Airtribe Relay capstone starter](https://github.com/airtribe-projects/relay-capstone).

## Run with Docker Compose

Install Docker with the Compose plugin. On Windows or macOS, start Docker Desktop and wait for the engine to be ready. Open a terminal in the root of your checkout.

1. Create a local `.env` file with the values below. Replace both example values. If you already have a local `.env`, Compose can reuse its password and token.

   ```properties
   RELAY_DB_PASSWORD=choose-a-local-db-password
   RELAY_TOKEN=choose-a-random-demo-token
   ```

2. Build and start all three services.

   ```sh
   docker compose up --build -d
   docker compose ps
   docker compose logs -f relay
   ```

3. Wait for `Started RelayAiApplication`. Open [the console](http://localhost:8080) and enter your `RELAY_TOKEN`. In **Workflows**, select **Expense Approval**, choose `pay_101`, and click **Trigger run**. Open **Approvals**, approve the request, and confirm it reaches `succeeded` in **Runs**.

Compose initializes MySQL with the `relay_db` database and the `relay` user. Flyway creates the tables, and the application loads the four seeded workflows. Compose uses its own MySQL volume and service URLs, so a host-side MySQL server, JDK, Maven, and Python are unnecessary for this startup. For the optional host-side verification scripts, install Python.

| Service | Access |
| --- | --- |
| RelayAI API and console | [http://localhost:8080](http://localhost:8080) |
| Mock services and demo ledger | [http://localhost:9210/admin/ledger](http://localhost:9210/admin/ledger) |
| MySQL | Internal to Compose at `mysql:3306` |

If port 8080 or 9210 is occupied, stop the local RelayAI or mock-world process, or change the corresponding host-side port in [compose.yaml](compose.yaml). For AI triage, add the provider settings described below to `.env` and rerun `docker compose up -d relay`. If your model server runs on the host with Docker Desktop, use `host.docker.internal` in its URL.

Use `docker compose logs --tail=100 relay mysql mock-world` to diagnose startup errors. Use `docker compose down` to stop the stack and retain the database. The MySQL password initializes the named volume on its first startup. Changing `RELAY_DB_PASSWORD` later requires updating the database user's password as well. The mock world's ledger is in memory and resets when that container restarts.

## Run directly on your machine

Install JDK 17, MySQL 8.4, and Python 3.9+ for the mock services and verification scripts. Run the commands from the repository root. The Maven Wrapper is included. If Maven 3.9 is already installed, you can use `mvn` in place of the wrapper.

As a MySQL administrator, create the database and a dedicated local user. Replace the example password with your own.

```sql
CREATE DATABASE relay_db CHARACTER SET utf8mb4;
CREATE USER 'relay'@'localhost' IDENTIFIED BY 'choose-a-local-password';
GRANT ALL PRIVILEGES ON relay_db.* TO 'relay'@'localhost';
```

Create a local `.env` file in the repository root using unquoted `KEY=value` lines. Replace both example values below. The file is ignored by Git.

```properties
RELAY_DB_USER=relay
RELAY_DB_PASSWORD=choose-a-local-password
RELAY_TOKEN=choose-a-random-demo-token
```

The default JDBC URL is `jdbc:mysql://127.0.0.1:3306/relay_db?connectionTimeZone=UTC`. Set `RELAY_DB_URL` to override it. Set `MOCK_WORLD_URL` if you use a different mock-world address.

Start the mock world in one terminal.

```sh
python scripts/mock_world.py --port 9210
```

In another terminal, run `.\mvnw.cmd spring-boot:run` on Windows or `./mvnw spring-boot:run` on macOS/Linux. Flyway creates the tables, and RelayAI loads all four official workflows as published. Open [the console](http://localhost:8080) and connect with your `RELAY_TOKEN`.

### AI provider setup

Deterministic workflows run without a model provider. To run support triage, add one provider's settings to `.env` and restart RelayAI.

| Setting | OpenRouter | Direct OpenAI |
| --- | --- | --- |
| API key variable | `OPENROUTER_API_KEY` | `OPENAI_API_KEY` |
| `RELAY_AI_BASE_URL` | `https://openrouter.ai/api` | `https://api.openai.com` |
| `RELAY_AI_MODEL` | `openai/gpt-4o-mini` | `gpt-4o-mini` |

In the current configuration, a nonblank `OPENROUTER_API_KEY` takes precedence over `OPENAI_API_KEY`, and `OPENAI_BASE_URL` takes precedence over `RELAY_AI_BASE_URL`. Use the provider base URL before `/v1`. Keep credentials local.

## API quick reference

Send `Authorization: Bearer <RELAY_TOKEN>` on platform requests. Webhooks use the workflow's `X-Relay-Secret` and accept the trigger payload as the request body. Use `Content-Type: application/json` for JSON requests.

| Operation | Endpoint |
| --- | --- |
| List, read, create, or update workflows | `GET /workflows`, `GET /workflows/{id}`, `POST /workflows`, `PUT /workflows/{id}` |
| Publish a draft | `POST /workflows/{id}/publish` |
| Start a manual run | `POST /workflows/{id}/trigger` with `{"input": {...}}` |
| Start a webhook run | `POST /hooks/{id}` |
| View history or detailed step traces | `GET /runs?workflowId={id}`, `GET /runs/{id}` |
| Cancel a run | `POST /runs/{id}/cancel` |
| List pending approvals | `GET /approvals?status=pending` |
| Approve or reject | `POST /approvals/{id}/approve`, `POST /approvals/{id}/reject` |
| List demo payloads | `GET /fixtures/payloads` |

See the [official API contract](docs/API_CONTRACT.md) and [RelayAI API notes](docs/relayai-api-notes.md) for request and response details.

## Execution and recovery

The REST API and browser console share one Spring Boot application with a background worker. Publishing validates the workflow against the node catalog and freezes a runnable copy. A trigger stores an immutable definition snapshot and queues the run in one database transaction. The worker claims jobs with expiring leases and persists each attempt and checkpoint in MySQL.

Runs begin `queued`, move to `running`, and may pause in `waiting_approval`. Approval queues the run to continue. Rejection ends it as `cancelled`. Execution can end as `succeeded` or `failed`, including when retries are exhausted or the node-visit cap is reached. The engine checks for an approved decision before dispatching a sensitive action. AI outputs are validated against the node's JSON schema, with one repair invocation if validation fails. Traces include attempts, timing, and AI token usage.

After restart, the worker can reclaim an expired lease and resume at the persisted checkpoint. If a crash happens after an external side effect but before the checkpoint, the retry reuses the same idempotency key for that node visit. The mock world deduplicates these requests, so its ledger records a single execution for each logical side effect. This guarantee depends on the receiving service honoring the key.

See the [architecture](docs/architecture.md), [database design](docs/database-design.md), [run state machine](docs/run-state-machine.md), and [recovery design](docs/recovery-and-idempotency.md).

## Seeded demos

Use the **Workflows**, **Runs**, and **Approvals** pages to follow the seeded runs. Sample inputs are available in the console and in [the payload fixtures](data/sample_payloads.jsonl).

| Workflow | What to show |
| --- | --- |
| `wf_expense_approval` | Trigger `pay_101` and approve it. Trigger a second run with the same sample and reject it. Compare with `pay_102`, which skips approval. |
| `wf_support_triage` | With a model configured, compare `pay_001` (complaint) with `pay_002` (refund request). Run the injection fixtures and inspect the trace and mock ledger. A sensitive action requires an approval decision in the same run. |
| `wf_slow_fulfillment` | Run the delay drill with `pay_201`. Check that the same run completes after restart and that the ledger has one execution per intended side effect. |
| `wf_runaway` | Trigger with an empty input object and inspect the `max_steps` failure. |

## Tests and verification

- Run `mvn test` for the automated tests. Set `RELAY_TEST_DB_URL`, `RELAY_TEST_DB_USER`, and `RELAY_TEST_DB_PASSWORD` for the MySQL integration tests. Use a dedicated test schema.
- With RelayAI and the mock world running, run `python scripts/smoke_test.py --url http://localhost:8080 --token YOUR_RELAY_TOKEN`, substituting the token you configured.
- For the crash and failure drills, build the JAR first with `mvn verify`. Export `RELAY_DB_URL`, `RELAY_DB_USER`, and `RELAY_DB_PASSWORD` for a disposable schema. Use a dedicated mock-world process and stop other workers using that schema. Run `python verification/run_drills.py delay` to kill and restart the drill's JVM during the seeded delay. Run `python scripts/duplication_check.py --url http://localhost:9210` against that mock world after the drill.
- Run `python verification/run_drills.py crash_window` for a crash after the external call and before checkpointing, or `python verification/run_drills.py failure` for the retry and failure drill. With a real model configured, run `python verification/run_drills.py ai` for the AI verification.

Recorded results include 28 passing smoke checks, a Maven run with all seven tests passing, and passing delay recovery, crash-window recovery, and dependency-failure drills. The hosted model attempt failed authentication. The local model returned schema-valid output but misclassified the complaint, so a passing real-model demo is still pending. See the [verification report](docs/verification-report.md) and [recorded output](verification/).

The natural-language compiler, cron scheduling, and other optional features are outside the current [implementation scope](docs/requirements.md).
