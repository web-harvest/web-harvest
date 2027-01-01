package com.example.webharvest.conformance;

import java.math.BigDecimal;
import java.util.Map;
import org.webharvest.plugin.spi.CancellationToken;
import org.webharvest.plugin.spi.DiagnosticSink;
import org.webharvest.plugin.spi.PluginConfiguration;
import org.webharvest.plugin.spi.PluginDiagnostic;
import org.webharvest.plugin.spi.PluginException;
import org.webharvest.plugin.spi.PluginHostContext;
import org.webharvest.plugin.spi.PluginInstance;
import org.webharvest.plugin.spi.PluginInvocation;
import org.webharvest.plugin.spi.PluginProvider;
import org.webharvest.plugin.spi.PluginResult;
import org.webharvest.plugin.spi.PluginValue;

/**
 * Compile-only example provider for the out-of-tree conformance fixture.
 * Imports only the public {@link PluginProvider} SPI and JDK types.
 */
public final class ExampleConformancePluginProvider implements PluginProvider {

    /** Documented provider identity; must match {@code META-INF/webharvest/providers.json}. */
    public static final String PROVIDER_ID = "com.example.webharvest.conformance";

    /**
     * {@inheritDoc}
     *
     * @return {@link #PROVIDER_ID}
     */
    @Override
    public String providerId() {
        return PROVIDER_ID;
    }

    /**
     * {@inheritDoc}
     *
     * @param context narrow host context granted to this provider
     */
    @Override
    public void prepare(PluginHostContext context) {
        context.diagnostics().report(new PluginDiagnostic(
                PluginDiagnostic.Level.INFO,
                "conformance.fixture.ready",
                "Out-of-tree conformance provider prepared"));
    }

    /**
     * {@inheritDoc}
     *
     * @param componentId stable logical component identity from the descriptor
     * @param context narrow host context granted to this provider
     * @return a fresh echo instance for compile-only conformance
     */
    @Override
    public PluginInstance create(String componentId, PluginHostContext context) {
        return new EchoInstance(context.diagnostics(), context.cancellation());
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public void close() {
        // Provider-level resources would be released after all instances retire.
    }

    /**
     * System property set to {@code true} when the echo instance class is loaded for execution.
     */
    public static final String ECHO_INSTANCE_INITIALIZED_PROPERTY =
            "wh.conformance.fixture.echoInstanceInitialized";

    private static final class EchoInstance implements PluginInstance {
        static {
            System.setProperty(ECHO_INSTANCE_INITIALIZED_PROPERTY, "true");
        }

        private final DiagnosticSink diagnostics;
        private final CancellationToken cancellation;
        private boolean initialized;

        private EchoInstance(DiagnosticSink diagnostics, CancellationToken cancellation) {
            this.diagnostics = diagnostics;
            this.cancellation = cancellation;
        }

        @Override
        public void initialize(PluginConfiguration configuration) {
            initialized = true;
        }

        @Override
        public PluginResult execute(PluginInvocation invocation) throws InterruptedException {
            if (!initialized) {
                throw new IllegalStateException("Instance has not been initialized");
            }
            cancellation.throwIfCancellationRequested();
            diagnostics.report(new PluginDiagnostic(
                    PluginDiagnostic.Level.INFO,
                    "conformance.fixture.executed",
                    "Out-of-tree conformance provider executed (compile-only phase)"));
            return new PluginResult(Map.of(
                    "echo", new PluginValue.Decimal(BigDecimal.ONE)));
        }

        @Override
        public void close() throws PluginException {
            initialized = false;
        }
    }
}