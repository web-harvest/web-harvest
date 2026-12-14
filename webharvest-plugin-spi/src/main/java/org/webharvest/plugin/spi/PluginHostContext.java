package org.webharvest.plugin.spi;

import java.util.Objects;

/**
 * Narrow host-provided context. It deliberately exposes no service locator,
 * dependency-injection container, Core runtime object, permission registry or
 * arbitrary service map.
 *
 * <p>Only diagnostics and cooperative cancellation are part of this preview
 * API. Additional host capabilities require a separately reviewed SPI
 * extension; permission identifiers/scopes and resource budgets are outside
 * this module's scope.</p>
 *
 * @param diagnostics host-owned diagnostic sink
 * @param cancellation invocation cancellation signal
 */
public record PluginHostContext(
        DiagnosticSink diagnostics,
        CancellationToken cancellation) {

    /**
     * Validates the typed host hooks.
     *
     * @param diagnostics host-owned diagnostic sink
     * @param cancellation invocation cancellation signal
     */
    public PluginHostContext {
        Objects.requireNonNull(diagnostics, "diagnostics");
        Objects.requireNonNull(cancellation, "cancellation");
    }
}
