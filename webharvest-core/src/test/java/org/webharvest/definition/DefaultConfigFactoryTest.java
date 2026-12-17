package org.webharvest.definition;

import org.testng.annotations.Test;
import org.webharvest.exception.ParserException;
import org.webharvest.plugin.DefaultPluginConfiguration;
import org.webharvest.plugin.PluginConfiguration;

import java.io.IOException;
import java.io.Reader;
import java.io.StringReader;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.testng.Assert.assertSame;
import static org.testng.Assert.assertTrue;

public class DefaultConfigFactoryTest {

    private static class StubStreamingParser extends StreamingXmlParser {
        private final PluginConfigurationTree tree;
        private ConfigSource lastSource;

        private StubStreamingParser(PluginConfigurationTree tree) {
            this.tree = tree;
        }

        @Override
        public PluginConfigurationTree parseToTree(final ConfigSource source) throws ParserException {
            this.lastSource = source;
            return tree;
        }

        ConfigSource getLastSource() {
            return lastSource;
        }
    }

    private static class StringConfigSource implements ConfigSource {
        private final String xml;

        StringConfigSource(String xml) {
            this.xml = xml;
        }

        @Override
        public Reader getReader() {
            return new StringReader(xml);
        }

        @Override
        public Location getLocation() {
            return new Location() { };
        }

        @Override
        public ConfigSource include(Location location) throws IOException {
            throw new UnsupportedOperationException("include not supported in tests");
        }
    }

    @Test
    public void shouldUsePlainJavaSupplierAndObtainParserForEachConfiguration() {
        PluginConfiguration rootConfiguration = new DefaultPluginConfiguration(
                "config", "http://org.webharvest/schema/2.1/core", "config");
        PluginConfigurationTree tree = new PluginConfigurationTree(rootConfiguration, "config", Object.class);

        AtomicInteger parserCreations = new AtomicInteger();
        AtomicReference<StubStreamingParser> lastParser = new AtomicReference<>();
        DefaultConfigFactory factory = new DefaultConfigFactory(() -> {
            parserCreations.incrementAndGet();
            StubStreamingParser parser = new StubStreamingParser(tree);
            lastParser.set(parser);
            return parser;
        });

        ConfigSource firstSource = new StringConfigSource("<config/>");
        Config firstConfig = factory.create(firstSource);
        StubStreamingParser firstParser = lastParser.get();

        ConfigSource secondSource = new StringConfigSource("<config/>");
        Config secondConfig = factory.create(secondSource);
        StubStreamingParser secondParser = lastParser.get();

        assertTrue(firstConfig instanceof XMLConfig, "Factory should create XMLConfig instances");
        assertTrue(secondConfig instanceof XMLConfig, "Factory should create XMLConfig instances");
        assertTrue(firstParser != secondParser, "Each configuration must receive a fresh parser");
        assertTrue(parserCreations.get() == 2, "Supplier must be invoked once per configuration");
        assertSame(firstSource, firstConfig.getConfigSource(), "First config should retain its source");
        assertSame(secondSource, secondConfig.getConfigSource(), "Second config should retain its source");

        firstConfig.reload();
        secondConfig.reload();

        assertSame(tree, firstConfig.getConfigurationTree(), "First reload should use its parser");
        assertSame(tree, secondConfig.getConfigurationTree(), "Second reload should use its parser");
        assertSame(firstSource, firstParser.getLastSource(), "First parser should receive first source");
        assertSame(secondSource, secondParser.getLastSource(), "Second parser should receive second source");
    }
}
