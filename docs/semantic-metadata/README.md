# Semantic Metadata Catalog — Current Implementation

This page describes the implementation present in the repository. It is not a declaration that the metadata endpoint is a stable third-party Plugin SPI.

## Terminology boundary

The word *semantic* in this Stage 1 package refers to local WebHarvest plugin/XML metadata used for editor descriptions and limited structural inspection. It does **not** mean that the current catalog is a canonical cross-application domain model, a stable Capability contract registry, or an authority for shared entity/event/value meanings.

In particular:

- A current `PluginDescriptor` is a projection of legacy plugin metadata, not a canonical semantic contract.
- XML child/parent/attribute rules describe document structure; they are not domain relationships or runtime/module dependencies.
- The current runtime-availability probe is a limited legacy registry-membership check; it does not prove that a compatible provider can be constructed or executed.
- Capability IDs or categories in plugin metadata must not be assumed to have the identity, versioning and governance guarantees required for cross-application interoperability.

The intended cross-application semantic model and the distinction between semantic contracts, Capabilities, Plugins and Modules are defined in [Cross-Application Semantic and Functional Architecture](../CROSS_APPLICATION_SEMANTIC_ARCHITECTURE.md). This Stage 1 implementation remains a bounded compatibility/inspection facility until the separately specified contracts are implemented.

## Runtime catalog

The catalog is built from plugin classes at runtime:

1. `PluginClassScanner` scans the Core and optional extension packages for concrete classes annotated with `@CorePlugin`.
2. Discovered classes are instantiated and their `PluginMetadata` is projected into `PluginDescriptor` entries by `PluginMetadataCatalog`.
3. Structural semantics are resolved through `PluginSemanticsResolver`; UI hints are inferred from plugin metadata and category.
4. An empty result for an absent optional package is accepted. A package scan exception, or an empty required Core scan, discards the entire discovery pass and returns the complete compatibility fallback list for that call. Fallback results are not cached, so a later call retries; see [Issue #309](https://github.com/web-harvest/web-harvest/issues/309), resolved by [PR #311](https://github.com/web-harvest/web-harvest/pull/311).
5. The JSON resource `webharvest-core/src/main/resources/metadata/plugin-metadata-schema.json` describes the response shape. It is not a curated plugin list or a source of per-plugin metadata.

The active scanner packages are Core, FTP, Mail, Database, ZIP and WebBrowser. Optional extension classes are loaded reflectively and are included only when present on the runtime classpath.

There is no active `plugin-semantics.json` override catalog or static plugin inventory used to build the current descriptors. The old curated inventory is preserved as a historical snapshot (see below).

## Version fields

The metadata API exposes two independent version fields:

| Field | Value/source | Contract |
| --- | --- | --- |
| Metadata API `version` | Product release version from the packaged IDE JAR manifest (`Implementation-Version`) | Identifies the WebHarvest product build. It follows the Maven project version; development classpaths without a manifest value report `development`. |
| Metadata `schemaVersion` | `2.3.0` from `PluginMetadataCatalog.getSchemaVersion()` | Identifies the metadata response schema contract and changes only for schema compatibility changes, not for every product patch release. |
| Fallback `schemaVersion` | The same `PluginMetadataCatalog.getSchemaVersion()` value | A failure to project catalog descriptors falls back to the legacy plugin registry, but does not change the schema contract. |
| Maven reactor version | `2.3.1` | Product build version; it is not proof of publication. |

The IDE Shade manifest transformer explicitly writes `Implementation-Version` from `${project.version}` so the value survives creation of the final shaded IDE JAR. The metadata and version endpoints therefore report the packaged product version (currently `2.3.1`) while keeping schema compatibility at `2.3.0`.

## API endpoints

The IDE servlet exposes:

- `GET /api/plugins/metadata` — plugin descriptors, count, schema version and JSON schema document when the catalog is available.
- `GET /api/plugins/metadata/version` — version metadata.
- `GET /api/plugins/ontology` — ontology projection.
- `GET /api/plugins/xsd` and `GET /api/plugins/xsd/{version}` — generated XML schemas.

Each descriptor contains a documentation summary. The current catalog constructs `PluginDocumentation` with a null documentation URL; the IDE separately supplies a `helpUrl` using the verified GitHub documentation resolver. Known Core and extension plugin names map to existing files under `docs/web/documentation/2.2.0/`; unknown names map to its index. See [Issue #294](https://github.com/web-harvest/web-harvest/issues/294).

## Contributor workflow

1. Implement the plugin as a concrete class annotated with `@CorePlugin` in one of the scanned packages.
2. Implement `Plugin.getMetadata()` and provide the configuration metadata used by the catalog.
3. Express structural behavior through the plugin metadata and `PluginSemanticsResolver` conventions; add tests for any new semantic rule.
4. If a new extension package is introduced, update `PluginClassScanner.PLUGIN_PACKAGES` and its fallback class list.
5. Change the JSON schema resource only when the API response shape changes; do not use it as a substitute for plugin metadata.
6. Run the focused catalog tests:

   ```bash
   mvn -pl webharvest-core test -Dtest=PluginMetadataCatalogTest
   ```

## Related documentation

- [Stage 1 acceptance traceability](./STAGE1_ACCEPTANCE_TRACEABILITY.md) — Issue #11 matrix → tests, commands, and GO evidence.
- [Stage 1 semantic contract](./STAGE1_CONTRACT.md) — consumer-facing structural rules and limitations.
- [Current plugin inventory status](./PLUGIN_INVENTORY.md) — where to obtain the runtime inventory.
- [Legacy user documentation](../web/documentation/2.2.0/index.html) — preserved 2.2.0 documentation; it is not claimed to cover every 2.3.1 behavior.

## Historical snapshots

The previous v1.1.0 README and curated plugin table are retained for historical context only:

- [README v1.1.0 historical snapshot](../archive/SEMANTIC_METADATA_README_V1.1.0.md)
- [Plugin inventory v1.1.0 historical snapshot](../archive/SEMANTIC_METADATA_PLUGIN_INVENTORY_V1.1.0.md)

Neither snapshot is authoritative for the current runtime catalog.
