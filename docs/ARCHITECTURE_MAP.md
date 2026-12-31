# WebHarvest architecture documentation map

**Purpose:** Short index of maintained architecture and architecture-adjacent documentation on `main`. For narrative onboarding, see [docs/README.md](README.md) and the root [README.md](../README.md).

**Maintenance:** Update this index when an architecture epic lands or adds a new canonical document. Do not rewrite linked documents as part of index updates.

## Core direction and module boundaries

| Document | What it covers |
| --- | --- |
| [Project direction and architecture roadmap](PROJECT_DIRECTION.md) | Product goals, Core-first priority, phased architecture work and exit gates. |
| [Monorepo and module boundary policy](MONOREPO.md) | Maven modules, dependency direction and future extraction gates. |
| [Autonomous dynamic plugin platform](AUTONOMOUS_DYNAMIC_PLUGIN_PLATFORM.md) | Target runtime plugin discovery, registry generations, policy and release acceptance contract. |
| [Configuration parameters and secret resolution](CONFIGURATION_PARAMETER_AND_SECRET_MODEL.md) | Proposed split among runtime variables, plugin config, global parameters and secret providers. |
| [Execution architecture RFC](EXECUTION_ARCHITECTURE_RFC.md) | Proposed bounded and partitioned work execution contracts and JDBC as first adapter. |
| [WebHarvest data, stream and semantic contract architecture](WEBHARVEST_DATA_AND_STREAM_CONTRACT_ARCHITECTURE.md) | Proposed data, capability, provider, transport and execution contract layers. |
| [Architecture diagram visual language](ARCHITECTURE_DIAGRAM_STYLE.md) | Mermaid and diagram conventions for architecture documentation. |
| [Function execution and system variables](FUNCTION_EXECUTION.md) | How `<function>`, `<call>`, returns and built-in variables behave in the current runtime. |

## Semantic model

| Document | What it covers |
| --- | --- |
| [Cross-application semantic and functional architecture](CROSS_APPLICATION_SEMANTIC_ARCHITECTURE.md) | Shared meaning vs functional Packs/Kits vs technical Modules and runtime Capabilities. |
| [Cross-application semantic contract inventory](CROSS_APPLICATION_SEMANTIC_CONTRACT_INVENTORY.md) | Candidate interoperability contracts and evidence boundaries before standardization. |
| [Semantic metadata catalog — current implementation](semantic-metadata/README.md) | Stage 1 runtime catalog, scanner boundaries and terminology limits. |
| [Stage 1 semantic metadata contract](semantic-metadata/STAGE1_CONTRACT.md) | Child policies, structural validation rules and qualified-identity behavior for Stage 1. |

## Plugins and SPI

| Document | What it covers |
| --- | --- |
| [Plugin registry generation design](PLUGIN_REGISTRY_GENERATION_DESIGN.md) | Proposed single runtime-owned immutable registry generations and migration from legacy paths. |
| [Plugin SPI and descriptor contract](PLUGIN_SPI_DESCRIPTOR_CONTRACT.md) | Current preview SPI, descriptor format versions and fail-closed compatibility rules. |
| [Plugin author guide](PLUGIN_AUTHOR_GUIDE.md) | Target external plugin developer experience, lifecycle and compatibility expectations. |
| [Plugin inventory — evidence baseline](PLUGIN_INVENTORY.md) | Source-backed registration and discovery evidence; not an approved Core membership list. |
| [Plugin host activation policy](PLUGIN_ACTIVATION_POLICY.md) | Default deny, managed directory, grants, canonical permissions and qualified dispatch admission (#816). |

## Runtime (contracts, audits and focused designs)

| Document | What it covers |
| --- | --- |
| [WebHarvest data contract runtime audit](WEBHARVEST_DATA_CONTRACT_RUNTIME_AUDIT.md) | What the current Core exposes for variables, configuration and events versus target contracts. |
| [Variable, event and payload call-site audit](WEBHARVEST_VARIABLE_EVENT_PAYLOAD_CALLSITE_AUDIT.md) | Producer/consumer map and lifecycle findings for `Variable` and event payloads. |
| [Minimal payload and stream API design](WEBHARVEST_MINIMAL_PAYLOAD_STREAM_API_DESIGN.md) | Draft minimal boundary between plugin execution and payload/stream handling. |
| [Resource ownership and runtime integration audit](WEBHARVEST_RESOURCE_OWNERSHIP_INTEGRATION_AUDIT.md) | Resource ledger, drain, quiescence and provider ownership evidence on `main`. |
| [Guice and Guava dependency audit](WEBHARVEST_GUICE_GUAVA_DEPENDENCY_AUDIT.md) | Dependency and host IoC-neutrality evidence toward an IoC-neutral kernel. |
| [Multi-runtime isolation audit](MULTI_RUNTIME_ISOLATION_AUDIT.md) | Historical isolation findings and implementation deltas. |
| [Session registry identity audit](SESSION_REGISTRY_IDENTITY_AUDIT.md) | Session registry identity and stale-removal boundaries. |
| [Workflow security model](SECURITY.md) | Trust boundaries for executable XML, scripts, includes and the embedded IDE. |
| [HTTP response metadata contract](architecture/http-response-metadata-contract.md) | Accepted contract for optional workflow-visible HTTP status and headers (#573). |
| [Data-platform sink boundary](architecture/data-platform-sink-boundary.md) | Optional sink/publication lifecycle seam without Core platform dependencies (#358). |

## IDE

| Document | What it covers |
| --- | --- |
| [Unified IDE architecture](../webharvest-ide/UNIFIED_IDE_ARCHITECTURE.md) | Target single-application IDE layout versus legacy split/iframe model. |
| [Visual designer architecture](../webharvest-ide/VISUAL_DESIGNER_ARCHITECTURE.md) | Hybrid nested and flowchart rendering model for visual configuration editing. |

## CLI and headless execution

| Document | What it covers |
| --- | --- |
| [CLI and headless execution](CLI_AND_HEADLESS_EXECUTION.md) | Product role of `webharvest-cli`, Java API-first integration and packaging boundaries. |

## Build and CI

| Document | What it covers |
| --- | --- |
| [Build and test guide](../BUILD_AND_TEST.md) | Maven validation paths; GitHub Actions as authoritative CI gate. |
| [Contributing guide](../CONTRIBUTING.md) | Branch workflow, review expectations and how to record CI evidence on PRs. |

## Release and distribution

| Document | What it covers |
| --- | --- |
| [Release and distribution readiness assessment](RELEASE_READINESS.md) | Release gate evidence, security integration record and publication NO-GO/GO criteria (#88). |

## Planning anchors (GitHub)

- [Roadmap issue #1](https://github.com/web-harvest/web-harvest/issues/1) — Core-first architecture program and release stabilization gate.
- [Autonomous plugin platform #94](https://github.com/web-harvest/web-harvest/issues/94) — Parent tracking for dynamic plugin platform architecture.