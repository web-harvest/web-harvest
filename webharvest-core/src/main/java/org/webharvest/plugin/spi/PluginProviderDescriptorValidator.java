package org.webharvest.plugin.spi;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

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
     */
    public static ValidationResult validate(Collection<PluginProviderDescriptor> descriptors) {
        if (descriptors == null) {
            throw new NullPointerException("descriptors");
        }

        List<ValidationIssue> issues = new ArrayList<>();
        Map<String, PluginProviderDescriptor> providers = new TreeMap<>();
        Map<String, PluginProviderDescriptor.Component> components = new TreeMap<>();
        Map<String, String> xmlOwners = new TreeMap<>();
        Map<String, List<String>> dependencies = new TreeMap<>();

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
                dependencies.putIfAbsent(component.pluginId(), component.dependencies());
                registerXmlName(xmlOwners, component.xmlName(), component.pluginId(), issues);
                for (PluginProviderDescriptor.XmlName alias : component.aliases()) {
                    registerXmlName(xmlOwners, alias, component.pluginId(), issues);
                }
            }
        }

        for (Map.Entry<String, List<String>> entry : dependencies.entrySet()) {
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

    private static void registerXmlName(Map<String, String> owners,
            PluginProviderDescriptor.XmlName name, String pluginId,
            List<ValidationIssue> issues) {
        String key = name.namespaceUri() + "\u0000" + name.localName();
        String previousOwner = owners.putIfAbsent(key, pluginId);
        if (previousOwner != null) {
            String first = previousOwner.compareTo(pluginId) <= 0 ? previousOwner : pluginId;
            String second = previousOwner.compareTo(pluginId) <= 0 ? pluginId : previousOwner;
            issues.add(issue("XML_NAME_COLLISION", second,
                    "XML name " + display(name) + " is shared by " + first + " and " + second));
        }
    }

    private static String display(PluginProviderDescriptor.XmlName name) {
        return "{" + name.namespaceUri() + "}" + name.localName();
    }

    private static void detectCycles(Map<String, List<String>> dependencies,
            List<ValidationIssue> issues) {
        Set<String> visited = new HashSet<>();
        Set<String> active = new HashSet<>();
        Set<String> reported = new HashSet<>();
        for (String pluginId : dependencies.keySet()) {
            visit(pluginId, dependencies, visited, active, reported, issues);
        }
    }

    private static void visit(String pluginId, Map<String, List<String>> dependencies,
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
        for (String dependency : dependencies.getOrDefault(pluginId, List.of())) {
            if (dependencies.containsKey(dependency)) {
                visit(dependency, dependencies, visited, active, reported, issues);
            }
        }
        active.remove(pluginId);
        visited.add(pluginId);
    }

    private static ValidationIssue issue(String code, String subject, String message) {
        return new ValidationIssue(code, subject, message);
    }

    /** One stable validation diagnostic. */
    public record ValidationIssue(String code, String subject, String message) {
    }

    /** Immutable descriptor validation outcome. */
    public record ValidationResult(List<ValidationIssue> issues) {
        /** Creates an immutable result. */
        public ValidationResult {
            issues = List.copyOf(issues);
        }

        /** Returns whether the supplied descriptors satisfy this validator. */
        public boolean isValid() {
            return issues.isEmpty();
        }
    }
}
