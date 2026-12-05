package org.webharvest.plugin.spi;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

/**
 * Deterministic validation for immutable provider contribution descriptors.
 *
 * <p>Validation examines descriptor data only. It never resolves factory IDs,
 * loads provider classes, or invokes provider code.</p>
 */
public final class PluginProviderDescriptorValidator {

    private PluginProviderDescriptorValidator() {
    }

    /**
     * Validates provider and component identities, XML names, dependencies, and cycles.
     *
     * @param descriptors provider descriptors to validate
     * @return immutable result with stable issue ordering
     * @throws NullPointerException if the descriptor collection is null
     */
    public static ValidationResult validate(Collection<PluginProviderDescriptor> descriptors) {
        if (descriptors == null) {
            throw new NullPointerException("descriptors");
        }

        List<ValidationIssue> issues = new ArrayList<>();
        Map<String, PluginProviderDescriptor> providers = new TreeMap<>();
        Map<String, PluginProviderDescriptor.Component> components = new TreeMap<>();
        Map<String, String> xmlOwners = new TreeMap<>();
        Map<String, Set<String>> dependencies = new TreeMap<>();

        for (PluginProviderDescriptor descriptor : descriptors) {
            if (descriptor == null) {
                issues.add(issue("NULL_DESCRIPTOR", "", "Provider descriptor must not be null"));
                continue;
            }
            PluginProviderDescriptor previousProvider = providers.putIfAbsent(
                    descriptor.providerId(), descriptor);
            if (previousProvider != null) {
                issues.add(issue("DUPLICATE_PROVIDER_ID", descriptor.providerId(),
                        "Provider identity is declared more than once"));
            }

            for (PluginProviderDescriptor.Component component : descriptor.components()) {
                PluginProviderDescriptor.Component previous = components.putIfAbsent(
                        component.pluginId(), component);
                if (previous != null) {
                    issues.add(issue("DUPLICATE_PLUGIN_ID", component.pluginId(),
                            "Logical plugin identity is declared more than once"));
                }
                dependencies.computeIfAbsent(component.pluginId(), key -> new TreeSet<>())
                        .addAll(component.dependencies());
                registerXmlName(xmlOwners, component.xmlName(), component.pluginId(), issues);
                for (PluginProviderDescriptor.XmlName alias : component.aliases()) {
                    registerXmlName(xmlOwners, alias, component.pluginId(), issues);
                }
            }
        }

        reportXmlNameCollisions(xmlOwners, issues);

        for (Map.Entry<String, Set<String>> entry : dependencies.entrySet()) {
            for (String dependency : entry.getValue()) {
                if (!components.containsKey(dependency)) {
                    issues.add(issue("MISSING_DEPENDENCY", entry.getKey(),
                            "Required plugin is not present: " + dependency));
                }
            }
        }

        detectCycles(dependencies, issues);
        issues.sort(Comparator.comparing(ValidationIssue::code)
                .thenComparing(ValidationIssue::subject)
                .thenComparing(ValidationIssue::message));
        return new ValidationResult(issues);
    }

    /**
     * Registers an XML name and records any collision with an existing owner.
     *
     * @param owners XML expanded-name ownership map
     * @param name XML expanded name to register
     * @param pluginId logical plugin identity claiming the name
     * @param issues diagnostics collected during validation
     */
    private static void registerXmlName(Map<String, List<String>> owners,
            PluginProviderDescriptor.XmlName name, String pluginId,
            List<ValidationIssue> issues) {
        String key = name.namespaceUri() + "\u0000" + name.localName();
        owners.computeIfAbsent(key, ignored -> new ArrayList<>()).add(pluginId);
    }

    /**
     * Emits one stable diagnostic for every pair of claims to the same XML name.
     *
     * @param owners XML expanded names mapped to all claiming plugin identities
     * @param issues diagnostics collected during validation
     */
    private static void reportXmlNameCollisions(Map<String, List<String>> owners,
            List<ValidationIssue> issues) {
        for (Map.Entry<String, List<String>> entry : owners.entrySet()) {
            List<String> claimants = entry.getValue().stream().sorted().toList();
            int separator = entry.getKey().indexOf('\u0000');
            String expandedName = "{" + entry.getKey().substring(0, separator) + "}"
                    + entry.getKey().substring(separator + 1);
            for (int firstIndex = 0; firstIndex < claimants.size(); firstIndex++) {
                for (int secondIndex = firstIndex + 1; secondIndex < claimants.size(); secondIndex++) {
                    String first = claimants.get(firstIndex);
                    String second = claimants.get(secondIndex);
                    String message = first.equals(second)
                            ? "XML name " + expandedName + " is declared more than once by " + first
                            : "XML name " + expandedName + " is shared by " + first + " and " + second;
                    issues.add(issue("XML_NAME_COLLISION", second, message));
                }
            }
        }
    }

    /**
     * Detects cycles in the declared logical plugin dependency graph.
     *
     * @param dependencies plugin IDs mapped to their required plugin IDs
     * @param issues diagnostics collected during validation
     */
    private static void detectCycles(Map<String, Set<String>> dependencies,
            List<ValidationIssue> issues) {
        Set<String> visited = new HashSet<>();
        Set<String> active = new HashSet<>();
        Set<String> reported = new HashSet<>();
        for (String pluginId : dependencies.keySet()) {
            visit(pluginId, dependencies, visited, active, reported, issues);
        }
    }

    /**
     * Performs depth-first traversal for dependency-cycle detection.
     *
     * @param pluginId current logical plugin identity
     * @param dependencies plugin IDs mapped to their required plugin IDs
     * @param visited fully processed plugin IDs
     * @param active plugin IDs on the current traversal path
     * @param reported cycle identities already reported
     * @param issues diagnostics collected during validation
     */
    private static void visit(String pluginId, Map<String, Set<String>> dependencies,
            Set<String> visited, Set<String> active, Set<String> reported,
            List<ValidationIssue> issues) {
        if (visited.contains(pluginId)) {
            return;
        }
        if (!active.add(pluginId)) {
            if (reported.add(pluginId)) {
                issues.add(issue("DEPENDENCY_CYCLE", pluginId,
                        "Plugin dependency graph contains a cycle"));
            }
            return;
        }
        for (String dependency : dependencies.getOrDefault(pluginId, Set.of())) {
            if (dependencies.containsKey(dependency)) {
                visit(dependency, dependencies, visited, active, reported, issues);
            }
        }
        active.remove(pluginId);
        visited.add(pluginId);
    }

    /**
     * Creates one validation diagnostic.
     *
     * @param code stable diagnostic code
     * @param subject logical identity associated with the diagnostic
     * @param message human-readable explanation
     * @return immutable diagnostic value
     */
    private static ValidationIssue issue(String code, String subject, String message) {
        return new ValidationIssue(code, subject, message);
    }

    /**
     * One stable validation diagnostic.
     *
     * @param code stable diagnostic code
     * @param subject logical identity associated with the diagnostic
     * @param message human-readable explanation
     */
    public record ValidationIssue(String code, String subject, String message) {
    }

    /**
     * Immutable descriptor validation outcome.
     *
     * @param issues ordered validation diagnostics
     */
    public record ValidationResult(List<ValidationIssue> issues) {
        /** Creates an immutable result. */
        public ValidationResult {
            issues = List.copyOf(issues);
        }

        /**
         * Returns whether the supplied descriptors satisfy this validator.
         *
         * @return true when no validation issues were found
         */
        public boolean isValid() {
            return issues.isEmpty();
        }
    }
}
