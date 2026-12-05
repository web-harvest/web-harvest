# Pause/Resume Execution — Cooperative Checkpoints

**Status:** Implemented for IDE-managed executions. Validation is running in the associated pull request.

Pause and resume are cooperative. The IDE does not preempt a plugin operation that is already running.

## State transitions

1. A successful `POST /api/execution/{id}/pause` returns **`PAUSE_REQUESTED`**.
2. Core reaches the next plugin execution checkpoint. The worker then publishes **`PAUSED`** and blocks.
3. `POST /api/execution/{id}/resume` clears a pending pause request or releases a worker already blocked at a checkpoint. The response and WebSocket state are **`RUNNING`**.
4. `POST /api/execution/{id}/stop` wakes a paused worker and interrupts interruptible in-flight work. Cancellation is reported as **`STOPPED`**, not successful completion.

The pause latency is bounded by the current plugin's completion time only when that plugin returns or responds to interruption. A long-running or non-interruptible plugin cannot be suspended in the middle of its operation. If execution finishes before another checkpoint is reached, the job may transition from `PAUSE_REQUESTED` directly to a terminal state without publishing `PAUSED`.

## Runtime boundary

Core owns the optional `ExecutionControl` contract exposed by `DynamicScopeContext`. Standalone and legacy contexts receive a no-op implementation, so they do not depend on the IDE or a particular IoC container. The IDE binds its `ExecutionJob` as the host adapter.

`AbstractPlugin.execute()` reaches the checkpoint before publishing the plugin-start event. Nested plugin bodies and loop iterations reach the same boundary through child plugin execution. The Core runtime contains no dependency on IDE classes or static IDE thread-local state.

## Verification

The implementation is covered by:
- Core plugin lifecycle checkpoint coverage in `AbstractPluginExecuteBodyWithChildrenTest`.
- IDE job state-machine tests for pending pause, acknowledged pause, resume-before-checkpoint, and stop-while-paused in `ExecutionJobPauseResumeTest`.
- IDE WebSocket/API integration tests in `PauseResumeTest`, including proof that execution does not complete while paused and continues after resume.

The exact-head Maven/IDE CI result is authoritative. The former v2.2.0 guide remains archived at [`docs/archive/PAUSE_RESUME_GUIDE-2.2.0.md`](docs/archive/PAUSE_RESUME_GUIDE-2.2.0.md).
