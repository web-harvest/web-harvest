package org.webharvest.runtime.extension.spi.fixture;

import java.util.concurrent.atomic.AtomicBoolean;
import org.webharvest.plugin.spi.PluginHostContext;
import org.webharvest.plugin.spi.PluginInstance;
import org.webharvest.plugin.spi.PluginProvider;

/** Alternate SPI provider used to prove verified-byte class loading ignores swapped store files. */
public final class AlternateMarkerSpiProvider implements PluginProvider {

    /** Set to {@code true} when this class is initialized in the extension class loader. */
    public static final AtomicBoolean CLASS_INITIALIZED = new AtomicBoolean(false);

    static {
        CLASS_INITIALIZED.set(true);
    }

    /** Provider id for alternate JAR fixtures. */
    public static final String PROVIDER_ID = TestSpiProvider.PROVIDER_ID;

    @Override
    public String providerId() {
        return PROVIDER_ID;
    }

    @Override
    public void prepare(PluginHostContext context) {
        // no-op
    }

    @Override
    public PluginInstance create(String componentId, PluginHostContext context) {
        throw new UnsupportedOperationException("alternate marker provider must not execute");
    }

    @Override
    public void close() {
        // no-op
    }
}