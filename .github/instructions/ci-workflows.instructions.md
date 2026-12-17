---
applyTo: ".github/workflows/**"
---

# GitHub Actions workflow instructions

Before editing any workflow:
- Read `AGENTS.md`, `docs/AGENT_WORKFLOW.md`, and the `webharvest-agent` skill.
- Inspect Issues #211 and #629, all open PRs touching `.github/workflows/**`, current workflow files and exact-head Actions runs.
- Claim an explicit CI issue and confirm no other PR/session owns the workflow or action-lock changes.
- Map each workflow's event triggers, branch/path filters, concurrency key, jobs, Maven commands/profiles, unique tests/coverage/security gates, artifacts and check names.

Safety:
- Never remove or weaken Core tests/JaCoCo, FTP coverage, Database/H2 tests, Java 17 reactor/static analysis, Groovy/JSR-223 compatibility, SBOM/OSV, action pinning or lockfile checks without a proven equivalent and an approved migration.
- Do not change required check names or add workflow-level path filters to potentially required checks until effective branch protection/rulesets are confirmed.
- Unknown changed paths must fail safe to broad validation.
- Concurrency must be scoped by workflow and PR/ref. Cancel only obsolete runs for the same PR/workflow; do not cancel another PR, scheduled scan, release or merge-queue validation.
- Avoid duplicate PR+push execution only when the second run provides no distinct evidence; preserve main-branch validation while branch protection is deferred.
- Keep a full-reactor/release validation path. Distinguish a planning-only report from an enforcing selector; a planner does not reduce CI until jobs actually consume its outputs.
- Do not interpret matching workflow names as proof of equivalent Maven coverage. Inspect actual Maven flags, profiles, test execution, JaCoCo and artifacts.
- Batch all related workflow edits into one commit to avoid repeated CI fan-out. Run actionlint and focused planner/workflow tests before pushing.
- Verify every relevant workflow on the exact PR head SHA and report run IDs and outcomes.
