# CLI and headless execution: architecture decision

**Status:** Assessment complete (2026-12-05); minimal headless launcher retained as the approved direction. Implementation remains compatibility-gated.  
**Decision record:** [Issue #327](https://github.com/web-harvest/web-harvest/issues/327).  
**Scope:** Product role, integration boundary and deployment model of `webharvest-cli`. This document does not authorize a breaking change.

## 1. Decision

WebHarvest is primarily a reusable execution runtime. The **Core Java API is the primary integration surface**. A command-line process may remain as an optional, thin headless adapter for one-shot and batch execution where a separate process is useful.

A first-party Docker image is **not** a product requirement and will not be developed merely to justify the CLI. Docker is a packaging/isolation option to revisit only for a named consumer and a defined operational contract.

This separates three concerns:

1. **Integration boundary:** embedding Core in a host JVM versus invoking a separate process.
2. **Execution lifecycle:** one-shot/batch execution versus a long-running service.
3. **Packaging/orchestration:** executable JAR, container, Kubernetes Job/CronJob or another host-managed process.

A container does not imply a daemon, REST server, scheduler, persistent job manager or workflow control plane.

## 2. Why this direction fits the product

The project direction defines Core as the owner of workflow semantics, execution contracts and plugin contracts. CLI and IDE are clients; they must not become alternate semantic authorities. Keeping Java API first:

- lets larger Java products embed the runtime without process and deployment overhead;
- keeps runtime semantics independent of Docker, Kubernetes and a command-line syntax;
- makes the same Core execution behavior reusable by IDE, future MCP adapters and other host applications;
- avoids duplicating configuration, lifecycle, plugin resolution or execution logic in a process wrapper.

A separate launcher still has legitimate uses: process isolation, non-Java consumers, scheduled batch jobs, CI tasks and environments where operators need a simple executable boundary. Those are reasons to retain the *option* of a launcher, not evidence that a broad standalone distribution or server is required.

Kubernetes already provides Jobs and CronJobs for run-to-completion and scheduled processes. The scheduler/retry/lifecycle policy can remain with the deployment environment rather than becoming WebHarvest runtime responsibilities. See [Kubernetes Jobs](https://kubernetes.io/docs/concepts/workloads/controllers/job/) and [CronJobs](https://kubernetes.io/docs/concepts/workloads/controllers/cron-jobs/). Apache Camel is a useful precedent for an embeddable integration runtime with multiple deployment forms; see [What is Camel?](https://camel.apache.org/what-is-apache-camel/) and [Camel JBang running](https://camel.apache.org/manual/camel-jbang-running.html).

## 3. Current implementation facts (main, inspected 2026-11-22)

- `webharvest-cli` builds a shaded executable JAR with `org.webharvest.cli.WebHarvestCLI` as its main class.
- Its POM directly depends on Core and Database, FTP, Mail, WebBrowser and ZIP modules. This is a broad capability bundle, not a Core-only launcher.
- `WebHarvestCLI.main` creates a Guice `ScraperModule`, loads a configuration from a local path or HTTP(S) URL, applies working-directory/logging/debug/database-driver settings, initializes variables and invokes `Harvester.execute`.
- It is a batch process, not an HTTP server.
- The source contains a separate `CommandLineParser` with Commons CLI support and legacy `option=value` parsing. The inspected `WebHarvestCLI.main` still performs its own argument parsing; whether the newer parser is wired into the production entry point must be resolved before any CLI refactor.
- Existing tests cover parser behavior, logging configuration and configuration/runtime fragments, but the current suite has not yet been demonstrated to prove the end-to-end executable contract, process exit behavior or cancellation/shutdown semantics.
- The old `docs/web/cli.html` page contains stale promotional claims (including parallel batch processing, production readiness and old SourceForge canonical URLs). It must not be treated as authoritative current behavior until rewritten.
- Repository inspection found no current root Dockerfile or Compose definition and no GitHub Releases. These observations do not prove that no historical container experiment, Maven distribution or external consumer ever existed.

## 4. Provisional target shape

```text
                    WebHarvest Core
           execution + workflow/plugin contracts
                         |
        +----------------+----------------+
        |                |                |
    Java API        Headless launcher   IDE / future adapters
    embedded        one-shot process    clients of Core
        |                |
  Host application   host-managed process
                     JAR / optional container
```

The launcher, if retained after the compatibility audit, should delegate to the same public Core API and contain only process-boundary concerns:

- argument/configuration-source handling;
- working directory and environment handoff;
- logging configuration;
- clear success/failure exit status;
- cancellation, shutdown and resource cleanup;
- concise help and diagnostics.

It should not implement workflow semantics, plugin resolution, scheduling, retries, persistence or a service API independently of Core/host infrastructure.

Optional integrations should not be bundled indiscriminately. Their packaging/discovery should follow the approved plugin contract and compatibility model; no exclusions or module moves are authorized by this decision alone.

## 5. Compatibility and implementation gates

Before changing the current module or distribution, complete and record:

1. Historical repository/tag/Maven publication and distribution evidence; identify any known consumers or documented invocation contract.
2. Full CLI argument inventory, including legacy syntax, settings-file precedence, proxy, logging, debug, plugin and database-driver options.
3. Trace the production entry point and parser discrepancy; determine which parser and options are actually effective.
4. Execution failure propagation, process exit codes, interruption/cancellation and shutdown behavior.
5. Test inventory; add focused contract tests for the actual executable boundary before refactoring.
6. Dependency/capability graph: what Core requires, what each optional module contributes, and which dependencies are currently bundled transitively.
7. Migration and deprecation plan for any argument, artifact or module change.

Only after those gates pass should a narrow implementation PR be proposed. Preserve existing artifact coordinates and legacy invocation until compatibility evidence and an explicit migration decision support changing them.

## 6. Non-goals

This decision does not authorize:

- deleting `webharvest-cli` or removing its Maven artifact;
- breaking or silently changing legacy command-line arguments;
- excluding optional modules or changing plugin distribution;
- creating a daemon, REST/HTTP server, scheduler, queue, job database or control plane;
- building or publishing a Docker image;
- release, signing, publishing or deployment work.

The current artifact must continue to be represented accurately in SBOM, license and provenance records while it is built and distributed.

## 7. Documentation policy

This decision record is the authoritative architecture rationale. `README.md`, `docs/MONOREPO.md` and `docs/PROJECT_DIRECTION.md` link here for the concise product direction. The historical `docs/web/cli.html` page must be revised separately to distinguish verified current behavior from planned/unsupported claims; generated Javadoc must be updated alongside any source/API changes, not used as a substitute for this product decision.


## 8. Assessment result — 2026-12-05

The read-only assessment in [Issue #327](https://github.com/web-harvest/web-harvest/issues/327) is complete. The outcome is **B — retain an optional headless launcher, with a staged path toward a minimal adapter**. This is not authorization to change the current distribution in place.

### Verified current state

- The current CLI is a shaded, one-shot batch process with `WebHarvestCLI` as its main class. It is not a server.
- Its POM directly bundles Core plus Database, FTP, Mail, WebBrowser and ZIP, along with Guice and CLI/logging dependencies. The current package is therefore materially broader than the future minimal-launcher target.
- The production `WebHarvestCLI.main` uses its own legacy `name=value` parser. It does **not** call `CommandLineParser` or `WebHarvestSettings.loadDefault()`.
- The separate Commons CLI parser supports modern flags and additional settings, but its tests exercise the parser/settings objects rather than launching the production entry point. They do not prove that modern flags or settings-file precedence work in the executable.
- The executable applies the legacy config, workdir, logging, debug, database-driver and initial-variable paths. Proxy parsing is commented out; the advertised `plugins=` option is not consumed by the entry point.
- Help exits with status 0 and a missing config exits with status 1. Execution failures do not have a demonstrated, explicit result-to-exit-code contract; the returned context from `Harvester.execute` is ignored.
- The Core facade exposes `Harvest.getHarvester(ConfigSource, callback)` and `Harvester.execute(callback)`. Core remains the primary integration boundary, although current runtime composition still uses Guice through `ScraperModule`; the container-neutral Core work remains separately tracked.
- For registry-aligned structural validation and admission, embedders should use `WebHarvestService#validateGenerationBoundXml` and `WebHarvestService#executeWithGenerationBoundValidation` on `WebHarvestServiceImpl`. Validation results expose descriptor and dispatch generation ids on `StructuralValidationResult`; catalog-only `SemanticModel` validation is not authoritative when a runtime generation exists.
- IDE is a separate application with an embedded Jetty server. The CLI has no direct Jetty Server dependency; Jetty client classes in its shaded artifact arrive through the HtmlUnit browser integration. Do not conflate these two uses.
- The repository has no GitHub Releases and no root Dockerfile commit history. Current Git tags include historical `2.1.0rc1`, `2.2.0` and an archived `2.3.x` tag. The CLI module first appears in the imported repository history in September 2025.
- A public Sonatype record exists for the legacy coordinate `net.sourceforge.web-harvest:webharvest-core:2.1.0-RC1` ([artifact record](https://central.sonatype.com/artifact/net.sourceforge.web-harvest/webharvest-core)). This proves historical Central publication of that Core artifact only; it does not establish publication of the current `org.webharvest` CLI artifact or identify current CLI consumers.
- Historical SourceForge pages advertise downloadable CLI distributions and broader capabilities, but they are stale and are not evidence of a current supported distribution or active consumer. No named current external consumer was identified in this assessment.

### Decision and compatibility boundary

1. **Retain the CLI as an optional process adapter.** It remains useful for batch/cron/CI and non-Java hosts that want a process boundary; Core embedding remains the preferred Java integration.
2. **Do not retire the module or change its artifact coordinates now.** No reliable inventory of external scripts/consumers exists, and the legacy argument syntax is the only proven production invocation contract.
3. **Do not build a first-party Docker image or daemon.** No named consumer or operational requirement justifies either.
4. **Do not slim the shaded dependency set yet.** Optional integrations are currently bundled directly, and a safe selectable distribution depends on the versioned Plugin SPI/registry and extension activation work. Until those contracts are complete, preserve the current package and describe it truthfully in SBOM/provenance.
5. **Before any launcher refactor**, add executable-boundary tests for the actual `main` path, record the legacy option contract, define success/failure exit codes and shutdown behavior, and only then decide whether/how to wire the separate modern parser/settings model. Do not infer executable behavior from parser unit tests.

### Remaining unknowns

- Whether any current customer/consumer still invokes the CLI or relies on its broad bundled modules.
- Whether a historical CLI artifact was published under legacy Maven coordinates or distributed outside the current GitHub repository. The repository tags and stale SourceForge pages do not settle this.
- Whether the separate modern parser was intended to replace the legacy parser or was left as an unfinished migration.

These unknowns are compatibility reasons to preserve the current executable, not reasons to build new CLI/server/Docker features. Any implementation that changes the existing CLI contract requires a separate reviewed migration proposal.
