# Verification report

Tested with JDK 17, Spring Boot 3.5, MySQL 8.4.11, and the unchanged Python mock world. Flyway applied all three migrations to a clean `relay_db`, and the four official seeds loaded as published.

| Check | Observed result | Evidence |
| --- | --- | --- |
| Starter fixture validation | 7 node types, 4 workflows, 8 sample payloads. The same mock action key executed once and replayed once. | Official `scripts/validate_pack.py` and mock-world ledger |
| JUnit + MySQL integration | 7 passed; covered publish validation, templates, schema repair, concurrent claims, stale-owner fencing, frozen snapshots, and approval rejection. | [Maven verify](../verification/maven-verify.txt) |
| Official contract smoke test | 28 passed, 0 warnings, 0 failed; the runaway run stopped at the step cap. | [Smoke output](../verification/smoke-test.txt) |
| Live kill during seeded delay | Restarted JVM finished the same four-step run; two emails and one shipment executed, no duplicates. | [Kill-and-resume evidence](../verification/delay.txt) |
| Live kill after side effect, before checkpoint | New JVM reclaimed the lease and retried the interrupted visit; one chat message executed and one replay was absorbed. | [Crash-window evidence](../verification/crash_window.txt) |
| External dependency failure | Three HTTP 503 attempts with backoff, then terminal failure. A fresh run succeeded after recovery. | [Failure drill](../verification/failure.txt) |
| Hosted model attempt | OpenAI returned HTTP 401 (`invalid_api_key`); no hosted classification was counted as a pass. | [Hosted attempt](../verification/ai-provider.txt) |

See [run_drills.py](../verification/run_drills.py) and the [README](../README.md) for commands. The crash-window drill proxy forwards to the official mock world, withholds the acknowledgment until Relay is killed, and does not change the mock world's ledger behavior. The explainer video is outside this coding delivery scope.

Local Qwen completed inference and produced schema-valid output, but misclassified the complaint. Relay paused at the approval gate without executing a refund. See [local model attempt](../verification/ai-local-model.txt). OpenRouter is configured for the user's own key and was not live-tested.
