package org.webharvest.plugin.spi;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;

/**
 * Deterministic bidirectional comparison of a descriptor snapshot and Core
 * dispatch names.
 *
 * <p>Comparison uses XML local names because the current Core dispatcher keys
 * mappings by local name. Aliases are included in both directions. The helper
 * does not load provider classes or change live dispatch.</p>
 */
public final class CoreBuiltinDispatchParity {

    private CoreBuiltinDispatchParity() {
    }

    /**
     * Compares snapshot XML names and aliases with dispatch generation names.
     *
     * @param snapshot published descriptor snapshot
     * @param dispatchNames Core dispatch generation local names
     * @return ordered diagnostics; empty when both directions match
     */
    public static List<Diagnostic> compare(
            ImmutablePluginDescriptorRegistry.Snapshot snapshot,
            Set<String> dispatchNames) {
        Objects.requireNonNull(snapshot, "snapshot");
        Objects.requireNonNull(dispatchNames, "dispatchNames");

        List<Diagnostic> diagnostics = new ArrayList<>();
        Map<String, String> catalogOwners = new LinkedHashMap<>();
        for (PluginDescriptorProjection.ProjectedComponent component : snapshot.projection().components()) {
            recordName(catalogOwners, component.xmlName().localName(), component.pluginId(), diagnostics);
            for (PluginProviderDescriptor.XmlName alias : component.aliases()) {
                recordName(catalogOwners, alias.localName(), component.pluginId(), diagnostics);
            }
        }

        Set<String> catalogNames = catalogOwners.keySet();
        Set<String> registryNames = new TreeSet<>(dispatchNames);
        for (String name : registryNames) {
            if (!catalogNames.contains(name)) {
                diagnostics.add(new Diagnostic(
                        "MISSING_IN_CATALOG",
                        name,
                        "Dispatch name " + name + " is absent from the descriptor catalog"));
            }
        }
        for (String name : new TreeSet<>(catalogNames)) {
            if (!registryNames.contains(name)) {
                diagnostics.add(new Diagnostic(
                        "EXTRA_IN_CATALOG",
                        name,
                        "Catalog name " + name + " is absent from the dispatch generation"));
            }
        }

        diagnostics.sort(Comparator.comparing(Diagnostic::code)
                .thenComparing(Diagnostic::subject)
                .thenComparing(Diagnostic::message));
        return List.copyOf(diagnostics);
    }

    private static void recordName(
            Map<String, String> catalogOwners,
            String localName,
            String pluginId,
            List<Diagnostic> diagnostics) {
        String previous = catalogOwners.putIfAbsent(localName, pluginId);
        if (previous != null) {
            diagnostics.add(new Diagnostic(
                    "ALIAS_COLLISION",
                    localName,
                    "XML name " + localName + " is claimed by " + previous + " and " + pluginId));
        }
    }

    /**
     * One stable parity diagnostic.
     *
     * @param code stable diagnostic code
     * @param subject XML local name associated with the diagnostic
     * @param message human-readable explanation
     */
    public record Diagnostic(String code, String subject, String message) {
        /** Creates an immutable diagnostic. */
        public Diagnostic {
            code = Objects.requireNonNull(code, "code");
            subject = subject == null ? "" : subject;
            message = Objects.requireNonNull(message, "message");
        }
    }
}
