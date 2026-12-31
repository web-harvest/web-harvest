# Plugin host activation policy (v2.3)

**Tracking:** [#816](https://github.com/web-harvest/web-harvest/issues/816), [#94](https://github.com/web-harvest/web-harvest/issues/94), [#349](https://github.com/web-harvest/web-harvest/issues/349).

## Summary

External extension providers are **denied by default**. The host must enable a provider, pin its JAR bytes with SHA-256, and grant canonical permissions before the provider appears in the published registry generation or executes from XML.

**Permissions are an activation gate, not a sandbox.** A plugin that runs in the same JVM has the full capabilities of that code; there is no `SecurityManager`. Real isolation requires a separate process (deferred).

## Managed extension directory

| Setting | Default | Meaning |
| --- | --- | --- |
| `webharvest.extensions.managed.enabled` | `false` | When `true`, `WebHarvestServiceImpl` reconciles the managed directory at startup (static mode; restart to pick up changes). |
| `webharvest.extensions.managed.directory` | `~/.webharvest/extensions/managed` | Root of the incoming/store tree. |

The directory is refused when, on POSIX hosts, the root is writable by group or others.

Place complete JAR artifacts under `{directory}/incoming/`. Provider metadata is read from `META-INF/webharvest/providers.json` without loading implementation classes in this slice.

Authorization pins live in `{directory}/grants.json` (`ManagedExtensionGrantDocument`). Each entry requires `providerId`, `artifactDigest` (SHA-256 of promoted bytes), `enabled`, and `grantedPermissions`.

In-repo modules (Core, Database, FTP, Mail, Browser, ZIP) remain on the host classpath and are not copied into the managed directory.

## Canonical permissions

`fs.read`, `fs.write`, `net.outbound`, `db`, `browser`, `script`, `process.exec`

Unknown permission identifiers deny activation and are logged.

## Qualified dispatch admission

Semantic indexes and introspection admit components only when the active dispatch generation binds the component’s plugin id to the same implementation class as the requested XML local name (including aliases). Matching on local name alone is insufficient and prevents cross-namespace spoofing.

## IDE / designer

`SemanticModel` remains read-only and does not execute plugins. Runtime execution uses generation-bound validation through `WebHarvestService`.

## Related documents

- [Plugin SPI and descriptor contract](PLUGIN_SPI_DESCRIPTOR_CONTRACT.md)
- [Plugin registry generation design](PLUGIN_REGISTRY_GENERATION_DESIGN.md)
- [Autonomous dynamic plugin platform](AUTONOMOUS_DYNAMIC_PLUGIN_PLATFORM.md)