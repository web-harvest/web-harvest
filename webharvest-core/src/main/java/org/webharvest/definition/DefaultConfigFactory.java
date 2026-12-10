package org.webharvest.definition;

import java.util.function.Supplier;

/**
 * Default {@link ConfigFactory} that creates {@link XMLConfig} instances using
 * a supplier-provided {@link ConfigParser}.
 *
 * <p>The factory uses only the Java functional API; host containers may adapt
 * their own provider abstractions at the composition boundary.</p>
 */
public final class DefaultConfigFactory implements ConfigFactory {

    private final Supplier<ConfigParser> configParserSupplier;

    /**
     * Creates a factory backed by the runtime's configuration-parser supplier.
     *
     * @param configParserSupplier supplier used to obtain a parser for each new configuration
     */
    public DefaultConfigFactory(final Supplier<ConfigParser> configParserSupplier) {
        this.configParserSupplier = configParserSupplier;
    }

    /**
     * Creates a lazily loaded XML configuration for the supplied source.
     *
     * @param source configuration resource to parse on demand
     * @return configuration backed by the supplied source and a supplier-created parser
     * @throws IllegalArgumentException if the source or supplied parser is {@code null}
     */
    @Override
    public Config create(final ConfigSource source) {
        ConfigParser parser = configParserSupplier.get();
        return new XMLConfig(source, parser);
    }
}
