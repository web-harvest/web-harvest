package org.webharvest.plugin.spi;

/**
 * Typed host-owned diagnostic capability. Implementations decide how
 * diagnostics are recorded, filtered and surfaced.
 */
@FunctionalInterface
public interface DiagnosticSink {

    /**
     * Reports one diagnostic to the host.
     *
     * @param diagnostic immutable diagnostic
     */
    void report(PluginDiagnostic diagnostic);
}
