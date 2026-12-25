package org.webharvest.plugin.spi;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/**
 * Publishes immutable descriptor registry snapshots without loading provider classes.
 *
 * <p>This is an authoritative-registry slice for Issue #347. Publication
 * validates descriptor data, optionally evaluates host compatibility, and
 * projects metadata. It does not discover artifacts, construct providers,
 * or authorize execution. Built-in Core XML names are read from the published
 * snapshot; implementation class binding remains a separate Core concern.</p>
 *
 * <p>A failed candidate never replaces the last-known-good snapshot supplied by
 * the caller. There is no process-global mutable registry.</p>
 */
public final class ImmutablePluginDescriptorRegistry {

    private ImmutablePluginDescriptorRegistry() {
    }

    /**
     * Validates a candidate descriptor set and publishes a new snapshot, or
     * preserves {@code lastKnownGood} when the candidate fails closed.
     *
     * @param lastKnownGood previously published snapshot, or {@code null} when none exists
     * @param descriptors candidate provider descriptors
     * @param capabilities semantic capability declarations to attach
     * @param hostCompatibility optional explicit host compatibility policy; {@code null} skips version evaluation
     * @return publication result with the active snapshot and ordered diagnostics
     */
    public static Publication publish(
            Snapshot lastKnownGood,
            Collection<PluginProviderDescriptor> descriptors,
            Collection<PluginCapabilityDescriptor> capabilities,
            HostCompatibility hostCompatibility) {
        Objects.requireNonNull(descriptors, "descriptors");
        Objects.requireNonNull(capabilities, "capabilities");

        List<Diagnostic> diagnostics = new ArrayList<>();
        PluginProviderDescriptorValidator.ValidationResult validation =
                PluginProviderDescriptorValidator.validate(descriptors);
        for (PluginProviderDescriptorValidator.ValidationIssue issue : validation.issues()) {
            diagnostics.add(new Diagnostic(issue.code(), issue.subject(), issue.message()));
        }

        List<PluginProviderDescriptor> ordered = orderedDescriptors(descriptors, diagnostics);
        if (hostCompatibility != null) {
            evaluateCompatibility(ordered, hostCompatibility, diagnostics);
        }
        validateCapabilityBindings(ordered, capabilities, diagnostics);

        diagnostics.sort(Comparator.comparing(Diagnostic::code)
                .thenComparing(Diagnostic::subject)
                .thenComparing(Diagnostic::message));

        if (!diagnostics.isEmpty()) {
            return new Publication(false, lastKnownGood, List.copyOf(diagnostics));
        }

        PluginDescriptorProjection.Result projection =
                PluginDescriptorProjection.project(ordered, capabilities);
        Snapshot snapshot = Snapshot.create(ordered, projection);
        return new Publication(true, snapshot, List.of());
    }

    private static List<PluginProviderDescriptor> orderedDescriptors(
            Collection<PluginProviderDescriptor> descriptors,
            List<Diagnostic> diagnostics) {
        List<PluginProviderDescriptor> ordered = new ArrayList<>();
        for (PluginProviderDescriptor descriptor : descriptors) {
            if (descriptor == null) {
                continue;
            }
            ordered.add(descriptor);
        }
        ordered.sort(Comparator.comparing(PluginProviderDescriptor::providerId)
                .thenComparing(PluginProviderDescriptor::schemaDigest));
        return ordered;
    }

    private static void evaluateCompatibility(
            List<PluginProviderDescriptor> descriptors,
            HostCompatibility hostCompatibility,
            List<Diagnostic> diagnostics) {
        for (PluginProviderDescriptor descriptor : descriptors) {
            PluginDescriptorCompatibility.Result result = PluginDescriptorCompatibility.evaluate(
                    descriptor,
                    hostCompatibility.supportedDescriptorVersions(),
                    hostCompatibility.supportedSpiVersions(),
                    hostCompatibility.runningCoreVersion());
            if (!result.compatible()) {
                diagnostics.add(new Diagnostic(
                        result.failureCode().name(),
                        descriptor.providerId(),
                        result.diagnostic()));
            }
        }
    }

    private static void validateCapabilityBindings(
            List<PluginProviderDescriptor> descriptors,
            Collection<PluginCapabilityDescriptor> capabilities,
            List<Diagnostic> diagnostics) {
        Map<String, PluginProviderDescriptor.Component> components = new LinkedHashMap<>();
        for (PluginProviderDescriptor descriptor : descriptors) {
            for (PluginProviderDescriptor.Component component : descriptor.components()) {
                components.put(key(descriptor.providerId(), component.pluginId()), component);
            }
        }
        for (PluginCapabilityDescriptor capability : capabilities) {
            if (capability == null) {
                diagnostics.add(new Diagnostic(
                        "NULL_CAPABILITY", "", "Capability descriptor must not be null"));
                continue;
            }
            if (!components.containsKey(key(capability.providerId(), capability.pluginId()))) {
                diagnostics.add(new Diagnostic(
                        "UNBOUND_CAPABILITY",
                        capability.capabilityId(),
                        "Capability is not declared by provider "
                                + capability.providerId() + " plugin " + capability.pluginId()));
            }
        }
    }

    private static String key(String providerId, String pluginId) {
        return providerId + '\0' + pluginId;
    }

    /**
     * Explicit host compatibility inputs. There are no silent defaults.
     *
     * @param supportedDescriptorVersions host-supported descriptor-format range
     * @param supportedSpiVersions host-supported SPI range
     * @param runningCoreVersion current Core version
     */
    public record HostCompatibility(
            PluginSemanticVersionRange supportedDescriptorVersions,
            PluginSemanticVersionRange supportedSpiVersions,
            PluginSemanticVersion runningCoreVersion) {
        /** Creates an explicit host compatibility policy. */
        public HostCompatibility {
            Objects.requireNonNull(supportedDescriptorVersions, "supportedDescriptorVersions");
            Objects.requireNonNull(supportedSpiVersions, "supportedSpiVersions");
            Objects.requireNonNull(runningCoreVersion, "runningCoreVersion");
        }
    }

    /**
     * One stable publication diagnostic.
     *
     * @param code stable diagnostic code
     * @param subject logical identity associated with the diagnostic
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

    /**
     * Result of one candidate publication.
     *
     * @param accepted whether the candidate snapshot was published
     * @param snapshot active snapshot after this publication attempt; may be the last-known-good value
     * @param diagnostics ordered diagnostics; empty when {@code accepted} is true
     */
    public record Publication(boolean accepted, Snapshot snapshot, List<Diagnostic> diagnostics) {
        /**
         * Creates an immutable publication result.
         *
         * @throws IllegalArgumentException if the accepted flag and diagnostics disagree
         */
        public Publication {
            diagnostics = List.copyOf(Objects.requireNonNull(diagnostics, "diagnostics"));
            if (accepted && !diagnostics.isEmpty()) {
                throw new IllegalArgumentException("accepted publication must not include diagnostics");
            }
            if (!accepted && diagnostics.isEmpty()) {
                throw new IllegalArgumentException("rejected publication must include diagnostics");
            }
        }
    }

    /**
     * Immutable descriptor registry generation.
     *
     * @param generationId deterministic identity of this snapshot
     * @param providers provider descriptors in deterministic order
     * @param projection descriptor-only metadata and capability projection
     */
    public record Snapshot(
            String generationId,
            List<PluginProviderDescriptor> providers,
            PluginDescriptorProjection.Result projection) {
        /** Creates an immutable snapshot. */
        public Snapshot {
            generationId = Objects.requireNonNull(generationId, "generationId");
            providers = List.copyOf(Objects.requireNonNull(providers, "providers"));
            projection = Objects.requireNonNull(projection, "projection");
        }

        /**
         * Looks up a projected component by exact XML expanded name or alias.
         *
         * @param xmlName XML expanded name
         * @return matching projected component when present
         */
        public Optional<PluginDescriptorProjection.ProjectedComponent> findByXmlName(
                PluginProviderDescriptor.XmlName xmlName) {
            Objects.requireNonNull(xmlName, "xmlName");
            for (PluginDescriptorProjection.ProjectedComponent component : projection.components()) {
                if (xmlName.equals(component.xmlName()) || component.aliases().contains(xmlName)) {
                    return Optional.of(component);
                }
            }
            return Optional.empty();
        }

        private static Snapshot create(
                List<PluginProviderDescriptor> providers,
                PluginDescriptorProjection.Result projection) {
            return new Snapshot(generationId(providers), providers, projection);
        }

        private static String generationId(List<PluginProviderDescriptor> providers) {
            StringBuilder canonical = new StringBuilder();
            for (PluginProviderDescriptor provider : providers) {
                canonical.append(provider.providerId()).append('\n')
                        .append(provider.schemaDigest()).append('\n')
                        .append(provider.artifactDigest()).append('\n');
            }
            try {
                MessageDigest digest = MessageDigest.getInstance("SHA-256");
                byte[] hash = digest.digest(canonical.toString().getBytes(StandardCharsets.UTF_8));
                StringBuilder hex = new StringBuilder("sha256:");
                for (byte value : hash) {
                    hex.append(String.format("%02x", value));
                }
                return hex.toString();
            } catch (NoSuchAlgorithmException exception) {
                throw new IllegalStateException("SHA-256 is required", exception);
            }
        }
    }
}
