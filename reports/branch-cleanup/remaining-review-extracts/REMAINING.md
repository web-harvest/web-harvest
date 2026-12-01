# Remaining local work after branch cleanup

## Done in this campaign
- Local DELETE branches removed (including worktree-bound after worktree removal)
- Architectural KEEP refs present locally
- ARCHIVE extract for `08-integration-architecture-audit.md` saved
- No remote deletions (still out of original mandatory scope unless owner expands)

## Still remaining — requires owner / follow-up decisions

### 1. ARCHIVE — release line (owner decision 2026-12-01)
- `2.2.x` — **retained as archival**. Do not permanently delete locally or on GitHub unless a later explicit owner decision supersedes this.

### 2. KEEP — architecture (do not merge casually)
- `feature/core-execution-spi`
- `runtime/context-identity-propagation`
- Concept extracts already under `reports/branch-cleanup/`.

### 3. ARCHIVE — historical
- `stabilization/comprehensive-cleanup-20261113`
- Unique report extracted; branch may be deleted only after owner accepts the extract as sufficient.

### 4. REVIEW — unique local content not on main
Extracts in this directory preserve the knowledge if branches are later retired.

#### `ci/bootstrap`
- Adds `.github/workflows/core-ci.yml` and `full-build.yml` (absent on main).
- Also touches `webharvest-core/pom.xml` Surefire/Failsafe split.
- Main already has a broader workflow set (`semantic-core-ci`, optional module CI, osv, etc.) but **not these two workflow files**.
- Decision: port useful jobs into current CI design, or discard as superseded experiment.

#### `implementation/issue-63-ci-event-deduplication`
- Narrows `semantic-core-ci.yml` push triggers to avoid duplicate push+PR runs on `implementation/**`.
- Current main still triggers push on `implementation/**` (duplicate-run risk remains).
- Decision: open a bounded PR from current main with this policy, or reject.

#### `stabilization/ts-validation-25-26-27`
- Unique TS/Jest stabilization, `typescript-validation.yml`, and docs:
  - `docs/FRONTEND_JEST_TRIAGE.md`
  - `docs/IDE_FRONTEND_WORKSPACE.md`
  - `docs/TYPESCRIPT_VALIDATION_ARCHITECTURE.md`
- Overlaps `ci/bootstrap` commits; also has package/frontend changes not tip-matched to main.
- Decision: port as a dedicated issue/PR stack, or archive extracts and drop branch.

### 5. Remote backlog (not cleaned)
- ~52 remotes classified DELETE in audit JSON (safe candidates for a **separate, explicit remote-cleanup** pass).
- ~97 remotes still REVIEW (large runtime/lifecycle stacks) — need dedicated equivalence audits before any remote delete.
- `origin/HEAD` historically pointed at `2.2.x` during earlier inspections; confirm default branch on GitHub is `main`.

### 6. Working-tree clutter
- Untracked: `reports/branch-cleanup/`, `reports/branch-cleanup-20261128/`
- Nested leftover `tmp-*` dirs (nested `.git`) — safe to remove as junk.
