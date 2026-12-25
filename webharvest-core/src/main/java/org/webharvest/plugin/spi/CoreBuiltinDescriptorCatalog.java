package org.webharvest.plugin.spi;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Declarative built-in descriptor catalog for the Core XML mapping set.
 *
 * <p>The catalog is data-only. It does not register plugins or load implementation
 * classes. Core dispatch reads XML names and aliases from the published snapshot
 * of this catalog. XML names are local names because the current Core dispatcher
 * keys mappings by local name. Historical compatibility spellings are declared
 * as aliases, including {@code set-var}.</p>
 */
public final class CoreBuiltinDescriptorCatalog {

    /** Stable identity of the built-in Core provider. */
    public static final String PROVIDER_ID = "webharvest.core";

    /** Reviewed number of Core XML dispatch names, including aliases. */
    public static final int DISPATCH_NAME_COUNT = 49;

    private CoreBuiltinDescriptorCatalog() {
    }

    /**
     * Returns the immutable built-in Core provider descriptor.
     *
     * @return descriptor covering every current Core XML mapping and alias
     */
    public static PluginProviderDescriptor descriptor() {
        return new PluginProviderDescriptor(
                PROVIDER_ID,
                "2.3.1",
                "1",
                "1.0.0-preview",
                new PluginProviderDescriptor.VersionRange("2.3.1", ""),
                "webharvest-core",
                "builtin:webharvest-core",
                new PluginDescriptorProvenance(
                        PluginDescriptorProvenance.SourceKind.BUILT_IN, "webharvest-core"),
                null,
                components());
    }

    /**
     * Returns every XML local name declared by the catalog, including aliases.
     *
     * @return immutable set of dispatch names in catalog declaration order
     */
    public static Set<String> xmlLocalNames() {
        Set<String> names = new LinkedHashSet<>();
        for (PluginProviderDescriptor.Component component : descriptor().components()) {
            names.add(component.xmlName().localName());
            for (PluginProviderDescriptor.XmlName alias : component.aliases()) {
                names.add(alias.localName());
            }
        }
        return Set.copyOf(names);
    }

    private static List<PluginProviderDescriptor.Component> components() {
        List<PluginProviderDescriptor.Component> components = new ArrayList<>();
        components.add(component("core.body", "body", List.of("then")));
        components.add(component("core.call", "call", List.of()));
        components.add(component("core.call-param", "call-param", List.of()));
        components.add(component("core.case", "case", List.of()));
        components.add(component("core.catch", "catch", List.of()));
        components.add(component("core.constant", "constant", List.of()));
        components.add(component("core.def", "def", List.of("var-def")));
        components.add(component("core.get", "get", List.of("var")));
        components.add(component("core.else", "else", List.of()));
        components.add(component("core.empty", "empty", List.of()));
        components.add(component("core.exit", "exit", List.of()));
        components.add(component("core.file", "file", List.of()));
        components.add(component("core.function", "function", List.of()));
        components.add(component("core.html-to-xml", "html-to-xml", List.of()));
        components.add(component("core.http", "http", List.of()));
        components.add(component("core.http-header", "http-header", List.of()));
        components.add(component("core.http-param", "http-param", List.of()));
        components.add(component("core.if", "if", List.of()));
        components.add(component("core.include", "include", List.of()));
        components.add(component("core.json-to-xml", "json-to-xml", List.of()));
        components.add(component("core.loop", "loop", List.of()));
        components.add(component("core.regexp", "regexp", List.of()));
        components.add(component("core.regexp-pattern", "regexp-pattern", List.of()));
        components.add(component("core.regexp-result", "regexp-result", List.of()));
        components.add(component("core.regexp-source", "regexp-source", List.of()));
        components.add(component("core.return", "return", List.of()));
        components.add(component("core.script", "script", List.of()));
        components.add(component("core.list", "list", List.of()));
        components.add(component("core.log", "log", List.of()));
        components.add(component("core.value-of", "value-of", List.of()));
        components.add(component("core.xml", "xml", List.of()));
        components.add(component("core.set-var", "set-var", List.of("set")));
        components.add(component("core.sleep", "sleep", List.of()));
        components.add(component("core.stylesheet", "stylesheet", List.of()));
        components.add(component("core.template", "template", List.of()));
        components.add(component("core.text", "text", List.of()));
        components.add(component("core.tokenize", "tokenize", List.of()));
        components.add(component("core.try", "try", List.of()));
        components.add(component("core.while", "while", List.of()));
        components.add(component("core.xml-to-json", "xml-to-json", List.of()));
        components.add(component("core.xpath", "xpath", List.of()));
        components.add(component("core.xquery", "xquery", List.of()));
        components.add(component("core.xq-expression", "xq-expression", List.of()));
        components.add(component("core.xq-param", "xq-param", List.of()));
        components.add(component("core.xslt", "xslt", List.of()));
        return List.copyOf(components);
    }

    private static PluginProviderDescriptor.Component component(
            String pluginId, String localName, List<String> aliasLocalNames) {
        List<PluginProviderDescriptor.XmlName> aliases = new ArrayList<>();
        for (String alias : aliasLocalNames) {
            aliases.add(xmlName(alias));
        }
        return new PluginProviderDescriptor.Component(
                pluginId,
                pluginId + ".factory",
                xmlName(localName),
                List.copyOf(aliases),
                List.of(),
                List.of(),
                Set.of(),
                PluginProviderDescriptor.InvocationMode.SERIALIZED);
    }

    private static PluginProviderDescriptor.XmlName xmlName(String localName) {
        return new PluginProviderDescriptor.XmlName("", localName);
    }
}
