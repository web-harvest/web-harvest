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
        Map<ExpandedName, List<String>> xmlOwners = new TreeMap<>();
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

                validateXmlName(component.xmlName(), component.pluginId(), "primary", issues);
                registerXmlName(xmlOwners, component.xmlName(), component.pluginId());
                for (PluginProviderDescriptor.XmlName alias : component.aliases()) {
                    validateXmlName(alias, component.pluginId(), "alias", issues);
                    registerXmlName(xmlOwners, alias, component.pluginId());
                }
                validateComposition(component, issues);
            }
        }

        reportXmlNameCollisions(xmlOwners, issues);
        reportMissingConstraintTargets(components, xmlOwners, issues);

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

    private static void validateComposition(
            PluginProviderDescriptor.Component component, List<ValidationIssue> issues) {
        PluginXmlCompositionConstraints constraints = component.xmlConstraints();
        for (PluginProviderDescriptor.XmlName name : constraints.requiredParents()) {
            validateXmlName(name, component.pluginId(), "required parent", issues);
        }
        for (PluginProviderDescriptor.XmlName name : constraints.allowedChildren()) {
            validateXmlName(name, component.pluginId(), "allowed child", issues);
        }
        for (PluginProviderDescriptor.XmlName name : constraints.requiredChildren()) {
            validateXmlName(name, component.pluginId(), "required child", issues);
        }
        if (constraints.bodyPolicy() == PluginXmlCompositionConstraints.BodyPolicy.FORBID_BODY
                && constraints.childPolicy() != PluginXmlCompositionConstraints.ChildPolicy.FORBID_CHILDREN
                && constraints.childPolicy() != PluginXmlCompositionConstraints.ChildPolicy.UNKNOWN) {
            issues.add(issue("BODY_CHILD_POLICY_CONFLICT", component.pluginId(),
                    "FORBID_BODY requires FORBID_CHILDREN or UNKNOWN child policy"));
        }
        if (constraints.bodyPolicy() == PluginXmlCompositionConstraints.BodyPolicy.TEXT_ONLY
                && constraints.childPolicy() == PluginXmlCompositionConstraints.ChildPolicy.ANY_CHILD) {
            issues.add(issue("BODY_CHILD_POLICY_CONFLICT", component.pluginId(),
                    "TEXT_ONLY body policy conflicts with ANY_CHILD"));
        }
    }

    private static void reportMissingConstraintTargets(
            Map<String, PluginProviderDescriptor.Component> components,
            Map<ExpandedName, List<String>> xmlOwners,
            List<ValidationIssue> issues) {
        for (PluginProviderDescriptor.Component component : components.values()) {
            PluginXmlCompositionConstraints constraints = component.xmlConstraints();
            reportMissingNames(component.pluginId(), "required parent",
                    constraints.requiredParents(), xmlOwners, issues);
            if (constraints.childPolicy() == PluginXmlCompositionConstraints.ChildPolicy.ALLOW_LIST) {
                reportMissingNames(component.pluginId(), "allowed child",
                        constraints.allowedChildren(), xmlOwners, issues);
            }
            reportMissingNames(component.pluginId(), "required child",
                    constraints.requiredChildren(), xmlOwners, issues);
        }
    }

    private static void reportMissingNames(
            String pluginId,
            String kind,
            List<PluginProviderDescriptor.XmlName> names,
            Map<ExpandedName, List<String>> xmlOwners,
            List<ValidationIssue> issues) {
        for (PluginProviderDescriptor.XmlName name : names) {
            ExpandedName key = new ExpandedName(name.namespaceUri(), name.localName());
            if (!xmlOwners.containsKey(key)) {
                issues.add(issue("MISSING_XML_CONSTRAINT_TARGET", pluginId,
                        "Plugin " + pluginId + " declares " + kind + " "
                                + key.displayName() + " that is not a declared plugin XML name"));
            }
        }
    }

    /**
     * Validates a local name against the XML 1.0 Fifth Edition NCName grammar.
     *
     * <p>The ranges below are the XML 1.0 Fifth Edition NameStartChar and NameChar
     * productions with colon excluded, as required for NCName. Iteration is by
     * Unicode code point so supplementary-plane names are handled correctly.</p>
     *
     * @param name expanded XML name to validate
     * @param pluginId logical plugin identity that owns the name
     * @param kind primary name or alias
     * @param issues diagnostics collected during validation
     */
    private static void validateXmlName(PluginProviderDescriptor.XmlName name,
            String pluginId, String kind, List<ValidationIssue> issues) {
        if (!isNcName(name.localName())) {
            issues.add(issue("INVALID_XML_LOCAL_NAME", pluginId,
                    "Plugin " + pluginId + " declares invalid " + kind
                            + " XML local name '" + name.localName()
                            + "'; expected an XML 1.0 Fifth Edition NCName"));
        }
    }

    /**
     * Returns whether a string is an XML 1.0 Fifth Edition NCName.
     *
     * @param value local name to validate
     * @return true when every Unicode code point is permitted by NCName
     */
    private static boolean isNcName(String value) {
        if (value == null || value.isEmpty()) {
            return false;
        }

        int offset = 0;
        int first = value.codePointAt(offset);
        if (!isNcNameStartChar(first)) {
            return false;
        }
        offset += Character.charCount(first);

        while (offset < value.length()) {
            int codePoint = value.codePointAt(offset);
            if (!isNcNameChar(codePoint)) {
                return false;
            }
            offset += Character.charCount(codePoint);
        }
        return true;
    }

    /**
     * XML 1.0 Fifth Edition NCNameStartChar (NameStartChar without colon).
     *
     * @param codePoint Unicode code point to test
     * @return true when the code point may start an NCName
     */
    private static boolean isNcNameStartChar(int codePoint) {
        return codePoint == 0x5F
                || codePoint >= 0x41 && codePoint <= 0x5A
                || codePoint >= 0x61 && codePoint <= 0x7A
                || codePoint >= 0xC0 && codePoint <= 0xD6
                || codePoint >= 0xD8 && codePoint <= 0xF6
                || codePoint >= 0xF8 && codePoint <= 0x2FF
                || codePoint >= 0x370 && codePoint <= 0x37D
                || codePoint >= 0x37F && codePoint <= 0x1FFF
                || codePoint >= 0x200C && codePoint <= 0x200D
                || codePoint >= 0x2070 && codePoint <= 0x218F
                || codePoint >= 0x2C00 && codePoint <= 0x2FEF
                || codePoint >= 0x3001 && codePoint <= 0xD7FF
                || codePoint >= 0xF900 && codePoint <= 0xFDCF
                || codePoint >= 0xFDF0 && codePoint <= 0xFFFD
                || codePoint >= 0x10000 && codePoint <= 0xEFFFF;
    }

    /**
     * XML 1.0 Fifth Edition NCNameChar (NameChar without colon).
     *
     * @param codePoint Unicode code point to test
     * @return true when the code point may occur after the first NCName character
     */
    private static boolean isNcNameChar(int codePoint) {
        return isNcNameStartChar(codePoint)
                || codePoint == 0x2D
                || codePoint == 0x2E
                || codePoint >= 0x30 && codePoint <= 0x39
                || codePoint == 0xB7
                || codePoint >= 0x300 && codePoint <= 0x36F
                || codePoint >= 0x203F && codePoint <= 0x2040;
    }

    /**
     * Registers one claim to an XML expanded name for later collision analysis.
     *
     * @param owners XML expanded-name ownership map
     * @param name XML expanded name to register
     * @param pluginId logical plugin identity claiming the name
     */
    private static void registerXmlName(Map<ExpandedName, List<String>> owners,
            PluginProviderDescriptor.XmlName name, String pluginId) {
        ExpandedName key = new ExpandedName(name.namespaceUri(), name.localName());
        owners.computeIfAbsent(key, ignored -> new ArrayList<>()).add(pluginId);
    }

    /**
     * Emits one stable diagnostic for every pair of claims to the same XML name.
     *
     * @param owners XML expanded names mapped to all claiming plugin identities
     * @param issues diagnostics collected during validation
     */
    private static void reportXmlNameCollisions(Map<ExpandedName, List<String>> owners,
            List<ValidationIssue> issues) {
        for (Map.Entry<ExpandedName, List<String>> entry : owners.entrySet()) {
            List<String> claimants = entry.getValue().stream().sorted().toList();
            String expandedName = entry.getKey().displayName();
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
     * Exact expanded-name identity. Namespace URI and local name are compared
     * independently and without normalization.
     */
    private record ExpandedName(String namespaceUri, String localName)
            implements Comparable<ExpandedName> {

        @Override
        public int compareTo(ExpandedName other) {
            int namespaceComparison = namespaceUri.compareTo(other.namespaceUri);
            return namespaceComparison != 0
                    ? namespaceComparison : localName.compareTo(other.localName);
        }

        private String displayName() {
            return "{" + namespaceUri + "}" + localName;
        }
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
