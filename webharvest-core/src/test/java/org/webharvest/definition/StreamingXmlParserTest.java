/*
 * Copyright (c) 2006-2025 the original author or authors.
 */

package org.webharvest.definition;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;

import com.google.inject.Guice;
import com.google.inject.Injector;
import org.testng.annotations.BeforeMethod;
import org.webharvest.WHConstants;
import org.testng.annotations.Test;
import org.webharvest.definition.BufferConfigSource;
import org.webharvest.definition.ConfigSource;
// REMOVED in v2.2.x - old architecture classes no longer exist
// import org.webharvest.definition.DefinitionResolver;
import org.webharvest.ioc.ScraperModule;
import org.webharvest.plugin.PluginConfiguration;

import static org.testng.Assert.*;

/**
 * POC test for new StreamingXmlParser (v3.0 architecture).
 * 
 * PURPOSE: Prove that we can parse XML directly to PluginConfiguration without *Def layer.
 * 
 * @author Web-Harvest Team
 * @since 3.0.0
 *
 * <p>Historical XML compatibility matrix (fixture -> coverage -> disposition):</p>
 * <table>
 *   <tr><th>Fixture</th><th>Version / namespace</th><th>Semantic coverage</th><th>Test / result</th></tr>
 *   <tr><td>v1.0/namespace-less.xml</td><td>1.0, absent namespace</td><td>legacy default namespace</td><td>testVersionedHistoricalNamespaceFixtures — PASS</td></tr>
 *   <tr><td>v1.0/canonical-namespace.xml</td><td>1.0 canonical URI</td><td>legacy namespace</td><td>testVersionedHistoricalNamespaceFixtures — PASS</td></tr>
 *   <tr><td>v1.0/sourceforge-alias.xml</td><td>1.0 declared alias</td><td>normalized legacy namespace</td><td>testVersionedHistoricalNamespaceFixtures — PASS</td></tr>
 *   <tr><td>v1.0/wh-core-xsd-alias.xml</td><td>1.0 declared alias</td><td>normalized canonical namespace; plain-Java execution equivalence</td><td>testVersionedHistoricalNamespaceFixtures + executesWhCoreXsdAliasWithCanonicalXml10VariableSemanticsWithoutAnIoCContainer — PASS</td></tr>
 *   <tr><td>v1.0/variables-and-wrappers.xml</td><td>1.0</td><td>var-def/name, var/name, then/body, nested try/catch</td><td>testParsesLegacyVariableAliasesAndHistoricalWrappersFromFixture — PASS</td></tr>
 *   <tr><td>v1.0/execution.xml</td><td>1.0</td><td>legacy variable declaration/reference</td><td>PlainJavaHistoricalXmlExecutionTest — PASS</td></tr>
 *   <tr><td>v2.0/variables-set-var.xml</td><td>2.0</td><td>def/get and historical set-var</td><td>parser + plain-Java execution tests — PASS</td></tr>
 *   <tr><td>v2.1/variables.xml</td><td>2.1</td><td>def/get</td><td>plain-Java execution test — PASS</td></tr>
 *   <tr><td>v2.1/namespaced-attributes.xml</td><td>2.1</td><td>same local attribute name in two namespaces</td><td>characterization test — KNOWN GAP: namespace identity is collapsed</td></tr>
 *   <tr><td>v2.1/mixed-text.xml</td><td>2.1</td><td>mixed direct text, nested element and outer whitespace</td><td>StreamingXmlParserTextContentTest — PASS</td></tr>
 * </table>
 * <p>Oldest supported historical format: UNKNOWN; current repository evidence establishes 1.0 coverage but not the original minimum supported release.</p>
 */
public class StreamingXmlParserTest {

    private StreamingXmlParser parser;
    // REMOVED in v2.2.x - ConfigurableResolver no longer exists
    // private org.webharvest.definition.ConfigurableResolver resolver;

    @BeforeMethod
    public void setUp() {
        // v2.2.x ULTRA-LEAN: StreamingXmlParser no longer needs resolver
        // Injector injector = Guice.createInjector(new ScraperModule("."));
        // resolver = injector.getInstance(DefinitionResolver.class);
        parser = new StreamingXmlParser();
    }

    /**
     * TEST 1: Parse simple HTTP configuration
     * PROVES: Can create PluginConfiguration directly from XML (no HttpDef!)
     */
    @Test(groups = {"unit", "v3", "parser"})
    public void testParseSimpleHttpConfig() throws Exception {
        System.out.println("\n### v3.0 Parser POC: Simple HTTP config ###");
        
        String xml = "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n" +
            "<config xmlns=\"http://org.webharvest/schema/2.1/core\">\n" +
            "    <http url=\"http://example.com\" method=\"GET\"/>\n" +
            "</config>";
        
        ConfigSource source = new BufferConfigSource(xml);
        
        // Parse using NEW parser (no *Def!)
        PluginConfigurationTree tree = parser.parseToTree(source);
        
        // Verify
        assertNotNull(tree, "Should parse successfully");
        assertEquals(tree.getPluginElementName(), "config", "Root should be 'config'");
        assertTrue(tree.hasChildren(), "Should have children");
        assertEquals(tree.getChildCount(), 1, "Should have 1 child (http)");
        
        // Check HTTP child
        PluginConfigurationTree httpTree = tree.getChildren().get(0);
        assertEquals(httpTree.getPluginElementName(), "http", "Child should be 'http'");
        
        PluginConfiguration httpConfig = httpTree.getConfiguration();
        assertEquals(httpConfig.getProperty("url"), "http://example.com", "URL should be preserved");
        assertEquals(httpConfig.getProperty("method"), "GET", "Method should be preserved");
        
        System.out.println("✅ SUCCESS: Parsed without creating HttpDef!");
        System.out.println("   Direct: XML → PluginConfiguration");
        System.out.println("   Properties: " + httpConfig.getAllProperties().size());
    }

    /**
     * TEST 2: Parse nested configuration (http with xpath child)
     * PROVES: Can handle nested elements without *Def tree
     */
    @Test(groups = {"unit", "v3", "parser"})
    public void testParseNestedConfig() throws Exception {
        System.out.println("\n### v3.0 Parser POC: Nested config (http + xpath) ###");
        
        String xml = "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n" +
            "<config xmlns=\"http://org.webharvest/schema/2.1/core\">\n" +
            "    <http url=\"http://example.com\">\n" +
            "        <xpath expression=\"//title\"/>\n" +
            "    </http>\n" +
            "</config>";
        
        ConfigSource source = new BufferConfigSource(xml);
        PluginConfigurationTree tree = parser.parseToTree(source);
        
        // Verify structure
        assertNotNull(tree);
        assertEquals(tree.getChildCount(), 1);
        
        PluginConfigurationTree httpTree = tree.getChildren().get(0);
        assertEquals(httpTree.getPluginElementName(), "http");
        assertTrue(httpTree.hasChildren(), "HTTP should have XPath child");
        
        PluginConfigurationTree xpathTree = httpTree.getChildren().get(0);
        assertEquals(xpathTree.getPluginElementName(), "xpath", "Nested element should be xpath");
        assertEquals(xpathTree.getConfiguration().getProperty("expression"), "//title");
        
        System.out.println("✅ SUCCESS: Nested elements parsed correctly!");
        System.out.println("   Tree: config → http → xpath");
        System.out.println("   NO *Def objects created!");
    }

    /**
     * TEST 3: Parse config with multiple elements
     * PROVES: Can handle multiple sibling elements
     */
    @Test(groups = {"unit", "v3", "parser"})
    public void testParseMultipleElements() throws Exception {
        System.out.println("\n### v3.0 Parser POC: Multiple elements ###");
        
        String xml = "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n" +
            "<config xmlns=\"http://org.webharvest/schema/2.1/core\">\n" +
            "    <def var=\"url\"><constant>http://example.com</constant></def>\n" +
            "    <http url=\"${url}\"/>\n" +
            "    <file action=\"write\" path=\"output.txt\"/>\n" +
            "</config>";
        
        ConfigSource source = new BufferConfigSource(xml);
        PluginConfigurationTree tree = parser.parseToTree(source);
        
        assertEquals(tree.getChildCount(), 3, "Should have 3 children");
        
        // Element name should be "def" (element name, not display name)
        assertEquals(tree.getChildren().get(0).getPluginElementName(), "def");
        assertEquals(tree.getChildren().get(1).getPluginElementName(), "http");
        assertEquals(tree.getChildren().get(2).getPluginElementName(), "file");
        
        System.out.println("✅ SUCCESS: Multiple elements parsed!");
        System.out.println("   Parsed: def, http, file");
    }

    /**
     * TEST 4: Parse with text content
     * PROVES: Can handle element text content
     */
    @Test(groups = {"unit", "v3", "parser"})
    public void testParseWithTextContent() throws Exception {
        System.out.println("\n### v3.0 Parser POC: Text content ###");
        
        String xml = "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n" +
            "<config xmlns=\"http://org.webharvest/schema/2.1/core\">\n" +
            "    <constant>Hello World</constant>\n" +
            "</config>";
        
        ConfigSource source = new BufferConfigSource(xml);
        PluginConfigurationTree tree = parser.parseToTree(source);
        
        assertEquals(tree.getChildCount(), 1);
        PluginConfigurationTree constantTree = tree.getChildren().get(0);
        
        // Text content should be stored in configuration
        PluginConfiguration config = constantTree.getConfiguration();
        String textContent = config.getProperty("_textContent");
        assertNotNull(textContent, "Text content should be stored");
        assertEquals(textContent, "Hello World");
        
        System.out.println("✅ SUCCESS: Text content preserved!");
        System.out.println("   Content: " + textContent);
    }

    /**
     * TEST 5: Performance comparison hint
     */
    @Test(groups = {"unit", "v3", "parser"})
    public void testParserPerformanceHint() {
        System.out.println("\n### v3.0 Parser Performance ###");
        System.out.println("NEW parser creates:");
        System.out.println("  - PluginConfigurationTree (simple POJO)");
        System.out.println("  - PluginConfiguration (already exists)");
        System.out.println("  - NO *Def objects (eliminates 30+ classes)");
        System.out.println("");
        System.out.println("OLD parser creates:");
        System.out.println("  - XmlNode tree");
        System.out.println("  - *Def objects (HttpDef, XPathDef, etc.)");
        System.out.println("  - Then PluginConfiguration");
        System.out.println("");
        System.out.println("✅ NEW parser: Fewer objects = Better performance!");
    }
    /**
     * Characterizes the exact XML tree used by the documented Loop source/body form.
     * The parser must preserve these as ordinary child configurations; Loop runtime
     * interpretation is tested separately from XML parsing.
     */
    @Test(groups = {"unit", "v3", "parser", "loop-contract"})
    public void testParseLoopListSourceAndBodyAsDistinctChildren() throws Exception {
        String xml = "<config xmlns=\"http://org.webharvest/schema/2.1/core\">"
            + "<def var=\"items\">one,two</def>"
            + "<loop items=\"${items}\" delimiter=\",\">"
            + "  <list><get var=\"items\"/></list>"
            + "  <body><template>Item: ${item}</template></body>"
            + "</loop>"
            + "</config>";

        PluginConfigurationTree tree = parser.parseToTree(new BufferConfigSource(xml));

        assertEquals(tree.getChildCount(), 2);
        PluginConfiguration loop = tree.getChildren().get(1).getConfiguration();

        assertEquals(loop.getProperty("items"), "${items}",
            "XML attribute values must remain raw at the parser/configuration boundary");
        assertEquals(loop.getProperty("delimiter"), ",");
        assertEquals(loop.getChildren().size(), 2,
            "The list source and body wrapper must remain separate direct children");

        PluginConfiguration source = loop.getChildren().get(0);
        PluginConfiguration body = loop.getChildren().get(1);

        assertEquals(source.getElementName(), "list");
        assertEquals(source.getChildren().size(), 1);
        assertEquals(source.getChildren().get(0).getElementName(), "get");

        assertEquals(body.getElementName(), "body");
        assertEquals(body.getChildren().size(), 1);
        assertEquals(body.getChildren().get(0).getElementName(), "template");
    }

    /**
     * Preserves historical 1.0 branch and body wrappers for runtime dispatch.
     */
    @Test(groups = {"unit", "v3", "parser", "xml-compatibility"})
    public void testParseHistoricalIfThenAndTryBodyWrappers() throws Exception {
        String xml = "<config xmlns=\"http://web-harvest.sourceforge.net/schema/1.0/config\">"
            + "<if condition=\"true\"><then><text>selected</text></then></if>"
            + "<try><body><text>guarded</text></body><catch><text>recovered</text></catch></try>"
            + "</config>";

        PluginConfigurationTree tree = parser.parseToTree(new BufferConfigSource(xml));

        assertEquals(tree.getChildCount(), 2);
        PluginConfiguration conditional = tree.getChildren().get(0).getConfiguration();
        assertEquals(conditional.getElementName(), "if");
        assertEquals(conditional.getChildren().get(0).getElementName(), "then");
        assertEquals(conditional.getChildren().get(0).getChildren().get(0).getElementName(), "text");

        PluginConfiguration guarded = tree.getChildren().get(1).getConfiguration();
        assertEquals(guarded.getElementName(), "try");
        assertEquals(guarded.getChildren().get(0).getElementName(), "body");
        assertEquals(guarded.getChildren().get(0).getChildren().get(0).getElementName(), "text");
        assertEquals(guarded.getChildren().get(1).getElementName(), "catch");
    }
    /**
     * Preserves historical and current variable element spellings and their attributes.
     */
    @Test(groups = {"unit", "v3", "parser", "xml-compatibility"})
    public void testParseHistoricalVariableElementSpellings() throws Exception {
        String xml = "<config xmlns=\"http://web-harvest.sourceforge.net/schema/1.0/config\">"
            + "<var-def name=\"legacy\"/>"
            + "<var name=\"legacy\"/>"
            + "<var-def xmlns=\"http://org.webharvest/schema/2.1/core\" var=\"modern\"/>"
            + "<var xmlns=\"http://org.webharvest/schema/2.1/core\" var=\"modern\"/>"
            + "<set xmlns=\"http://web-harvest.sourceforge.net/schema/2.0/core\" var=\"modern\"/>"
            + "</config>";

        PluginConfigurationTree tree = parser.parseToTree(new BufferConfigSource(xml));

        assertEquals(tree.getChildCount(), 5);
        assertEquals(tree.getChildren().get(0).getPluginElementName(), "var-def");
        assertEquals(tree.getChildren().get(0).getConfiguration().getProperty("name"), "legacy");
        assertEquals(tree.getChildren().get(0).getConfiguration().getProperty("var"), "legacy");
        assertEquals(tree.getChildren().get(1).getPluginElementName(), "var");
        assertEquals(tree.getChildren().get(1).getConfiguration().getProperty("name"), "legacy");
        assertEquals(tree.getChildren().get(1).getConfiguration().getProperty("var"), "legacy");
        assertEquals(tree.getChildren().get(2).getPluginElementName(), "var-def");
        assertEquals(tree.getChildren().get(2).getConfiguration().getProperty("var"), "modern");
        assertEquals(tree.getChildren().get(3).getPluginElementName(), "var");
        assertEquals(tree.getChildren().get(3).getConfiguration().getProperty("var"), "modern");
        assertEquals(tree.getChildren().get(4).getPluginElementName(), "set");
        assertEquals(tree.getChildren().get(4).getConfiguration().getProperty("var"), "modern");
    }

    /**
     * Rejects ambiguous 1.0 variable-name aliases instead of silently choosing one.
     */
    @Test(groups = {"unit", "v3", "parser", "xml-compatibility"})
    public void testRejectsConflictingHistoricalVariableNameAttributes() throws Exception {
        String xml = "<config xmlns=\"http://web-harvest.sourceforge.net/schema/1.0/config\">"
            + "<var name=\"legacy\" var=\"current\"/>"
            + "</config>";

        try {
            parser.parseToTree(new BufferConfigSource(xml));
            fail("Conflicting historical name and canonical var attributes must be rejected");
        } catch (RuntimeException expected) {
            assertTrue(expected.getCause() instanceof org.xml.sax.SAXException);
            assertTrue(expected.getCause().getMessage().contains("Conflicting name and var attributes"));
        }
    }

    /**
     * Preserves the approved Loop filter attributes and nested Loop configuration in the parsed tree.
     */
    @Test(groups = {"unit", "v3", "parser", "loop-contract"})
    public void testParseNestedLoopsWithUniqueAndXPathFilters() throws Exception {
        String xml = "<config xmlns=\"http://org.webharvest/schema/2.1/core\">"
            + "<loop items=\"a,b,a\" filter=\"unique\" empty=\"true\" maxloops=\"2\">"
            + "  <body>"
            + "    <loop items=\"x,y\" filter=\"xpath:@active = 'true'\">"
            + "      <body><template>${item}</template></body>"
            + "    </loop>"
            + "  </body>"
            + "</loop>"
            + "</config>";

        PluginConfigurationTree tree = parser.parseToTree(new BufferConfigSource(xml));

        assertEquals(tree.getChildCount(), 1);
        PluginConfiguration outerLoop = tree.getChildren().get(0).getConfiguration();
        assertEquals(outerLoop.getProperty("filter"), "unique");
        assertEquals(outerLoop.getProperty("empty"), "true");
        assertEquals(outerLoop.getProperty("maxloops"), "2");
        assertEquals(outerLoop.getChildren().size(), 1);
        assertEquals(outerLoop.getChildren().get(0).getElementName(), "body");

        PluginConfiguration innerLoop = outerLoop.getChildren().get(0).getChildren().get(0);
        assertEquals(innerLoop.getElementName(), "loop");
        assertEquals(innerLoop.getProperty("filter"), "xpath:@active = 'true'");
        assertEquals(innerLoop.getChildren().get(0).getElementName(), "body");
    }


    private String historicalFixture(String path) throws Exception {
        String resource = "historical-xml/" + path;
        try (InputStream input = getClass().getClassLoader().getResourceAsStream(resource)) {
            assertNotNull(input, "Missing historical XML fixture: " + resource);
            return new String(input.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    @Test(groups = {"unit", "v3", "parser", "xml-compatibility"})
    public void testVersionedHistoricalNamespaceFixtures() throws Exception {
        String[][] cases = {
            {"v1.0/namespace-less.xml", WHConstants.XMLNS_CORE_10, "v1"},
            {"v1.0/canonical-namespace.xml", WHConstants.XMLNS_CORE_10, "v1"},
            {"v1.0/sourceforge-alias.xml", WHConstants.XMLNS_CORE_10, "v1"},
            {"v1.0/wh-core-xsd-alias.xml", WHConstants.XMLNS_CORE_10, "v1"},
            {"v2.0/variables-set-var.xml", "http://web-harvest.sourceforge.net/schema/2.0/core", "v2"},
            {"v2.1/variables.xml", WHConstants.XMLNS_CORE, "v2"}
        };

        for (String[] testCase : cases) {
            String xml = historicalFixture(testCase[0]);
            PluginConfigurationTree tree = parser.parseToTree(new BufferConfigSource(xml));
            assertEquals(tree.getConfiguration().getNamespace(), testCase[1],
                "Unexpected root namespace for " + testCase[0]);

            Config config = new XMLConfig(new BufferConfigSource(xml), parser);
            config.reload();
            Config.Version expectedVersion = "v1".equals(testCase[2])
                ? Config.Version.v1 : Config.Version.v2;
            assertEquals(config.getVersion(), expectedVersion,
                "Unexpected detected format version for " + testCase[0]);
        }
    }

    @Test(groups = {"unit", "v3", "parser", "xml-compatibility"})
    public void testParsesLegacyVariableAliasesAndHistoricalWrappersFromFixture() throws Exception {
        PluginConfigurationTree tree = parser.parseToTree(new BufferConfigSource(
            historicalFixture("v1.0/variables-and-wrappers.xml")));

        assertEquals(tree.getChildCount(), 4);
        PluginConfiguration legacyDefinition = tree.getChildren().get(0).getConfiguration();
        assertEquals(legacyDefinition.getElementName(), "var-def");
        assertEquals(legacyDefinition.getProperty("name"), "answer");
        assertEquals(legacyDefinition.getProperty("var"), "answer");

        PluginConfiguration legacyReference = tree.getChildren().get(1).getConfiguration();
        assertEquals(legacyReference.getElementName(), "var");
        assertEquals(legacyReference.getProperty("var"), "answer");

        PluginConfiguration conditional = tree.getChildren().get(2).getConfiguration();
        assertEquals(conditional.getElementName(), "if");
        assertEquals(conditional.getChildren().get(0).getElementName(), "then");
        assertEquals(conditional.getChildren().get(0).getChildren().get(0).getElementName(), "text");

        PluginConfiguration guarded = tree.getChildren().get(3).getConfiguration();
        assertEquals(guarded.getElementName(), "try");
        assertEquals(guarded.getChildren().get(0).getElementName(), "body");
        assertEquals(guarded.getChildren().get(0).getChildren().get(0).getElementName(), "text");
        assertEquals(guarded.getChildren().get(1).getElementName(), "catch");
    }

    @Test(groups = {"unit", "v3", "parser", "xml-compatibility"})
    public void testParsesVersionTwoHistoricalSetVarSpelling() throws Exception {
        PluginConfigurationTree tree = parser.parseToTree(new BufferConfigSource(
            historicalFixture("v2.0/variables-set-var.xml")));

        assertEquals(tree.getChildCount(), 3);
        assertEquals(tree.getChildren().get(0).getPluginElementName(), "def");
        assertEquals(tree.getChildren().get(0).getConfiguration().getProperty("var"), "answer");
        assertEquals(tree.getChildren().get(1).getPluginElementName(), "set-var");
        assertEquals(tree.getChildren().get(1).getConfiguration().getProperty("var"), "answer");
        assertEquals(tree.getChildren().get(2).getPluginElementName(), "get");
        assertEquals(tree.getChildren().get(2).getConfiguration().getProperty("var"), "answer");
    }

    @Test(groups = {"unit", "v3", "parser", "xml-compatibility"})
    public void testCharacterizesNamespaceIdentityLossForSameLocalNameAttributes() throws Exception {
        PluginConfigurationTree tree = parser.parseToTree(new BufferConfigSource(
            historicalFixture("v2.1/namespaced-attributes.xml")));
        PluginConfiguration attributes = tree.getChildren().get(0).getConfiguration();

        // KNOWN GAP: the current SAX adapter keys attributes by local name only.
        // Two distinct namespace-qualified attributes therefore collapse to one "code" property.
        assertEquals(attributes.getAllProperties().size(), 1);
        assertTrue("modern".equals(attributes.getProperty("code"))
                || "legacy".equals(attributes.getProperty("code")),
            "The surviving local-name property must originate from one of the two source attributes");
    }
}
