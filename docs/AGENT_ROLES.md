# WebHarvest Specialist Responsibilities

This catalog describes specialist perspectives the single ChatGPT browser Coordinator applies while working. These are not separate chats, Worker sessions, subagents or identities.

## Operating model

- One persistent ChatGPT browser conversation owns the WebHarvest Coordinator role and the Issue #680 lease.
- One active product Issue/PR is implemented at a time.
- The Coordinator selects tasks, inspects code, implements changes through the connected write-capable GitHub integration, verifies the exact PR head and closes work.
- GitHub Actions may run independent test and security jobs in parallel. These jobs are CI, not coding agents.
- The maintainer does not start Worker chats or relay task prompts.

## Specialist perspectives

### Core architecture

Focus on the IoC-neutral kernel, lifecycle, runtime/execution contracts, versioned Plugin SPI, authoritative registry/discovery, semantic capability/validation contracts and Core-owned configuration.

Boundaries:
- Optional adapters must not dictate Core architecture.
- Preserve historical XML config/schema compatibility where required.
- Do not change shared build/CI policy opportunistically.

### IDE and Control Plane

Focus on the visual editor, graph layout/interactions, IDE backend/API, frontend state, diagnostics and accessibility.

Boundaries:
- The IDE must not become an alternative authority for runtime semantics.
- Do not duplicate Core-owned capability or validation truth.

### CI and build

Focus on Maven reproducibility, GitHub Actions triggers/concurrency, lockfiles, action pinning, SBOM/OSV and build provenance.

Boundaries:
- Never weaken or suppress required tests, coverage, security or static-analysis gates.
- Shared workflow changes require a fresh ownership and trigger-impact review.
- Do not cancel another PR's, release or scheduled validation.

### Quality and tests

Focus on Core/plugin contract tests, integration tests (including H2/Database where applicable), XML compatibility, packaging and meaningful coverage improvements.

Boundaries:
- Tests verify externally observable contracts, not only implementation details.
- Do not create test-only PRs for work already covered by active work.
- Do not alter coverage thresholds to make a task pass.

### Extensions

Focus on Database, FTP, Mail, Browser and ZIP adapters, provider integration and extension packaging.

Boundaries:
- Optional integrations are downstream consumers of stable Core contracts.
- Adapter refactors must not silently expand Core or alter shared SPI.
- Prioritize only critical correctness/security work, required conformance or explicitly accepted bounded work.

### Documentation and release engineering

Focus on public API Javadoc, doclint, user/developer guides, examples, migration docs, changelog, release notes and artifact inspection.

Boundaries:
- Documentation must not promise unimplemented behavior.
- Preparing release evidence is allowed; tagging, publishing and production deployment require explicit maintainer authorization.
- Release readiness is an independent gate, not a replacement for Core-first product priorities.

## Coordinator checklist for every task

1. Inspect the active Issue, linked decisions, all relevant open PRs and changed-file overlap.
2. Record one bounded objective, non-goals, acceptance criteria, dependencies, risks, expected paths and verification plan.
3. Choose relevant specialist perspective(s) above and apply them in this same Coordinator conversation.
4. Implement one task/branch/PR. Do not invent independent Worker identities.
5. Run exact relevant tests/checks and review the complete diff.
6. Merge only after exact-head gates pass; verify the merge commit and post-merge checks.
7. Update the canonical Issue and #680 checkpoint with evidence and the next action.

## Escalation

Stop and ask the maintainer before unresolved product/architecture choices, high-risk security judgments without clear policy, release publication, production deployment, credential/signing changes, branch protection changes, destructive repository actions or any change that requires weakening a required CI gate.
