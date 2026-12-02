package org.webharvest.definition;

import com.google.inject.Inject;
import com.google.inject.Provider;
import com.google.inject.Singleton;

/**
 * Default {@link ConfigFactory} that creates {@link XMLConfig} instances using
 * a provider-supplied {@link ConfigParser}.
 *
 * <p>It uses ordinary constructor invocation instead of Guice assisted injection,
 * avoiding the legacy assisted-inject path that produces runtime warnings on
 * newer Java versions.</p>
 */
@Singleton
public final class DefaultConfigFactory implements ConfigFactory {

    private final Provider<ConfigParser> configParserProvider;

    /**
     * Creates a factory backed by the runtime's configuration-parser provider.
     *
     * @param configParserProvider provider used to obtain a parser for each new configuration
     */
    @Inject
    public DefaultConfigFactory(final Provider<ConfigParser> configParserProvider) {
        this.configParserProvider = configParserProvider;
    }

    /**
     * Creates a lazily loaded XML configuration for the supplied source.
     *
     * @param source configuration resource to parse on demand
     * @return configuration backed by the supplied source and a provider-created parser
     * @throws IllegalArgumentException if the source or provider-created parser is {@code null}
     */
    @Override
    public Config create(final ConfigSource source) {
        ConfigParser parser = configParserProvider.get();
        return new XMLConfig(source, parser);
    }
}
