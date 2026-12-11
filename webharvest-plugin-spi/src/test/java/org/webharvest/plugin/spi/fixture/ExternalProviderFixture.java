package org.webharvest.plugin.spi.fixture;

import org.webharvest.plugin.spi.CancellationToken;
import org.webharvest.plugin.spi.DiagnosticSink;
import org.webharvest.plugin.spi.PluginConfiguration;
import org.webharvest.plugin.spi.PluginException;
import org.webharvest.plugin.spi.PluginHostContext;
import org.webharvest.plugin.spi.PluginInstance;
import org.webharvest.plugin.spi.PluginInvocation;
import org.webharvest.plugin.spi.PluginProvider;
import org.webharvest.plugin.spi.PluginResult;
import org.webharvest.plugin.spi.PluginValue;

/**
 * Compile-only example of an out-of-tree provider. It imports only the public
 * SPI and JDK types; it deliberately has no dependency on Core or test APIs.
 */
public final class ExternalProviderFixture implements PluginProvider {

    @Override
    public String providerId() {
        return "com.example.csv";
    }

    @Override
    public void prepare(PluginHostContext context) {
        context.diagnostics().report(new org.webharvest.plugin.spi.PluginDiagnostic(
                org.webharvest.plugin.spi.PluginDiagnostic.Level.INFO,
                "fixture.ready",
                "External provider prepared"));
    }

    @Override
    public PluginInstance create(String componentId, PluginHostContext context) {
        return new CsvInstance(context.diagnostics(), context.cancellation());
    }

    @Override
    public void close() {
        // Provider resources would be released here after all instances retire.
    }

    private static final class CsvInstance implements PluginInstance {
        private final DiagnosticSink diagnostics;
        private final CancellationToken cancellation;
        private boolean initialized;

        private CsvInstance(DiagnosticSink diagnostics, CancellationToken cancellation) {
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
            diagnostics.report(new org.webharvest.plugin.spi.PluginDiagnostic(
                    org.webharvest.plugin.spi.PluginDiagnostic.Level.INFO,
                    "fixture.executed",
                    "External provider fixture executed"));
            return new PluginResult(java.util.Map.of(
                    "rows", new PluginValue.Decimal(java.math.BigDecimal.ZERO)));
        }

        @Override
        public void close() throws PluginException {
            initialized = false;
        }
    }
}
