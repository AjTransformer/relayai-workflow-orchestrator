# Run state machine

| State | How it is entered | What happens next |
| --- | --- | --- |
| queued | Trigger committed or the previous visit advanced | A worker claims the next ready job |
| running | Worker persisted the current attempt | Completion advances or ends the run; delay/backoff schedules a future claim |
| waiting_approval | An approval step created a pending decision and removed the job | Approve advances; reject or cancel ends the run |
| succeeded | The chosen edge has no target | Terminal |
| failed | A permanent error, exhausted retries, or max-steps cap | Terminal |
| cancelled | Operator cancellation or approval rejection | Terminal |

A delay has a `sleeping` step and a future job, while the run remains `running`. A recovered in-flight attempt is recorded as `interrupted` and is retried under the same visit. A step cap counts visits, not retries. Revisiting a node through a loop always increments the visit.
