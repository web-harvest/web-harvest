# Plugin SPI and descriptor contract

**Status:** Preview contract on `main`. This document describes the current versioned types. It does not declare a stable public SPI or authorize Maven publication.

**Related:** [Plugin Author Guide](PLUGIN_AUTHOR_GUIDE.md), [Issue #346](https://github.com/web-harvest/web-harvest/issues/346), [Issue #347](https://github.com/web-harvest/web-harvest/issues/347).

## Versions

| Surface | Current version | Owner |
| --- | --- | --- |
| Public provider SPI artifact `org.webharvest:webharvest-plugin-spi` | `1.0.0-preview` | `webharvest-plugin-spi` |
| Provider descriptor format | `"1"` | `webharvest-core` `org.webharvest.plugin.spi` |
| Configuration-schema contract | `"1"` | `PluginDescriptorConfigurationSchema` |

Compatibility evaluation is fail-closed. `PluginDescriptorCompatibility` rejects unsupported descriptor-format versions, unsupported SPI versions, malformed Core ranges and Core versions outside the declared range. Host-supported ranges are explicit inputs; there is no silent default.

The public SPI remains preview/unstable. Descriptor types currently live with the Core descriptor contract so they can be validated before provider classes load. They are not duplicated into `webharvest-plugin-spi`.

## Public provider SPI

`PluginProvider` is the host-managed lifecycle:

1. The host validates descriptors, compatibility and host policy.
2. The host calls `prepare(PluginHostContext)` once.
3. The host creates a fresh `PluginInstance` per invocation.
4. The host retires instances, then calls `close()`.

`PluginHostContext` currently exposes diagnostics and cooperative cancellation only. Permission identifiers on a descriptor are declarations, not an in-process sandbox.

## Descriptor contents

`PluginProviderDescriptor` is data-only. It contains factory identifiers, not `Class` references or provider instances.

Required provider fields:

- provider identity and version
- descriptor-format version and SPI version
- Core compatibility range
- artifact identity and artifact digest
- provenance (`BUILT_IN`, `EXTERNAL` or `UNKNOWN`)
- canonical schema digest
- one or more components

Each component declares:

- logical plugin ID and factory ID
- primary XML name and explicit aliases
- capability IDs, dependencies and required permission identifiers
- invocation mode
- typed configuration schema
- XML parent, child and body constraints

`PluginDescriptorConfigurationSchema` is distinct from the legacy runtime interface `org.webharvest.plugin.PluginConfigurationSchema` and from runtime values in `PluginConfiguration`. Schemas never store resolved secrets.

## Validation and projection

`PluginProviderDescriptorValidator` checks identities, XML names, aliases, dependencies, cycles and composition-constraint targets without loading implementations.

`PluginDescriptorProjection` projects metadata and attached `PluginCapabilityDescriptor` values from descriptor data only.

`PluginDescriptorDigest` computes a canonical SHA-256 digest of schema, provenance and composition metadata. A supplied digest that does not match is rejected.

## Examples

- Built-in example: `CoreBuiltinDescriptorExamples` in `webharvest-core`.
- External compile fixture: `ExternalProviderFixture` implements `PluginProvider` against the public SPI only.

These examples use the same preview contracts. They do not make `CorePluginsRegistrar` the authoritative registry; that migration is tracked by Issue #347.

## Descriptor registry snapshot

`ImmutablePluginDescriptorRegistry` publishes an immutable snapshot from descriptor data. Publication validates identities, XML names, dependencies and capability bindings, optionally evaluates explicit host compatibility ranges, and projects metadata without loading provider classes. A failed candidate preserves the caller-supplied last-known-good snapshot. This slice does not discover artifacts, authorize providers, or replace XML dispatch.

## Non-goals

This contract does not publish Maven artifacts, enable live hot-plug, replace XML dispatch, or claim a same-JVM permission model is a sandbox.
