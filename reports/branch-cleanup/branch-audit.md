# WebHarvest branch audit — local cleanup gate

- **Audit date:** 2026-12-01
- **origin/main SHA:** `0b125f937716bfeb09d035346927757a9ecc8757`
- **Local branches at audit:** 13
- **Remote-tracking branches (origin, excl. HEAD):** 145 (pre-deletion audit snapshot)
- **Remote branches deleted after classification:** 45 (see `remote-deleted.txt`; list independently counted)
- **Post-cleanup branch-count note:** the operator reported 146 → 101; this uses a different counting basis than the 145-ref pre-cleanup snapshot, so the figures are not directly subtracted here.
- **SourceForge:** not used
- **Open PRs at audit:** 0

## Method

1. `git fetch origin --prune`
2. Ahead/behind vs `origin/main`, ancestry, `git cherry` patch-id equivalence
3. Three-dot file lists and tip-blob comparison for changed paths
4. Targeted semantic checks (XXE features/tests, LoopbackRequestGuardFilter, SBOM tools, Jetty/HtmlUnit, redaction, ExecutionOwner)
5. Classification: KEEP / HOLD / ARCHIVE / DELETE / REVIEW

## Classification counts

- **KEEP:** 3
- **HOLD:** 1
- **ARCHIVE:** 1
- **DELETE:** 52
- **REVIEW:** 97

## Forced retention

| Branch | Class | Reason |
|---|---|---|
| `main` | KEEP | Canonical integration line |
| `2.2.x` | ARCHIVE | Retained as archival by explicit owner decision on 2026-12-01; do not delete without a later explicit decision |
| `feature/core-execution-spi` | KEEP | Architectural SPI concept; remote-only locally; do not merge now |
| `runtime/context-identity-propagation` | KEEP | Architectural identity propagation concept; remote-only locally; do not merge now |
| `stabilization/comprehensive-cleanup-20261113` | ARCHIVE | Historical GO/STOP architecture audit; extract preserved under `reports/branch-cleanup/08-integration-architecture-audit.EXTRACTED.md` |

## Architectural concept reports

### `feature/core-execution-spi`

**Not in `main`.** Introduces `org.webharvest.runtime.execution` types:

- **WorkPlan&lt;P&gt;** — immutable finite plan of uniquely identified partitions
- **WorkPartition&lt;P&gt;** — partition id + adapter-owned payload (no deep copy by Core)
- **WorkExecution&lt;R&gt;** — admitted-plan handle; `requestCancellation()` distinct from worker exit; completion via `CompletionStage`
- **PartitionContext** — per-partition execution view/context
- **WorkResult&lt;R&gt;** — terminal outcome carrier
- **WorkExecutionPolicy** — execution policy (parallelism / cancellation / error handling contract surface)
- **WorkExecutionContractTest** — contract tests for the SPI

**Assessment:** Viable candidate for a future Core contract for independent work-unit execution (plan → partitions → parallel/serial policy → cancel → result/error). It is broader than current `ExecutionOwner`/session lifecycle and must not be merged without an explicit architecture decision. Full type extracts: `reports/branch-cleanup/spi-types-summary.md`.

### `runtime/context-identity-propagation`

Adds explicit **ExecutionContextCarrier** with ThreadLocal LIFO stack of **ExecutionIdentity**, plus `capture()`/`ContextToken` for cross-thread install, alongside ExecutionState / ExecutionTrackedSession / TerminationDisposition.

**Comparison to current `main`:**

- `main` already has **`ExecutionOwner`** (`webharvest-core/.../session/ExecutionOwner.java`) and owner-bound resource/deadline/context binding used by `ScraperContext` / resource ledger / service session APIs.
- This branch proposes a **second** thread-bound identity model (ThreadLocal stack + async token).
- **Decision required before any merge:** do not introduce a parallel identity model or additional ThreadLocal execution binding without an architectural choice that either replaces or formally composes with `ExecutionOwner`.

Knowledge extract: `reports/branch-cleanup/ctx-identity-summary.md`.

### `stabilization/comprehensive-cleanup-20261113`

Unique tip content vs main is primarily `reports/stabilization/08-integration-architecture-audit.md` (absent from main). Historical GO/STOP gate for the 2026-11-13 cutover campaign. **Do not merge historical reports into production code.** Extract saved. After owner confirms knowledge retention, branch may move from ARCHIVE to DELETE.

## Local branches (execution scope)

| Branch | Class | Worktree/checkout | Evidence |
|---|---|---|---|
| `stabilization/comprehensive-cleanup-20261113` | ARCHIVE | worktree present at audit (local path omitted) | historical architecture audit; 08 extracted to reports/branch-cleanup/ |
| `2.3.x` | DELETE | — | Fully ancestor of origin/main (ahead=0). Not protected by owner HOLD rule (only 2.2.x). No unique commits. |
| `docs/agent-branch-lifecycle-reuse` | DELETE | CURRENT HEAD | Policy docs tip-identical to main; .cursor/commands/branch-cleanup.md on main is newer/more complete English supersession of branch Polish draft |
| `fix/jacoco-branch-coverage-repair` | DELETE | worktree present at audit (local path omitted) | ancestor_of_main or no unique commits (ahead=0, unique_cherry=0, equiv=0) |
| `implementation/issue-48-visual-palette-contract` | DELETE | worktree present at audit (local path omitted) | ancestor_of_main or no unique commits (ahead=0, unique_cherry=0, equiv=0) |
| `integration/main-cutover-20261113` | DELETE | worktree present at audit (local path omitted) | ancestor_of_main or no unique commits (ahead=0, unique_cherry=0, equiv=0) |
| `maintenance/issue-77-gitleaks-remediation` | DELETE | — | Fix merged via 2f3e6708/87ec535a; test later removed intentionally by 9c94ef81 as documentation-only. No residual unique value. |
| `master` | DELETE | — | ancestor_of_main or no unique commits (ahead=0, unique_cherry=0, equiv=0) |
| `project/public-launch-readiness` | DELETE | — | Issue templates tip-identical; README/CONTRIBUTING/MONOREPO/RELEASE_READINESS on main are newer and richer supersessions |
| `2.2.x` | ARCHIVE | — | release line pending owner decision |
| `ci/bootstrap` | REVIEW | — | tip_status=tip_differs; unique=3; ['.github/workflows/core-ci.yml:ABSENT_MAIN', '.github/workflows/full-build.yml:ABSENT_MAIN', 'webharvest-core/pom.xml:DIFFERS', 'summary identica |
| `implementation/issue-63-ci-event-deduplication` | REVIEW | — | tip_status=tip_differs; unique=1; ['.github/workflows/semantic-core-ci.yml:DIFFERS', 'summary identical=0 differ=1 absent=0 files=1'] |
| `stabilization/ts-validation-25-26-27` | REVIEW | — | unique_cherry=7 files=47 ahead=7 — not proven integrated |

## Highlighted remote DELETE confirmations

These were previously reviewed; rechecked against current `origin/main`:

| Branch | Verdict | Proof |
|---|---|---|
| `security/ide-local-boundary` | DELETE | main has `LoopbackRequestGuardFilter` + integration tests; do not restore `LocalOriginGuardFilter` |
| `test/loopback-request-guard-integration` | DELETE | coverage present via `LoopbackRequestGuardFilterIntegrationTest` on main |
| `build/distribution-specific-cyclonedx-sbom` | DELETE | main has `tools/ci/shaded_distribution_inventory.py`, `shaded_class_origin_audit.py`, `shaded_distribution_sbom.py` |
| `security/jetty-12.1.13-ee9-migration` | DELETE | main ships newer Jetty 12.1.15 notice/integration lineage |
| `maintenance/htmlunit-4.21-migration` | DELETE | HtmlUnit 4.x present on main webbrowser module; do not downgrade |
| `security/xml-parser-xxe-hardening` | DELETE | `StreamingXmlParserSecurityTest` tip-identical; parser features match; main additionally avoids logging config source location |
| `feat/attribute-scope-propagation` | DELETE | `AttributeHolderScope` (+ test) tip-identical to main |
| `docs/data-platform-sink-boundary` | DELETE | ancestor of main |
| `fix/plugin-package-scanner-classpath-discovery-20261117` | DELETE | ancestor of main |
| `fix/redact-plugin-configuration-to-string` | DELETE | changed paths tip-identical |
| `fix/redact-template-content-logs` | DELETE | changed paths tip-identical |
| `fix/redact-config-source-location-logs` | DELETE | cherry-equivalent + tip-identical |
| `fix/redact-script-variable-trace` | DELETE | cherry-equivalent + tip-identical |
| `fix/script-plugin-debug-payload-redaction` | DELETE | cherry-equivalent + tip-identical |
| `fix/file-read-list-interruption-checkpoints` | DELETE | changed paths tip-identical |
| `fix/xquery-interruption-propagation` | DELETE | changed paths tip-identical |
| `fix/cli-parser-redact-invalid-option-debug-value` | DELETE | changed paths tip-identical |
| `security/document-plugin-failure-error-redaction` | DELETE | changed paths tip-identical |
| `fix/redact-event-exception-messages` | DELETE | main supersedes: stronger guidance not to log exception messages; branch tip regresses javadoc examples |
| `fix/runtime-task-completion-publication-order` | DELETE | main supersedes: shutdown completeness also requires timeoutScheduler + resourceAbortExecutor termination |
| `master` | DELETE | fully ancestor of main; no unique commits |

## REVIEW — not proven safe to delete

Large runtime/lifecycle stacks and unported CI/docs remain REVIEW. Examples (not exhaustive; see classification JSON):

| Branch | Scope | Unique cherry | Files | Note |
|---|---|---:|---:|---|
| `fix/exit-owner-xml-integration` | remote-only | 342 | 106 | unique_cherry=342 files=106 ahead=364 — not proven integrated |
| `fix/bounded-resource-ledger-close-v1` | remote-only | 338 | 105 | unique_cherry=338 files=105 ahead=362 — not proven integrated |
| `fix/bounded-runtime-resource-retirement-v1` | remote-only | 237 | 103 | unique_cherry=237 files=103 ahead=261 — not proven integrated |
| `fix/async-resource-abort-dispatch` | remote-only | 230 | 35 | unique_cherry=230 files=35 ahead=239 — not proven integrated |
| `feature/session-resource-drain-await` | remote-only | 216 | 98 | unique_cherry=216 files=98 ahead=226 — not proven integrated |
| `architecture/plugin-registry-xml-configuration-design-2026-11-27` | remote-only | 215 | 20 | unique_cherry=215 files=20 ahead=217 — not proven integrated |
| `feature/session-resource-drain-await-v3` | remote-only | 213 | 101 | unique_cherry=213 files=101 ahead=233 — not proven integrated |
| `fix/bounded-shutdown-resource-ledger-v2` | remote-only | 210 | 35 | unique_cherry=210 files=35 ahead=219 — not proven integrated |
| `fix/atomic-unresponsive-disposition` | remote-only | 209 | 94 | unique_cherry=209 files=94 ahead=217 — not proven integrated |
| `fix/partial-resource-drain-diagnostics-v2` | remote-only | 209 | 97 | unique_cherry=209 files=97 ahead=224 — not proven integrated |
| `feature/session-resource-drain-await-v2` | remote-only | 206 | 98 | unique_cherry=206 files=98 ahead=218 — not proven integrated |
| `fix/partial-resource-drain-diagnostics` | remote-only | 206 | 95 | unique_cherry=206 files=95 ahead=215 — not proven integrated |
| `maintenance/status-holder-monitor-safety` | remote-only | 204 | 93 | unique_cherry=204 files=93 ahead=211 — not proven integrated |
| `fix/admission-lock-lifecycle` | remote-only | 186 | 37 | unique_cherry=186 files=37 ahead=195 — not proven integrated |
| `fix/bounded-shutdown-on-resource-ledger` | remote-only | 182 | 35 | unique_cherry=182 files=35 ahead=191 — not proven integrated |
| `runtime/jdbc-resource-leases` | remote-only | 181 | 42 | unique_cherry=181 files=42 ahead=190 — not proven integrated |
| `runtime/execution-resource-context` | remote-only | 179 | 35 | unique_cherry=179 files=35 ahead=188 — not proven integrated |
| `fix/worker-initiated-shutdown` | remote-only | 176 | 35 | unique_cherry=176 files=35 ahead=185 — not proven integrated |
| `fix/status-holder-monitor-lifecycle` | remote-only | 152 | 89 | unique_cherry=152 files=89 ahead=155 — not proven integrated |
| `maintenance/file-write-safety` | remote-only | 151 | 90 | unique_cherry=151 files=90 ahead=154 — not proven integrated |
| `runtime/shared-bus-harvester-routing` | remote-only | 151 | 27 | unique_cherry=151 files=27 ahead=158 — not proven integrated |
| `maintenance/abort-fanout-runtime-failure` | remote-only | 150 | 89 | unique_cherry=150 files=89 ahead=153 — not proven integrated |
| `fix/runtime-close-reentrancy` | remote-only | 148 | 89 | unique_cherry=148 files=89 ahead=151 — not proven integrated |
| `maintenance/runtime-lifecycle-integration` | remote-only | 144 | 89 | unique_cherry=144 files=89 ahead=147 — not proven integrated |
| `runtime/execution-owner-context-binding` | remote-only | 144 | 30 | unique_cherry=144 files=30 ahead=153 — not proven integrated |
| `runtime/execution-scoped-scraper-subscriber` | remote-only | 138 | 27 | unique_cherry=138 files=27 ahead=146 — not proven integrated |
| `runtime/service-shared-eventbus` | remote-only | 126 | 21 | unique_cherry=126 files=21 ahead=132 — not proven integrated |
| `runtime/eventbus-injector-local-binding` | remote-only | 120 | 21 | unique_cherry=120 files=21 ahead=125 — not proven integrated |
| `runtime/scraping-aware-listener-registration` | remote-only | 117 | 18 | unique_cherry=117 files=18 ahead=121 — not proven integrated |
| `runtime/scraping-scope-failure-safe` | remote-only | 113 | 17 | unique_cherry=113 files=17 ahead=116 — not proven integrated |
| `docs/plugin-platform-discovery-audit` | remote-only | 112 | 3 | unique_cherry=112 files=3 ahead=112 — not proven integrated |
| `runtime/resource-ledger-foundation` | remote-only | 111 | 15 | unique_cherry=111 files=15 ahead=112 — not proven integrated |
| `runtime/scraping-scope-failure-safe-rebased-final` | remote-only | 111 | 17 | unique_cherry=111 files=17 ahead=113 — not proven integrated |
| `runtime/scraping-scope-failure-safe-rebased` | remote-only | 107 | 17 | unique_cherry=107 files=17 ahead=109 — not proven integrated |
| `fix/jdbc-statement-cancellation` | remote-only | 92 | 41 | unique_cherry=92 files=41 ahead=93 — not proven integrated |
| `fix/jdbc-statement-operation-cancellation` | remote-only | 86 | 38 | unique_cherry=86 files=38 ahead=87 — not proven integrated |
| `fix/ftp-execution-resource-lifecycle` | remote-only | 82 | 47 | unique_cherry=82 files=47 ahead=83 — not proven integrated |
| `fix/scraper-context-thread-confinement` | remote-only | 74 | 67 | unique_cherry=74 files=67 ahead=75 — not proven integrated |
| `ci/browser-lifecycle-reactor-check` | remote-only | 73 | 31 | unique_cherry=73 files=31 ahead=74 — not proven integrated |
| `docs/autonomous-dynamic-plugin-platform` | remote-only | 67 | 4 | unique_cherry=67 files=4 ahead=67 — not proven integrated |
| `fix/scraping-interceptor-injector-ownership` | remote-only | 67 | 28 | unique_cherry=67 files=28 ahead=68 — not proven integrated |
| `runtime/session-execution-quiescence` | remote-only | 55 | 11 | unique_cherry=55 files=11 ahead=56 — not proven integrated |
| `runtime/session-termination-disposition-verify7` | remote-only | 54 | 11 | unique_cherry=54 files=11 ahead=55 — not proven integrated |
| `runtime/async-resource-abort-dispatch-main` | remote-only | 52 | 24 | unique_cherry=52 files=24 ahead=55 — not proven integrated |
| `runtime/session-termination-disposition-verify6` | remote-only | 49 | 11 | unique_cherry=49 files=11 ahead=50 — not proven integrated |
| `runtime/admission-event-ordering-main` | remote-only | 43 | 23 | unique_cherry=43 files=23 ahead=46 — not proven integrated |
| `runtime/session-completion-callbacks-main` | remote-only | 39 | 22 | unique_cherry=39 files=22 ahead=42 — not proven integrated |
| `runtime/execution-resource-context-main` | remote-only | 37 | 22 | unique_cherry=37 files=22 ahead=40 — not proven integrated |
| `runtime/session-execution-quiescence-verify5` | remote-only | 36 | 10 | unique_cherry=36 files=10 ahead=37 — not proven integrated |
| `build/shaded-class-origin-audit` | remote-only | 34 | 5 | unique_cherry=34 files=5 ahead=34 — not proven integrated |
| `runtime/session-execution-quiescence-verify4` | remote-only | 31 | 10 | unique_cherry=31 files=10 ahead=32 — not proven integrated |
| `runtime/execution-owner-context-binding-main` | remote-only | 27 | 17 | unique_cherry=27 files=17 ahead=31 — not proven integrated |
| `runtime/session-execution-quiescence-verify3` | remote-only | 26 | 10 | unique_cherry=26 files=10 ahead=27 — not proven integrated |
| `fix/harvester-event-generation` | remote-only | 25 | 14 | unique_cherry=25 files=14 ahead=25 — not proven integrated |
| `runtime/execution-scoped-scraper-subscriber-main` | remote-only | 23 | 14 | unique_cherry=23 files=14 ahead=26 — not proven integrated |
| `docs/refresh-remaining-guides-20261117` | remote-only | 21 | 12 | unique_cherry=21 files=12 ahead=21 — not proven integrated |
| `runtime/shared-bus-harvester-routing-main` | remote-only | 21 | 13 | unique_cherry=21 files=13 ahead=24 — not proven integrated |
| `runtime/session-execution-quiescence-verify2` | remote-only | 19 | 8 | tip_status=tip_differs; unique=19; ['webharvest-core/src/main/java/org/webharvest/runtime/service/We |
| `fix/service-context-thread-confinement` | remote-only | 17 | 5 | tip_status=tip_differs; unique=17; ['webharvest-core/src/main/java/org/webharvest/runtime/service/We |
| `runtime/session-execution-quiescence-verify` | remote-only | 17 | 8 | tip_status=tip_differs; unique=17; ['webharvest-core/src/main/java/org/webharvest/runtime/service/We |
| … | … | … | … | 37 more in `classification.json` |

Special REVIEW attention:

- `runtime/jdbc-resource-leases`, `runtime/session-execution-quiescence`, `runtime/session-termination-disposition-verify7`, `runtime/scraping-scope-failure-safe-rebased-final`, `runtime/eventbus-injector-local-binding`, `maintenance/file-write-safety`, deadline feat/* stacks, resource-ledger stacks: large unique cherry counts; may overlap main functionally but **not tip-proven** — leave until dedicated equivalence audit.
- Local `ci/bootstrap`, `implementation/issue-63-ci-event-deduplication`, `stabilization/ts-validation-25-26-27`: unique CI/TS workflows or docs absent or differing on main.

## Unmerged / preserve-worthy unique content

| Branch | Class | Unique commits (sample) |
|---|---|---|
| `architecture/plugin-registry-generation-design` | REVIEW | b35c72e4ec716a44ef2022e4062bbe691395fe77 docs: define immutable plugin registry generation architecture, a89f80a95d685ac8394e98166370e2ce2f01f805 docs: align registry generation proposal with plugin SPI gates, b24fef4a483094b4c72d9376ada74b792751555b docs: capture plugin bootstrap and package scanner call paths |
| `architecture/plugin-registry-xml-configuration-design-2026-11-27` | REVIEW | cd647ae96d3f9931e191b773afcdf4e31c0cd577 docs: define runtime plugin and XML registry generation, c8ec6ced470369ca989de64ee5f9716162f8f4f8 docs: define layered configuration and secret provider model, 4f2214981e103c32478f4ef029aa2f0d23a54516 docs: index registry and configuration architecture proposals |
| `audit/shaded-runtime-package-inventory` | REVIEW | ba2ce6b47fa31b9e53768038aa2b810083829f3e ci: inventory shaded runtime package contents, c621a44a29ca650a31cd5e0fdd31300dc7427196 ci: run package inventory on workflow changes, e6a46c3d55d9e898080b27bcf71ec188cc0464bd ci: correct package inventory metadata matcher |
| `build/shaded-class-origin-audit` | REVIEW | 5e73437ee1291a0739ffe6f2efd228f345c673f6 ci: add shaded class origin audit, 03c82068606b388fa92d5140a7af8a5dbbcf62ce test: cover shaded class origin evidence categories, f75121d2e5d570332b4f30e709e9fd3d009e9c12 ci: keep relocated Jetty as an explicit origin special case |
| `ci/bootstrap` | REVIEW | 641fc6059ff422d67eda6f23ceed5160a365413d ci: add Core test workflow, 06bb182ceff9de9c450349595d141b6e0a4371e1 ci: add manual full build workflow, 5b2bb0b4810a5fd32d7b7aed438c1029b408b65f ci: split Core Surefire unit tests from Failsafe integration tests |
| `ci/browser-lifecycle-reactor-check` | REVIEW | 125d1867050834d7fcfd8e5d14561c8e2587435c Port thread-safe scraping-aware listener snapshots, 36de8f9dd86132f5cb3a0ea563b058a4ce395b8a Add thread-safe ScrapingAware listener snapshot tests, 96dbf13d29a23f5c0f06793661f3d951f54bf1a8 Port injector-scoped EventBus binding |
| `docs/autonomous-dynamic-plugin-platform` | REVIEW | f610b07f6b31e2e14e09ee0c167d97e2b2d6a052 docs: define autonomous dynamic plugin platform release contract, 2fe91042d840c1dd4a1022ed3b7ba528f0f29d71 docs: clarify in-process plugin trust boundary, d6b5b579794129a361682436dbd372bdf0a1fd1c docs: specify managed artifact reconciliation and loader lifecycle |
| `docs/cli-headless-deployment-decision` | REVIEW | e4953c1c1aa1c9f01e599fd55f21ed8b192f11e4 docs: clarify Core-first runtime and CLI role, 548682db697e04a773570945c0de3b610b320b8e docs: document CLI process boundary, 0a27e3dc49725b276045e20ef5a3eba0a91bc0ea docs: add Core-first deployment direction |
| `docs/configuration-parameters-secrets-current-main` | REVIEW | 69c0e919b7d2d8324920023f2f26d7164e81d460 docs(config): add parameter and secret resolution model, 5baca0c074139a7c8fed255dfb8f563b6bcda7e3 docs: link configuration and secret model |
| `docs/configuration-parameters-secrets-main-refresh` | REVIEW | 63e5c82419145f13a7bf009dc08e01391400dc93 docs(config): add parameter and secret resolution model, c467834e576137fd34210e9d849f05c61ae1b08e docs: link configuration and secret model |
| `docs/core-plugin-runtime-evidence-matrix-20261117` | REVIEW | cf35646ff74f0f75a2c0dece804213bb7b07d0bf docs: add explicit 44-mapping runtime evidence matrix |
| `docs/plugin-platform-discovery-audit` | REVIEW | 62db01d5bce3d76b54151427719144fbe44414cb docs: record plugin platform release-gate audit, 1385255075bad85e09552c80445399c9200cb6b2 docs: clarify autonomous plugin lifecycle release gate, 68c0d06fd3ea192b38242cf4637ea441f06b5413 docs: record optional plugin policy and lifecycle audit |
| `docs/plugin-registry-current-main-lifecycle-delta` | REVIEW | 72927df4f462e4a7c3bb1ddcc11fe77f8fd8d693 docs(architecture): reconcile current runtime lifecycle guarantees |
| `docs/plugin-registry-current-main-lifecycle-delta-2` | REVIEW | 167a43a539aadce2d47389e62dd11771f03fd665 docs(architecture): reconcile current registry lifecycle guarantees |
| `docs/plugin-registry-current-main-lifecycle-delta-3` | REVIEW | 772d1c10358d180dca69206cd868b5016d07c13b docs(architecture): reconcile current registry lifecycle guarantees |
| `docs/plugin-registry-xml-current-main` | REVIEW | 9b4556d4e978cd4fad958fb294fb7d5e90c1b835 docs(architecture): add plugin registry generation design, f26028c8f226163e4191f1887226ebbbeebcf6eb docs(xml): add historical dialect compatibility audit, 14e44a4501b99a4b0774ecea889541b5fcec82f7 docs(plugins): refresh source-backed plugin inventory |
| `docs/refresh-release-readiness-2026-11-22` | REVIEW | 9d1e430f91f9f341708f9127e9f24d637eee64db docs: refresh release readiness with exact distribution evidence, 99c88267ccca17a7c7f0d5251d3e25c7906bbba5 docs: record verified Jetty notice preservation evidence, 75f89da6a87e226302f9541867bf3a2b7f021830 docs: refresh release readiness with combined distribution evidence |
| `docs/refresh-remaining-guides-20261117` | REVIEW | c16fe39f997ebe295db9dc2047361a4234cb1a30 docs: archive legacy plugin documentation generator guide, a65635fac7b87c51fe214570d99ceaa0b93b9c6e docs: archive unverified pause resume guide, cc9af544428d83dfefd120f35b07f36e94001c3b docs: label archived component library as historical |
| `docs/release-readiness-2026-11-23` | REVIEW | c4cc86c866abdf9890d6833fddd99e449fe1dd4c docs: record exact shaded distribution release checkpoint, 8850e65973a620aab602b9d01ecac9154404d2fd docs: add proposed 2.3.1 publication matrix |
| `docs/semantic-stream-runtime-audits-current-main` | REVIEW | d4f9b4fd1f43794e146d691d1321669bd730efd3 docs(architecture): add semantic and stream contract audit, c1cecd25a27c0ff021eaf487a55aadf2458f9b88 docs(architecture): add semantic and stream contract audit, d96fd553d646d1b52afc849a2d7d4003183db938 docs(architecture): add semantic and stream contract audit |
| `docs/semantic-stream-runtime-audits-current-main-2` | REVIEW | 9f9b46049a60145bc24a4f4e11510b4e0510c8b7 docs: link semantic and runtime audit documents, 6f234c2d96c189b5cf06e752cb614acfc0642e57 docs: add semantic and runtime audit, c8c75737c600a2dfab13216de6bc41a4df8889cd docs: add semantic and runtime audit |
| `docs/semantic-stream-runtime-audits-main-refresh` | REVIEW | 2a27e0b24495e423a979e3c7b1bae113159645bb docs(architecture): add reconciled semantic and runtime audits, 188ac82e49778211ce43375a49f78e604fb42499 docs(architecture): add reconciled semantic and runtime audits, 2836d3f9304122f0e29fe907e61e7ef020738fcc docs(architecture): add reconciled semantic and runtime audits |
| `docs/semantic-stream-runtime-audits-mainline` | REVIEW | 9f59af10309c7dae57add97bbb52752d7c48f922 docs: link semantic and runtime audit documents, a443464e540406f5a11183e8cdd2a97186b599f0 docs(runtime): reconcile multi-runtime lifecycle findings, 367810e6a465dfd6216661652180c30470959b09 docs: add semantic and runtime audit |
| `feat/http-execution-deadline-cap` | REVIEW | fddaa04d580ce80e558bcd4f63fda60866849a6c feat(core): add owner-bound monotonic execution deadline, dfa609308fccb9f4fe7df63c794ea931002d7bbd feat(core): expose execution deadline through plugin context, 62c932e6020c3583216603699de6029bcad4a70d feat(core): bind immutable deadline to scraper context |
| `feat/owner-bound-execution-deadline` | REVIEW | fddaa04d580ce80e558bcd4f63fda60866849a6c feat(core): add owner-bound monotonic execution deadline, dfa609308fccb9f4fe7df63c794ea931002d7bbd feat(core): expose execution deadline through plugin context, 62c932e6020c3583216603699de6029bcad4a70d feat(core): bind immutable deadline to scraper context |
| `feature/core-execution-spi` | KEEP | 238cdbb3ff9b19f0d918a1f4dfaba087ecec6aab feat(runtime): define observed session execution states, 209862261c44b26023160c764b8a2fc5c60f3471 feat(runtime): expose separate worker quiescence view, 11f022d4cd151c31259172a2a52623934eb0cf66 feat(runtime): track session worker quiescence |
| `feature/session-resource-drain-await` | REVIEW | 125d1867050834d7fcfd8e5d14561c8e2587435c Port thread-safe scraping-aware listener snapshots, 36de8f9dd86132f5cb3a0ea563b058a4ce395b8a Add thread-safe ScrapingAware listener snapshot tests, 96dbf13d29a23f5c0f06793661f3d951f54bf1a8 Port injector-scoped EventBus binding |
| `feature/session-resource-drain-await-v2` | REVIEW | 125d1867050834d7fcfd8e5d14561c8e2587435c Port thread-safe scraping-aware listener snapshots, 36de8f9dd86132f5cb3a0ea563b058a4ce395b8a Add thread-safe ScrapingAware listener snapshot tests, 96dbf13d29a23f5c0f06793661f3d951f54bf1a8 Port injector-scoped EventBus binding |
| `feature/session-resource-drain-await-v3` | REVIEW | 125d1867050834d7fcfd8e5d14561c8e2587435c Port thread-safe scraping-aware listener snapshots, 36de8f9dd86132f5cb3a0ea563b058a4ce395b8a Add thread-safe ScrapingAware listener snapshot tests, 96dbf13d29a23f5c0f06793661f3d951f54bf1a8 Port injector-scoped EventBus binding |
| `fix/admission-lock-lifecycle` | REVIEW | 238cdbb3ff9b19f0d918a1f4dfaba087ecec6aab feat(runtime): define observed session execution states, 209862261c44b26023160c764b8a2fc5c60f3471 feat(runtime): expose separate worker quiescence view, 11f022d4cd151c31259172a2a52623934eb0cf66 feat(runtime): track session worker quiescence |
| `fix/async-resource-abort-dispatch` | REVIEW | 238cdbb3ff9b19f0d918a1f4dfaba087ecec6aab feat(runtime): define observed session execution states, 209862261c44b26023160c764b8a2fc5c60f3471 feat(runtime): expose separate worker quiescence view, 11f022d4cd151c31259172a2a52623934eb0cf66 feat(runtime): track session worker quiescence |
| `fix/atomic-unresponsive-disposition` | REVIEW | 125d1867050834d7fcfd8e5d14561c8e2587435c Port thread-safe scraping-aware listener snapshots, 36de8f9dd86132f5cb3a0ea563b058a4ce395b8a Add thread-safe ScrapingAware listener snapshot tests, 96dbf13d29a23f5c0f06793661f3d951f54bf1a8 Port injector-scoped EventBus binding |
| `fix/bounded-resource-ledger-close-v1` | REVIEW | 125d1867050834d7fcfd8e5d14561c8e2587435c Port thread-safe scraping-aware listener snapshots, 36de8f9dd86132f5cb3a0ea563b058a4ce395b8a Add thread-safe ScrapingAware listener snapshot tests, 96dbf13d29a23f5c0f06793661f3d951f54bf1a8 Port injector-scoped EventBus binding |
| `fix/bounded-runtime-resource-retirement-v1` | REVIEW | 125d1867050834d7fcfd8e5d14561c8e2587435c Port thread-safe scraping-aware listener snapshots, 36de8f9dd86132f5cb3a0ea563b058a4ce395b8a Add thread-safe ScrapingAware listener snapshot tests, 96dbf13d29a23f5c0f06793661f3d951f54bf1a8 Port injector-scoped EventBus binding |
| `fix/bounded-shutdown-on-resource-ledger` | REVIEW | 238cdbb3ff9b19f0d918a1f4dfaba087ecec6aab feat(runtime): define observed session execution states, 209862261c44b26023160c764b8a2fc5c60f3471 feat(runtime): expose separate worker quiescence view, 11f022d4cd151c31259172a2a52623934eb0cf66 feat(runtime): track session worker quiescence |
| `fix/bounded-shutdown-resource-ledger-v2` | REVIEW | 238cdbb3ff9b19f0d918a1f4dfaba087ecec6aab feat(runtime): define observed session execution states, 209862261c44b26023160c764b8a2fc5c60f3471 feat(runtime): expose separate worker quiescence view, 11f022d4cd151c31259172a2a52623934eb0cf66 feat(runtime): track session worker quiescence |
| `fix/exit-owner-xml-integration` | REVIEW | 125d1867050834d7fcfd8e5d14561c8e2587435c Port thread-safe scraping-aware listener snapshots, 36de8f9dd86132f5cb3a0ea563b058a4ce395b8a Add thread-safe ScrapingAware listener snapshot tests, 96dbf13d29a23f5c0f06793661f3d951f54bf1a8 Port injector-scoped EventBus binding |
| `fix/ftp-execution-resource-lifecycle` | REVIEW | 125d1867050834d7fcfd8e5d14561c8e2587435c Port thread-safe scraping-aware listener snapshots, 36de8f9dd86132f5cb3a0ea563b058a4ce395b8a Add thread-safe ScrapingAware listener snapshot tests, 96dbf13d29a23f5c0f06793661f3d951f54bf1a8 Port injector-scoped EventBus binding |
| `fix/harvester-event-generation` | REVIEW | 6670b8a5b74109149d6e6c92531676b8c78355c2 feat(events): add execution generation contract to Harvester, 31a50688a3750a7048136c5428353f7c812996d3 feat(runtime): assign non-overlapping Harvester execution generations, c357ef58304e7ea8a51858caae09a18d4a7223ac feat(events): bracket intercepted runs with execution generations |
| `fix/jdbc-statement-cancellation` | REVIEW | 125d1867050834d7fcfd8e5d14561c8e2587435c Port thread-safe scraping-aware listener snapshots, 36de8f9dd86132f5cb3a0ea563b058a4ce395b8a Add thread-safe ScrapingAware listener snapshot tests, 96dbf13d29a23f5c0f06793661f3d951f54bf1a8 Port injector-scoped EventBus binding |
| `fix/jdbc-statement-operation-cancellation` | REVIEW | 125d1867050834d7fcfd8e5d14561c8e2587435c Port thread-safe scraping-aware listener snapshots, 36de8f9dd86132f5cb3a0ea563b058a4ce395b8a Add thread-safe ScrapingAware listener snapshot tests, 96dbf13d29a23f5c0f06793661f3d951f54bf1a8 Port injector-scoped EventBus binding |
| `fix/partial-resource-drain-diagnostics` | REVIEW | 125d1867050834d7fcfd8e5d14561c8e2587435c Port thread-safe scraping-aware listener snapshots, 36de8f9dd86132f5cb3a0ea563b058a4ce395b8a Add thread-safe ScrapingAware listener snapshot tests, 96dbf13d29a23f5c0f06793661f3d951f54bf1a8 Port injector-scoped EventBus binding |
| `fix/partial-resource-drain-diagnostics-v2` | REVIEW | 125d1867050834d7fcfd8e5d14561c8e2587435c Port thread-safe scraping-aware listener snapshots, 36de8f9dd86132f5cb3a0ea563b058a4ce395b8a Add thread-safe ScrapingAware listener snapshot tests, 96dbf13d29a23f5c0f06793661f3d951f54bf1a8 Port injector-scoped EventBus binding |
| `fix/runtime-close-reentrancy` | REVIEW | 125d1867050834d7fcfd8e5d14561c8e2587435c Port thread-safe scraping-aware listener snapshots, 36de8f9dd86132f5cb3a0ea563b058a4ce395b8a Add thread-safe ScrapingAware listener snapshot tests, 96dbf13d29a23f5c0f06793661f3d951f54bf1a8 Port injector-scoped EventBus binding |
| `fix/scraper-context-thread-confinement` | REVIEW | 125d1867050834d7fcfd8e5d14561c8e2587435c Port thread-safe scraping-aware listener snapshots, 36de8f9dd86132f5cb3a0ea563b058a4ce395b8a Add thread-safe ScrapingAware listener snapshot tests, 96dbf13d29a23f5c0f06793661f3d951f54bf1a8 Port injector-scoped EventBus binding |
| `fix/scraping-interceptor-injector-ownership` | REVIEW | 125d1867050834d7fcfd8e5d14561c8e2587435c Port thread-safe scraping-aware listener snapshots, 36de8f9dd86132f5cb3a0ea563b058a4ce395b8a Add thread-safe ScrapingAware listener snapshot tests, 96dbf13d29a23f5c0f06793661f3d951f54bf1a8 Port injector-scoped EventBus binding |
| `fix/service-context-thread-confinement` | REVIEW | cd22f188d1214114b63c112d714e9c90f290f80b feat(runtime): add explicit ScraperContext thread confinement, caa31de3eaad70733d338abcc4f796994dd58878 fix(runtime): confine service execution context before publication, cd58fc04c6547843a1ffb154397b56e3ebab57a1 test(runtime): verify ScraperContext thread confinement |
| `fix/status-holder-monitor-lifecycle` | REVIEW | 125d1867050834d7fcfd8e5d14561c8e2587435c Port thread-safe scraping-aware listener snapshots, 36de8f9dd86132f5cb3a0ea563b058a4ce395b8a Add thread-safe ScrapingAware listener snapshot tests, 96dbf13d29a23f5c0f06793661f3d951f54bf1a8 Port injector-scoped EventBus binding |
| `fix/worker-initiated-shutdown` | REVIEW | 238cdbb3ff9b19f0d918a1f4dfaba087ecec6aab feat(runtime): define observed session execution states, 209862261c44b26023160c764b8a2fc5c60f3471 feat(runtime): expose separate worker quiescence view, 11f022d4cd151c31259172a2a52623934eb0cf66 feat(runtime): track session worker quiescence |
| `implementation/issue-63-ci-event-deduplication` | REVIEW | 35f60948ec3dc048cc1533bccb4cc5cc92983dd2 ci: avoid duplicate implementation push and PR runs |
| `maintenance/abort-fanout-runtime-failure` | REVIEW | 125d1867050834d7fcfd8e5d14561c8e2587435c Port thread-safe scraping-aware listener snapshots, 36de8f9dd86132f5cb3a0ea563b058a4ce395b8a Add thread-safe ScrapingAware listener snapshot tests, 96dbf13d29a23f5c0f06793661f3d951f54bf1a8 Port injector-scoped EventBus binding |
| `maintenance/file-write-safety` | REVIEW | 125d1867050834d7fcfd8e5d14561c8e2587435c Port thread-safe scraping-aware listener snapshots, 36de8f9dd86132f5cb3a0ea563b058a4ce395b8a Add thread-safe ScrapingAware listener snapshot tests, 96dbf13d29a23f5c0f06793661f3d951f54bf1a8 Port injector-scoped EventBus binding |
| `maintenance/file-write-safety-mainline` | REVIEW | 68f51bc02baaaf81f72c7202941b37a41b83df2c Rebase atomic file-write safety on main, e57da254d46daedebb648819da824ab7d14098b3 Add atomic file-write safety regression tests on mainline |
| `maintenance/runtime-lifecycle-integration` | REVIEW | 125d1867050834d7fcfd8e5d14561c8e2587435c Port thread-safe scraping-aware listener snapshots, 36de8f9dd86132f5cb3a0ea563b058a4ce395b8a Add thread-safe ScrapingAware listener snapshot tests, 96dbf13d29a23f5c0f06793661f3d951f54bf1a8 Port injector-scoped EventBus binding |
| `maintenance/status-holder-monitor-safety` | REVIEW | 125d1867050834d7fcfd8e5d14561c8e2587435c Port thread-safe scraping-aware listener snapshots, 36de8f9dd86132f5cb3a0ea563b058a4ce395b8a Add thread-safe ScrapingAware listener snapshot tests, 96dbf13d29a23f5c0f06793661f3d951f54bf1a8 Port injector-scoped EventBus binding |
| `runtime/admission-event-ordering-main` | REVIEW | 125d1867050834d7fcfd8e5d14561c8e2587435c Port thread-safe scraping-aware listener snapshots, 36de8f9dd86132f5cb3a0ea563b058a4ce395b8a Add thread-safe ScrapingAware listener snapshot tests, 96dbf13d29a23f5c0f06793661f3d951f54bf1a8 Port injector-scoped EventBus binding |
| `runtime/async-resource-abort-dispatch-main` | REVIEW | 125d1867050834d7fcfd8e5d14561c8e2587435c Port thread-safe scraping-aware listener snapshots, 36de8f9dd86132f5cb3a0ea563b058a4ce395b8a Add thread-safe ScrapingAware listener snapshot tests, 96dbf13d29a23f5c0f06793661f3d951f54bf1a8 Port injector-scoped EventBus binding |
| `runtime/context-identity-propagation` | KEEP | 238cdbb3ff9b19f0d918a1f4dfaba087ecec6aab feat(runtime): define observed session execution states, 209862261c44b26023160c764b8a2fc5c60f3471 feat(runtime): expose separate worker quiescence view, 11f022d4cd151c31259172a2a52623934eb0cf66 feat(runtime): track session worker quiescence |
| `runtime/eventbus-injector-local-binding` | REVIEW | 238cdbb3ff9b19f0d918a1f4dfaba087ecec6aab feat(runtime): define observed session execution states, 209862261c44b26023160c764b8a2fc5c60f3471 feat(runtime): expose separate worker quiescence view, 11f022d4cd151c31259172a2a52623934eb0cf66 feat(runtime): track session worker quiescence |
| `runtime/eventbus-injector-local-binding-main` | REVIEW | 125d1867050834d7fcfd8e5d14561c8e2587435c Port thread-safe scraping-aware listener snapshots, 36de8f9dd86132f5cb3a0ea563b058a4ce395b8a Add thread-safe ScrapingAware listener snapshot tests, 96dbf13d29a23f5c0f06793661f3d951f54bf1a8 Port injector-scoped EventBus binding |
| `runtime/execution-owner-context-binding` | REVIEW | 238cdbb3ff9b19f0d918a1f4dfaba087ecec6aab feat(runtime): define observed session execution states, 209862261c44b26023160c764b8a2fc5c60f3471 feat(runtime): expose separate worker quiescence view, 11f022d4cd151c31259172a2a52623934eb0cf66 feat(runtime): track session worker quiescence |
| `runtime/execution-owner-context-binding-main` | REVIEW | 125d1867050834d7fcfd8e5d14561c8e2587435c Port thread-safe scraping-aware listener snapshots, 36de8f9dd86132f5cb3a0ea563b058a4ce395b8a Add thread-safe ScrapingAware listener snapshot tests, 96dbf13d29a23f5c0f06793661f3d951f54bf1a8 Port injector-scoped EventBus binding |
| `runtime/execution-resource-context` | REVIEW | 238cdbb3ff9b19f0d918a1f4dfaba087ecec6aab feat(runtime): define observed session execution states, 209862261c44b26023160c764b8a2fc5c60f3471 feat(runtime): expose separate worker quiescence view, 11f022d4cd151c31259172a2a52623934eb0cf66 feat(runtime): track session worker quiescence |
| `runtime/execution-resource-context-main` | REVIEW | 125d1867050834d7fcfd8e5d14561c8e2587435c Port thread-safe scraping-aware listener snapshots, 36de8f9dd86132f5cb3a0ea563b058a4ce395b8a Add thread-safe ScrapingAware listener snapshot tests, 96dbf13d29a23f5c0f06793661f3d951f54bf1a8 Port injector-scoped EventBus binding |
| `runtime/execution-scoped-scraper-subscriber` | REVIEW | 238cdbb3ff9b19f0d918a1f4dfaba087ecec6aab feat(runtime): define observed session execution states, 209862261c44b26023160c764b8a2fc5c60f3471 feat(runtime): expose separate worker quiescence view, 11f022d4cd151c31259172a2a52623934eb0cf66 feat(runtime): track session worker quiescence |
| `runtime/execution-scoped-scraper-subscriber-main` | REVIEW | 125d1867050834d7fcfd8e5d14561c8e2587435c Port thread-safe scraping-aware listener snapshots, 36de8f9dd86132f5cb3a0ea563b058a4ce395b8a Add thread-safe ScrapingAware listener snapshot tests, 96dbf13d29a23f5c0f06793661f3d951f54bf1a8 Port injector-scoped EventBus binding |
| `runtime/jdbc-resource-leases` | REVIEW | 238cdbb3ff9b19f0d918a1f4dfaba087ecec6aab feat(runtime): define observed session execution states, 209862261c44b26023160c764b8a2fc5c60f3471 feat(runtime): expose separate worker quiescence view, 11f022d4cd151c31259172a2a52623934eb0cf66 feat(runtime): track session worker quiescence |
| `runtime/resource-ledger-foundation` | REVIEW | 238cdbb3ff9b19f0d918a1f4dfaba087ecec6aab feat(runtime): define observed session execution states, 209862261c44b26023160c764b8a2fc5c60f3471 feat(runtime): expose separate worker quiescence view, 11f022d4cd151c31259172a2a52623934eb0cf66 feat(runtime): track session worker quiescence |
| `runtime/scraping-aware-listener-registration` | REVIEW | 238cdbb3ff9b19f0d918a1f4dfaba087ecec6aab feat(runtime): define observed session execution states, 209862261c44b26023160c764b8a2fc5c60f3471 feat(runtime): expose separate worker quiescence view, 11f022d4cd151c31259172a2a52623934eb0cf66 feat(runtime): track session worker quiescence |
| `runtime/scraping-aware-listener-snapshot-main` | REVIEW | 125d1867050834d7fcfd8e5d14561c8e2587435c Port thread-safe scraping-aware listener snapshots, 36de8f9dd86132f5cb3a0ea563b058a4ce395b8a Add thread-safe ScrapingAware listener snapshot tests, 4dd7015a267a6633685932ae3768ec48b01a5114 Continue listener teardown after fatal callback failures |
| `runtime/scraping-aware-snapshot-main-validated` | REVIEW | 8b68295e9b64788da2aeac3d867f0cc819e5fd69 Port paired ScrapingAware listener snapshots onto current main, ad47dbd59cf0eff9b5ae4147abf9a7625c1beaad Add deterministic ScrapingAware snapshot lifecycle tests |
| `runtime/scraping-scope-failure-safe` | REVIEW | 238cdbb3ff9b19f0d918a1f4dfaba087ecec6aab feat(runtime): define observed session execution states, 209862261c44b26023160c764b8a2fc5c60f3471 feat(runtime): expose separate worker quiescence view, 11f022d4cd151c31259172a2a52623934eb0cf66 feat(runtime): track session worker quiescence |
| `runtime/scraping-scope-failure-safe-rebased` | REVIEW | 238cdbb3ff9b19f0d918a1f4dfaba087ecec6aab feat(runtime): define observed session execution states, 209862261c44b26023160c764b8a2fc5c60f3471 feat(runtime): expose separate worker quiescence view, 11f022d4cd151c31259172a2a52623934eb0cf66 feat(runtime): track session worker quiescence |
| `runtime/scraping-scope-failure-safe-rebased-final` | REVIEW | 238cdbb3ff9b19f0d918a1f4dfaba087ecec6aab feat(runtime): define observed session execution states, 209862261c44b26023160c764b8a2fc5c60f3471 feat(runtime): expose separate worker quiescence view, 11f022d4cd151c31259172a2a52623934eb0cf66 feat(runtime): track session worker quiescence |
| `runtime/service-shared-eventbus` | REVIEW | 238cdbb3ff9b19f0d918a1f4dfaba087ecec6aab feat(runtime): define observed session execution states, 209862261c44b26023160c764b8a2fc5c60f3471 feat(runtime): expose separate worker quiescence view, 11f022d4cd151c31259172a2a52623934eb0cf66 feat(runtime): track session worker quiescence |
| `runtime/service-shared-eventbus-main` | REVIEW | 125d1867050834d7fcfd8e5d14561c8e2587435c Port thread-safe scraping-aware listener snapshots, 36de8f9dd86132f5cb3a0ea563b058a4ce395b8a Add thread-safe ScrapingAware listener snapshot tests, 96dbf13d29a23f5c0f06793661f3d951f54bf1a8 Port injector-scoped EventBus binding |
| `runtime/session-completion-callbacks-main` | REVIEW | 125d1867050834d7fcfd8e5d14561c8e2587435c Port thread-safe scraping-aware listener snapshots, 36de8f9dd86132f5cb3a0ea563b058a4ce395b8a Add thread-safe ScrapingAware listener snapshot tests, 96dbf13d29a23f5c0f06793661f3d951f54bf1a8 Port injector-scoped EventBus binding |
| `runtime/session-execution-quiescence` | REVIEW | 238cdbb3ff9b19f0d918a1f4dfaba087ecec6aab feat(runtime): define observed session execution states, 209862261c44b26023160c764b8a2fc5c60f3471 feat(runtime): expose separate worker quiescence view, 11f022d4cd151c31259172a2a52623934eb0cf66 feat(runtime): track session worker quiescence |
| `runtime/session-execution-quiescence-verify` | REVIEW | 238cdbb3ff9b19f0d918a1f4dfaba087ecec6aab feat(runtime): define observed session execution states, 209862261c44b26023160c764b8a2fc5c60f3471 feat(runtime): expose separate worker quiescence view, 11f022d4cd151c31259172a2a52623934eb0cf66 feat(runtime): track session worker quiescence |
| `runtime/session-execution-quiescence-verify2` | REVIEW | 238cdbb3ff9b19f0d918a1f4dfaba087ecec6aab feat(runtime): define observed session execution states, 209862261c44b26023160c764b8a2fc5c60f3471 feat(runtime): expose separate worker quiescence view, 11f022d4cd151c31259172a2a52623934eb0cf66 feat(runtime): track session worker quiescence |
| `runtime/session-execution-quiescence-verify3` | REVIEW | 238cdbb3ff9b19f0d918a1f4dfaba087ecec6aab feat(runtime): define observed session execution states, 209862261c44b26023160c764b8a2fc5c60f3471 feat(runtime): expose separate worker quiescence view, 11f022d4cd151c31259172a2a52623934eb0cf66 feat(runtime): track session worker quiescence |
| `runtime/session-execution-quiescence-verify4` | REVIEW | 238cdbb3ff9b19f0d918a1f4dfaba087ecec6aab feat(runtime): define observed session execution states, 209862261c44b26023160c764b8a2fc5c60f3471 feat(runtime): expose separate worker quiescence view, 11f022d4cd151c31259172a2a52623934eb0cf66 feat(runtime): track session worker quiescence |
| `runtime/session-execution-quiescence-verify5` | REVIEW | 238cdbb3ff9b19f0d918a1f4dfaba087ecec6aab feat(runtime): define observed session execution states, 209862261c44b26023160c764b8a2fc5c60f3471 feat(runtime): expose separate worker quiescence view, 11f022d4cd151c31259172a2a52623934eb0cf66 feat(runtime): track session worker quiescence |
| `runtime/session-execution-quiescence-verify6` | REVIEW | 165b48fcd50a17b1145a3170ba8f5b7015f46804 feat(runtime): track session task ownership and quiescence, 91603f0601f2cf298a61f1e49578cdb11ef8ecc9 fix(runtime): preserve self-interrupted execution outcome, 633a7e8771da00efd1ea025823ac3887a689609c test(runtime): cover unexpected worker interruption |
| `runtime/session-termination-disposition-verify6` | REVIEW | 238cdbb3ff9b19f0d918a1f4dfaba087ecec6aab feat(runtime): define observed session execution states, 209862261c44b26023160c764b8a2fc5c60f3471 feat(runtime): expose separate worker quiescence view, 11f022d4cd151c31259172a2a52623934eb0cf66 feat(runtime): track session worker quiescence |
| `runtime/session-termination-disposition-verify7` | REVIEW | 238cdbb3ff9b19f0d918a1f4dfaba087ecec6aab feat(runtime): define observed session execution states, 209862261c44b26023160c764b8a2fc5c60f3471 feat(runtime): expose separate worker quiescence view, 11f022d4cd151c31259172a2a52623934eb0cf66 feat(runtime): track session worker quiescence |
| `runtime/shared-bus-harvester-routing` | REVIEW | 238cdbb3ff9b19f0d918a1f4dfaba087ecec6aab feat(runtime): define observed session execution states, 209862261c44b26023160c764b8a2fc5c60f3471 feat(runtime): expose separate worker quiescence view, 11f022d4cd151c31259172a2a52623934eb0cf66 feat(runtime): track session worker quiescence |
| `runtime/shared-bus-harvester-routing-main` | REVIEW | 125d1867050834d7fcfd8e5d14561c8e2587435c Port thread-safe scraping-aware listener snapshots, 36de8f9dd86132f5cb3a0ea563b058a4ce395b8a Add thread-safe ScrapingAware listener snapshot tests, 96dbf13d29a23f5c0f06793661f3d951f54bf1a8 Port injector-scoped EventBus binding |
| `security/shaded-distribution-sbom-osv-validation` | REVIEW | 1fb6ee1fdf3c9b9aa44d2029db09b2ff159f5aad security: validate and scan shaded distribution SBOMs, 1e48aabdd423596e4821fbaceda3df25eb3527d0 ci: use absolute path for distribution SBOM scan mount, bcad8977db4fbae8d91de78655d152a6fdf1c1c5 ci: use recognized CycloneDX filename for OSV scans |
| `stabilization/comprehensive-cleanup-20261113` | ARCHIVE | 855b8bfb9c4cd9403e5b2b0545020eedd711e4d1 docs: record final integration architecture audit and GO/STOP gate |
| `stabilization/ts-validation-25-26-27` | REVIEW | 641fc6059ff422d67eda6f23ceed5160a365413d ci: add Core test workflow, 06bb182ceff9de9c450349595d141b6e0a4371e1 ci: add manual full build workflow, 5b2bb0b4810a5fd32d7b7aed438c1029b408b65f ci: split Core Surefire unit tests from Failsafe integration tests |
| `test/core-catch-block-contracts` | REVIEW | ed93fe5cd855e63503048910d23bfd02acd7fdf1 test(core): assert event listener null preconditions, 795d828b1411f70f7f1f9a64bf844e0ee28cb166 test(core): assert scraping listener null precondition, 4b51f4d48c099ae702226de54bc697deae53f1db test(core): assert schema validation contracts |
| `test/core-plugin-assertion-contracts-20261118` | REVIEW | 5871badccb4322ecd8edfeba3ae4ef132f406b9c test: replace remaining unconditional success assertions, f07a662c127bb7c64d900e807b8108c39c46941f test: name metadata contract suites and harden assertion guard, 0dc5732dcb7357127cac136dcae565af86d9a8aa test(core): assert actual declared plugin metadata attributes |

## Recommended local deletion order

1. Delete only `DELETE` locals **not** checked out and **not** bound to a worktree.
2. Use `git branch -d` only (no `-D`).
3. Leave worktree-bound DELETE branches until worktrees are removed in a later session.
4. Never delete remotes in this pass.
5. Keep HOLD/KEEP/ARCHIVE/REVIEW untouched.

## Supporting artifacts

- `reports/branch-cleanup/audit-metrics.json`
- `reports/branch-cleanup/classification.json`
- `reports/branch-cleanup/all-branches-metrics.tsv`
- `reports/branch-cleanup/spi-types-summary.md`
- `reports/branch-cleanup/ctx-identity-summary.md`
- `reports/branch-cleanup/08-integration-architecture-audit.EXTRACTED.md`

## Etap 7 — execution result (local only)

- **Branches before:** 13
- **Branches after:** 11
- **Remote branches:** unchanged (no remote deletes)

### Deleted locally (`git branch -d`)

- `2.3.x` (was ancestor of `origin/main`)
- `master` (was ancestor of `origin/main`)

### Classified DELETE but not deleted (safe refusal; no `-D`)

| Branch | Reason Git refused |
|---|---|
| `maintenance/issue-77-gitleaks-remediation` | `git branch -d` reports not fully merged into current HEAD (`docs/agent-branch-lifecycle-reuse`). Content still classified DELETE vs `origin/main` (fix integrated, test later intentionally removed). |
| `project/public-launch-readiness` | Same: not merged into current HEAD; tip content superseded by newer `main` docs. |
| `docs/agent-branch-lifecycle-reuse` | Current worktree HEAD |
| `fix/jacoco-branch-coverage-repair` | Checked out in worktree `web-harvest-jacoco-repair-wt` (also has uncommitted report files) |
| `implementation/issue-48-visual-palette-contract` | Checked out in worktree `web-harvest-stack-repair-wt` |
| `integration/main-cutover-20261113` | Checked out in worktree `web-harvest-option-b-integration-wt` (uncommitted jacoco evidence) |

**Next cleanup step (owner/session):** check out a branch containing those commits (e.g. local `main` tracking `origin/main`), then retry `git branch -d` for the two refused non-worktree DELETE branches; remove idle worktrees before deleting worktree-bound branches. Preserve uncommitted worktree files first.

### Retained locals after this pass

- KEEP/HOLD/ARCHIVE: `2.2.x` (HOLD), `stabilization/comprehensive-cleanup-20261113` (ARCHIVE)
- REVIEW: `ci/bootstrap`, `implementation/issue-63-ci-event-deduplication`, `stabilization/ts-validation-25-26-27`
- DELETE-blocked: listed above
- Architectural KEEP branches exist on `origin` only (`feature/core-execution-spi`, `runtime/context-identity-propagation`); not deleted (remote untouched)

## Etap 7b — final closeout

Completed on local checkout of `main` @ `0b125f937716bfeb09d035346927757a9ecc8757` (tracks `origin/main`).

### Worktrees

Removed after preserving uncommitted jacoco evidence into `reports/branch-cleanup/preserved-worktree-artifacts/`:

- `web-harvest-jacoco-repair-wt`
- `web-harvest-stack-repair-wt`
- `web-harvest-option-b-integration-wt`
- `web-harvest-stabilization-wt` (ARCHIVE branch retained)
- detached: `web-harvest-app-main-wt`, `web-harvest-jacoco-repro-6634308`, `web-harvest-jacoco-repro-66caefd`

Remaining worktrees: primary only (`web-harvest-git` on `main`).

### Local branch deletions this closeout

| Branch | Method | Notes |
|---|---|---|
| `fix/jacoco-branch-coverage-repair` | `-d` | ancestor of main |
| `implementation/issue-48-visual-palette-contract` | `-d` | ancestor of main |
| `integration/main-cutover-20261113` | `-d` | ancestor of main |
| `docs/agent-branch-lifecycle-reuse` | `-d` | policy present on main; cursor command superseded on main |
| `maintenance/issue-77-gitleaks-remediation` | `-D` after `-d` refused | fix previously integrated; Bug36 test intentionally removed on main |
| `project/public-launch-readiness` | `-D` after `-d` refused | tip superseded by newer main docs/templates |

Earlier pass already deleted: `2.3.x`, `master`.

### Final local branch set (8)

| Branch | Class |
|---|---|
| `main` | KEEP |
| `2.2.x` | ARCHIVE |
| `feature/core-execution-spi` | KEEP (local tracking ref created) |
| `runtime/context-identity-propagation` | KEEP (local tracking ref created) |
| `stabilization/comprehensive-cleanup-20261113` | ARCHIVE |
| `ci/bootstrap` | REVIEW |
| `implementation/issue-63-ci-event-deduplication` | REVIEW |
| `stabilization/ts-validation-25-26-27` | REVIEW |

### Counts

- Local branches before original audit: **13**
- Local branches after final closeout: **8**
- Remote branches: **unchanged** (no remote deletes)
- Open PRs: **0**

### Working tree

Untracked only: `reports/branch-cleanup/`, `reports/branch-cleanup-20261128/`, and leftover `tmp-*` dirs. No production code changes.

## Remaining work pointer

See `reports/branch-cleanup/remaining-review-extracts/REMAINING.md` for the post-closeout residual queue (HOLD/KEEP/ARCHIVE/REVIEW + remote backlog).

## Owner decision — `2.2.x` (2026-12-01)

**FACT:** Owner confirmed `2.2.x` remains as an **archival** branch.

- Classification changed: `HOLD` → `ARCHIVE`
- Do **not** permanently delete `2.2.x` locally or on the remote
- Keep the local ref; remote `origin/2.2.x` stays untouched
- A later superseding owner decision is required before any deletion

## Remote DELETE cleanup (2026-12-01)

Executed after local cleanup, with the same classification rules.

- **Before:** 146 `origin/*` refs
- **Deleted:** 45 remote branches listed in `reports/branch-cleanup/remote-deleted.txt`
- **After:** 101 `origin/*` refs
- **Failures:** 0

Protected and retained on remote:
- `main` (KEEP)
- `2.2.x` (ARCHIVE — owner decision)
- `feature/core-execution-spi` (KEEP)
- `runtime/context-identity-propagation` (KEEP)
- `stabilization/comprehensive-cleanup-20261113` (ARCHIVE)
- `docs/branch-cleanup-audit-20261201` (open PR #492)

Remaining remote backlog: REVIEW-classified branches (not tip-proven / large stacks) plus other non-DELETE refs. No REVIEW remotes were deleted in this pass.

