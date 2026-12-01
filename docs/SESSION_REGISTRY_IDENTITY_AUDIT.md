# Session Registry Identity and Cleanup Ownership

**Status:** Source-backed audit with original finding resolved in the current built-in implementation.
**Historical finding:** 2026-11-24, based on an earlier source snapshot.
**Current source baseline:** `main` at `7bf9a3f7792c1eafbc339e410a975283de4fb827` (2026-12-01).
**Scope:** Session-ID uniqueness and stale cleanup ownership. This is not a full session lifecycle or worker-quiescence audit.

## 1. Historical finding

The 2026-11-24 audit found that session registration permitted replacement by ID and removal accepted only the ID. A delayed cleanup for an older session could therefore remove a newer registration under the same key.

That finding was valid for its recorded baseline. It must not be treated as a current description of the built-in registry.

## 2. Current implementation

The current `SessionRegistry` contract provides:

- `register(ScraperSession)` rejects a duplicate registered ID.
- `unregisterIfOwner(ScraperSession)` removes only if the exact session instance still owns the ID.
- `SessionRegistryImpl.unregisterIfOwner()` uses the atomic `ConcurrentHashMap.remove(sessionId, session)` compare-and-remove operation.

The built-in `WebHarvestServiceImpl` uses `unregisterIfOwner(session)` when rolling back a failed admission, so stale cleanup does not remove a newer session that happens to share the same public ID.

## 3. Test evidence

`SessionRegistryTest` contains:

- `testRegister_DuplicateIdRejectedWithoutReplacing`: a second object with the same ID is rejected and the original remains registered.
- `testUnregister_StaleSessionCannotRemoveCurrentOwner`: a stale object cannot unregister the current owner; the original remains registered.

These are source-confirmed test cases. The exact-head Java 17 full-reactor workflow for PR #470 (head `682b7706f67cfe02092f45ee61ed22418e708067`) completed successfully after #469 had been merged, so the current test source was included in a successful full-reactor run. This note does not claim a separate isolated test invocation.

## 4. Remaining boundaries

The identity-safe removal contract resolves the specific stale-removal finding. It does not make registry removal equivalent to cancellation, worker exit, quiescence, resource drain or retention policy. Those remain distinct lifecycle concepts and are covered by the execution/session/resource audits.

The default interface implementation of `unregisterIfOwner` for custom registry implementations performs lookup, identity comparison and then ID-based removal as a compatibility fallback; only implementations that override it with an atomic compare-and-remove provide the atomic guarantee. Custom registry implementers must override it if concurrent replacement/removal is supported.

## 5. Disposition

**Resolved for the built-in `SessionRegistryImpl` path.** Retain this document as a reconciliation of the historical audit, not as an open production defect.
