# Enhanced Metrics — Current Implementation Status

## Overview

The IDE exposes a session-metrics payload, but the available fields have different evidence levels:

- **Measured:** session duration and per-plugin elapsed execution time.
- **Derived proxy:** the IDE's `elementsProcessed` count is the number of variables copied into the final result map, not source records or loop iterations.
- **Not currently populated by the built-in runtime:** HTTP request/byte metrics and token resource counters.
- **Not measured:** CPU time and peak memory.

This guide describes the current implementation on the repository's canonical `main`. It does not treat an API field or accumulator method as proof that a runtime producer populates it.

---

## Verified implementation status

**Source audit baseline:** `1ff0f4302fa191bc431cd682ad64a1d22891a74e` (2026-12-06). The integration `main` at the time of this source audit was `63acc30216cff990789131ceb473c6558b72c04d`; the only commit after the source audit baseline changes this guide, not the runtime source paths used in the audit.

| Metric | Current implementation | Important limitation |
|---|---|---|
| **Duration** | Measured from the session start/end timestamps | Session wall-clock duration, not CPU time |
| **Elements processed** | In the IDE path, counts variables copied into the final result map | Not source records, documents, loop iterations or plugin invocations; the built-in Core service does not increment this counter |
| **Processing rate** | Derived from the IDE result-variable count and session duration | Inherits the result-variable proxy limitation |
| **Plugin breakdown** | Core `AbstractPlugin.execute()` records elapsed time into `SessionMetrics` for successful plugin completion and ordinary plugin failure after cleanup | Wall-clock invocation time, not CPU time; nested parent timings include child execution and must not be summed as exclusive time |
| **HTTP metrics** | Accumulator/API fields exist; the IDE copies only explicitly recorded tracker values | No current built-in HTTP producer records requests or bytes, so the normal IDE execution path emits no `httpMetrics` block |
| **Token usage** | The IDE creates an empty `TokenTrackerImpl` per job and may serialize its snapshot | No runtime producer records HTTP, CPU or memory usage; zero values mean no recorded value, not measured zero |
| **CPU / memory** | Fields exist in `TokenUsage` | No current runtime recording path was found |

### Why the values differ

**Plugin timing is measured.** `AbstractPlugin.execute()` captures a start time before invoking the plugin and records elapsed milliseconds in the session's `SessionMetrics` after plugin cleanup. The metric key is the configured XML element name. The accumulator aggregates elapsed time by that name. Since parent plugin execution can include nested child execution, these are inclusive elapsed durations rather than disjoint CPU slices.

**HTTP values are not currently measured.** `ExecutionManager` creates a `TokenTrackerImpl`, but `HttpPlugin` and `HttpServiceImpl` do not record into it, and `ScraperContext` does not expose that tracker to the Core HTTP path. At completion, `ExecutionManager.copyExplicitHttpMetrics()` copies values only if the tracker already contains recorded requests. An empty tracker stays empty. The former XML-tag-based synthetic HTTP fallback is not present in the current implementation.

**Token counters are explicit accumulators, not automatic instrumentation.** `TokenTrackerImpl.record(...)` stores caller-supplied values. The IDE's per-job tracker is initialized but no built-in producer records into it. Core's `WebHarvestServiceImpl` also does not currently consume `SessionOptions.isTrackTokens()` or create/connect a tracker in the execution path. CPU and memory fields therefore remain zero/default unless an external caller explicitly records values.

Do not treat zero/default token values as evidence that resource usage was measured and found to be zero.

---

## What the IDE currently displays

- Session duration from the session lifecycle.
- `elementsProcessed` and `processingRate` as result-variable proxies.
- Plugin breakdown from the Core plugin execution lifecycle when recorded values are available.
- HTTP metrics only if a producer explicitly records them; the standard built-in path currently does not.
- A separate `tokenUsage` payload may be present with zero/default counters because the IDE initializes an empty tracker.

There is no current XML-tag-based synthetic HTTP fallback or synthetic plugin-duration estimator on `main`.

---

## Available metrics and API surfaces

### 1. Basic session metrics

- **Duration:** session start-to-end wall-clock time in milliseconds.
- **Elements processed:** number of final result variables copied by the IDE's `ExecutionManager`.
- **Processing rate:** result variables per second, derived from that count and duration.
- **Status:** session lifecycle status such as RUNNING, COMPLETED or FAILED.

This result-variable count is separate from Core `SessionMetrics.getProcessedElements()` when a session is run through the built-in Core service, which does not currently populate that counter.

### 2. Plugin breakdown

The Core plugin lifecycle records elapsed time through `SessionMetrics.recordPluginExecution()`. The IDE includes the aggregated `pluginBreakdown` map in the completed-execution WebSocket `sessionInfo` when the map is non-empty.

Interpret these values as inclusive wall-clock durations per plugin element name:
- A parent plugin's duration can include time spent in nested children.
- The same nested execution is therefore represented in both parent and child totals.
- The values are not CPU time and should not be summed to infer total session duration.
- They can help identify where elapsed time is observed, but they are not an exclusive-time profiler.

### 3. HTTP metrics

`SessionMetrics` exposes an explicit `recordHttpRequest(bytesDownloaded, bytesUploaded, responseTimeMs)` accumulator method. The method is not currently called by the built-in HTTP adapter.

The IDE's job tracker supports explicit `HTTP_REQUEST` and `HTTP_BYTES` counters, but no current call site in `HttpPlugin`, `HttpServiceImpl` or `ScraperContext` records those values. Consequently, the normal built-in path does not provide request counts, payload bytes or response latency.

The HTTP service does materialize response bodies and knows their byte length, but that fact alone does not mean the value is recorded in session metrics.

### 4. Token usage (not instrumented)

`TokenUsage` defines HTTP request/byte, CPU-time and memory-peak fields. `TokenTrackerImpl` stores values only when a caller explicitly invokes `record(...)`.

- The IDE initializes a tracker for each job but does not connect it to the Core HTTP execution path.
- The Core `SessionOptions.trackTokens` option is stored, but the built-in `WebHarvestServiceImpl` does not currently consume it.
- No current built-in recording path was found for CPU time or peak memory.
- A zero/default value is not a measured zero.

See [Issue #168](https://github.com/web-harvest/web-harvest/issues/168) for the remaining Core-owned instrumentation work.

---

## API and payload boundaries

- `GET /api/execution/{id}/info` is handled by `ExecutionControlServlet` and returns execution identity/configuration, status and progress; it is not the metrics endpoint.
- `GET /api/sessions/history` returns timestamp, duration, result-variable count, processing rate, configuration name and status. It does not include HTTP metrics or plugin breakdown.
- The completed-execution WebSocket status message may include `sessionInfo` with duration, `elementsProcessed`, `processingRate`, and a non-empty `pluginBreakdown`.
- `httpMetrics` is included only when the session HTTP request counter is greater than zero; the built-in HTTP path currently does not populate it.
- `tokenUsage` is a separate top-level WebSocket field when a job tracker exists. The IDE-created tracker currently produces zero/default values.

Example shape (illustrative values only):

```json
{
  "status": "COMPLETED",
  "sessionInfo": {
    "duration": 150,
    "elementsProcessed": 2,
    "processingRate": 13.33,
    "pluginBreakdown": {
      "config": 150,
      "http": 120,
      "def": 5
    }
  },
  "tokenUsage": {
    "httpRequests": 0,
    "httpBytes": 0,
    "cpuTimeMs": 0,
    "memoryPeakBytes": 0
  }
}
```

The example's plugin timings are illustrative measured-duration fields; the zero token values illustrate an empty tracker, not measured resource consumption. An `httpMetrics` object is intentionally absent.

---

## Operational guidance

- Use session duration as wall-clock session timing.
- Treat `elementsProcessed` and `processingRate` as result-variable proxies, not source-record throughput.
- Use plugin breakdown as inclusive elapsed-time evidence; do not sum nested plugin durations or interpret them as CPU utilization.
- Do not use HTTP or token fields for bandwidth budgets, billing, capacity planning or performance alerts until real producers and deterministic tests are implemented.
- Do not infer measured zero consumption from absent or zero/default HTTP, CPU or memory counters.

---

## Verification and known test gaps

- `SessionMetricsTest` verifies session timing and the processed-element counter; it does not test HTTP or plugin metric production. `TokenTrackerTest` exercises the explicit tracker API, not automatic runtime instrumentation.
- The current IDE `EnhancedMetricsTest` uses public external HTTP endpoints and permits the HTTP metrics block to be absent. It is not deterministic proof of HTTP instrumentation.
- Its plugin-breakdown test queries `/api/execution/{id}/info`, whose current handler returns status/progress information rather than plugin metrics; the test does not establish that the WebSocket plugin breakdown is correct.
- A deterministic HTTP metrics test should use a local server with known response bodies and assert exact request/byte semantics, including empty responses and failures.
- Plugin timing should have a deterministic test that exercises real plugin lifecycle execution and asserts the resulting session metric, including nested timing semantics.

---

## Current limitations and follow-up work

- **HTTP:** define request/response byte and failure semantics, connect a Core-owned instrumentation capability to the actual HTTP execution boundary, and add local deterministic tests.
- **Plugin timing:** the source-level lifecycle producer exists; add focused tests and reconcile the remaining acceptance wording in Issue #168.
- **CPU/memory:** expose only if a reliable portable measurement source is selected and tested.
- **Result count:** the IDE currently counts final result variables; it does not count source records or loop iterations. Core's processed-element accumulator is not populated by the built-in service.
- **Element limit:** `SessionOptions.maxElements` caps started plugin invocations per session; `SessionMetrics.isPluginInvocationLimitReached()` signals early completion. Distinct from parse-time XML limits in `SemanticXmlAnalyzer`.
- No release version or delivery date is committed for real HTTP/resource telemetry.

---

## Related documentation

- [Session Management](webharvest-core/SESSION_API_REFERENCE.md)
- [Historical Session History reference](docs/archive/SESSION_HISTORY.md)
- [TokenTracker API source](webharvest-core/src/main/java/org/webharvest/runtime/tracking/TokenTracker.java)
- [IDE Guide](docs/web/ide.html)

---

**Source evidence baseline:** `1ff0f4302fa191bc431cd682ad64a1d22891a74e`  
**Integration main at audit time:** `63acc30216cff990789131ceb473c6558b72c04d` (the intervening commit was documentation-only; audited runtime source was unchanged).  
**Review date:** 2026-12-07  
**Status:** Session duration and plugin elapsed-time metrics are measured; built-in HTTP/token resource metrics remain unpopulated, and CPU/memory are not measured.
