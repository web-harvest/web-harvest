package org.webharvest.plugin.spi;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * Immutable, implementation-independent description of one plugin capability.
 *
 * <p>The descriptor contains semantic identity and typed port declarations only.
 * It does not refer to plugin classes, provider instances, factories, or runtime
 * state. Identifier values are trimmed and otherwise preserved verbatim.</p>
 *
 * @param providerId stable identity of the contributing provider
 * @param pluginId stable logical identity of the plugin
 * @param capabilityId stable identity of this capability within the plugin
 * @param roleId opaque semantic role identifier
 * @param inputPorts declared input ports
 * @param outputPorts declared output ports
 */
public record PluginCapabilityDescriptor(
        String providerId,
        String pluginId,
        String capabilityId,
        String roleId,
        List<Port> inputPorts,
        List<Port> outputPorts) {

    /** Creates a validated immutable capability descriptor. */
    public PluginCapabilityDescriptor {
        providerId = required(providerId, "providerId");
        pluginId = required(pluginId, "pluginId");
        capabilityId = required(capabilityId, "capabilityId");
        roleId = required(roleId, "roleId");
        inputPorts = immutableSortedPorts(inputPorts, "inputPorts");
        outputPorts = immutableSortedPorts(outputPorts, "outputPorts");
    }

    /**
     * Typed semantic port declaration.
     *
     * @param portId stable identity of this port within its direction
     * @param valueTypeId opaque identifier of the value type accepted or produced
     * @param required whether a value must be supplied (for inputs) or produced (for outputs)
     * @param multiplicity whether the port carries one value or multiple values
     */
    public record Port(
            String portId,
            String valueTypeId,
            boolean required,
            Multiplicity multiplicity) {

        /** Creates a validated immutable port declaration. */
        public Port {
            portId = PluginCapabilityDescriptor.required(portId, "portId");
            valueTypeId = PluginCapabilityDescriptor.required(valueTypeId, "valueTypeId");
            multiplicity = Objects.requireNonNull(multiplicity, "multiplicity");
        }
    }

    /** Cardinality of values associated with a port. */
    public enum Multiplicity {
        /** The port carries at most one value. */
        SINGLE,
        /** The port may carry multiple values. */
        MULTIPLE
    }

    private static List<Port> immutableSortedPorts(List<Port> ports, String field) {
        Objects.requireNonNull(ports, field);
        List<Port> copy = new ArrayList<>(ports.size());
        Set<String> identities = new HashSet<>();
        for (Port port : ports) {
            Port nonNullPort = Objects.requireNonNull(port, field + " must not contain null");
            if (!identities.add(nonNullPort.portId())) {
                throw new IllegalArgumentException(field + " contains duplicate portId: "
                        + nonNullPort.portId());
            }
            copy.add(nonNullPort);
        }
        copy.sort(Comparator.comparing(Port::portId));
        return List.copyOf(copy);
    }

    private static String required(String value, String field) {
        Objects.requireNonNull(value, field);
        String normalized = value.trim();
        if (normalized.isEmpty()) {
            throw new IllegalArgumentException(field + " must not be blank");
        }
        return normalized;
    }
}
