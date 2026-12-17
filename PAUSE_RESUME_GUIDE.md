# Pause/Resume Execution

**Current status:** Pause and resume are connected to the Core execution path through runtime-owned execution checkpoints. A pause request is acknowledged only when the worker reaches a safe checkpoint; an accepted request is not itself proof that the worker is already paused.

## Runtime behavior

- The IDE binds each execution job to the Core session through the host-neutral `ExecutionControl` contract. Core does not depend on the IDE module.
- Checkpoints are reached before child-plugin dispatch, before direct root-plugin dispatch, and at the plugin body-execution boundary. Loop body executions therefore reach a checkpoint at their normal iteration boundary.
- A pause request first enters `PAUSE_REQUESTED`. The job reports `PAUSED` only after the worker reaches a checkpoint and blocks.
- Resume releases the worker, which continues from the next safe execution boundary.
- Stop while paused wakes and interrupts the worker; the execution is reported as `STOPPED`, not as a failed execution caused by the control-flow interruption.
- Custom `ScraperSession` implementations that do not provide an execution controller retain the no-op compatibility behavior.

## Limits

Pause is cooperative. It does **not** suspend a plugin while that plugin is inside blocking I/O or another operation that does not reach a Core checkpoint. The pause request remains pending until execution reaches the next checkpoint. Stop responsiveness during external blocking work depends on that operation's own interruption/cancellation behavior.

Nested Loop bodies use the same plugin-body checkpoints on each normal body invocation. A long-running plugin body cannot be paused in the middle unless it explicitly cooperates with the execution-control contract.

## Operational guidance

- Treat `PAUSE_REQUESTED` as a pending request, not as proof that execution has stopped.
- Treat `PAUSED` as the worker's checkpoint acknowledgement.
- After resume, expect execution to continue at the next safe boundary; in-flight work is not replayed.
- Stop is supported while paused and releases the waiting worker.

The former v2.2.0 guide is preserved as a historical record at [`docs/archive/PAUSE_RESUME_GUIDE-2.2.0.md`](docs/archive/PAUSE_RESUME_GUIDE-2.2.0.md).
