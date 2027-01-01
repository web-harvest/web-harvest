# Out-of-tree plugin conformance example (compile-only)

This directory is a **standalone Maven project**. It is intentionally **not** listed in the root `webharvest` reactor so third-party authors can mirror the same layout outside the monorepo.

Phase 1 (Issue [#814](https://github.com/web-harvest/web-harvest/issues/814)) proves that a provider compiles on JDK 17 against the published Plugin SPI. Phase 2 (Issue [#350](https://github.com/web-harvest/web-harvest/issues/350)) runs the packaged JAR through the host managed-extension activation path in CI (`OutOfTreeConformanceHostExecutionTest`). The full conformance matrix remains partially open.

## Build locally

Install the SPI from the same WebHarvest commit you target, then compile this fixture:

```bash
mvn --batch-mode -f webharvest-plugin-spi/pom.xml install
mvn --batch-mode -f webharvest-plugin-conformance/pom.xml package
```

The fixture POM depends solely on `org.webharvest:webharvest-plugin-spi:1.0.0-preview`. The enforcer bans every other `org.webharvest` artifact.

Record the host Core coordinate from the reactor version (today `org.webharvest:webharvest-core:2.3.1`). Descriptor `coreCompatibility` in `META-INF/webharvest/providers.json` must stay aligned with that release line.

## How discovery works (documented mechanism)

1. **Descriptor document** — Package `META-INF/webharvest/providers.json` in the plugin JAR. The host reads this data-only file without loading implementation classes (see `JarPluginDescriptorReader` in Core).
2. **Java provider SPI** — Register the `PluginProvider` implementation via `META-INF/services/org.webharvest.plugin.spi.PluginProvider` so the host can bind `factoryId` values from the descriptor to bytecode after policy admission.
3. **Enablement** — Discovery is automatic; activation requires explicit host policy (default deny). This fixture does not execute in CI yet.

See [Plugin SPI and descriptor contract](../docs/PLUGIN_SPI_DESCRIPTOR_CONTRACT.md) and [Plugin Author Guide](../docs/PLUGIN_AUTHOR_GUIDE.md).

## CI

[`.github/workflows/plugin-conformance-ci.yml`](../.github/workflows/plugin-conformance-ci.yml) builds the exact `webharvest-core` JAR from the checked-out commit (compile-only, tests skipped), installs the SPI from the same commit, compiles this module, runs Maven Enforcer plus `dependency:analyze-only`, verifies SPI-only dependencies, and uploads fixture and Core artifact metadata (coordinates, SHA-256, run id) for release evidence (#94, #88).