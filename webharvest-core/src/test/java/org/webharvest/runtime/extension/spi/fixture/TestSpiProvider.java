package org.webharvest.runtime.extension.spi.fixture;

import java.math.BigDecimal;
import java.util.Map;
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

/** Minimal {@link PluginProvider} packaged into SPI test JARs. */
public final class TestSpiProvider implements PluginProvider {

    /** Matches {@code TestSpiExtensionJarBuilder#PROVIDER_ID}. */
    public static final String PROVIDER_ID = "com.example.csv";

    @Override
    public String providerId() {
        return PROVIDER_ID;
    }

    @Override
    public void prepare(PluginHostContext context) {
        // no-op for unit tests
    }

    @Override
    public PluginInstance create(String componentId, PluginHostContext context) {
        return new TestInstance(context.diagnostics(), context.cancellation());
    }

    @Override
    public void close() {
        // no-op
    }

    private static final class TestInstance implements PluginInstance {
        private final DiagnosticSink diagnostics;
        private final CancellationToken cancellation;
        private boolean initialized;

        private TestInstance(DiagnosticSink diagnostics, CancellationToken cancellation) {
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
            return new PluginResult(Map.of(
                    "rows", new PluginValue.Decimal(BigDecimal.ONE)));
        }

        @Override
        public void close() throws PluginException {
            initialized = false;
        }
    }
}