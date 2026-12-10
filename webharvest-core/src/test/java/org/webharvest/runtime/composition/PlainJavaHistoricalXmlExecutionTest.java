package org.webharvest.runtime.composition;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;

import org.testng.annotations.Test;
import org.webharvest.definition.BufferConfigSource;
import org.webharvest.definition.Config;
import org.webharvest.definition.StreamingXmlParser;
import org.webharvest.definition.XMLConfig;
import org.webharvest.runtime.Scraper;
import org.webharvest.runtime.ScraperContext;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertNotNull;

/**
 * Verifies the explicit CoreRuntime composition path with a historical XML document.
 *
 * <p>The test deliberately avoids Guice bootstrap, the legacy global plugin registry,
 * and WebHarvestService. The runtime owns the dispatch generation and the scraper
 * constructs both root and nested plugins through its runtime-scoped factory.</p>
 */
public class PlainJavaHistoricalXmlExecutionTest {

    /**
     * Executes a 1.0 {@code var-def name} definition through a plain-Java runtime.
     *
     * @throws Exception if XML parsing or plugin execution fails
     */
    @Test
    public void recognizesCurrentCoreNamespaceAsVersionTwo() {
        String xml = "<config xmlns=\"http://org.webharvest/schema/2.1/core\"/>";

        Config config = new XMLConfig(new BufferConfigSource(xml), new StreamingXmlParser());
        config.reload();

        assertEquals(config.getVersion(), Config.Version.v2);
    }

    @Test
    public void executesHistoricalXmlWithoutAnIoCContainer() throws Exception {
        assertEquals(executeFixture("v1.0/execution.xml", Config.Version.v1), "forty-two");
    }

    @Test
    public void executesVersionTwoPointZeroSetVarFormWithoutAnIoCContainer() throws Exception {
        assertEquals(executeFixture("v2.0/variables-set-var.xml", Config.Version.v2), "forty-three");
    }

    @Test
    public void executesVersionTwoPointOneDefinitionAndReferenceWithoutAnIoCContainer() throws Exception {
        assertEquals(executeFixture("v2.1/variables.xml", Config.Version.v2), "forty-two");
    }

    private String executeFixture(String path, Config.Version expectedVersion) throws Exception {
        String resource = "historical-xml/" + path;
        String xml;
        try (InputStream input = getClass().getClassLoader().getResourceAsStream(resource)) {
            assertNotNull(input, "Missing historical XML fixture: " + resource);
            xml = new String(input.readAllBytes(), StandardCharsets.UTF_8);
        }

        Config config = new XMLConfig(new BufferConfigSource(xml), new StreamingXmlParser());
        config.reload();
        assertEquals(config.getVersion(), expectedVersion);

        try (CoreRuntime runtime = CoreRuntime.builder()
                .runtimeId("plain-java-historical-xml-" + path.replace('/', '-'))
                .build()) {
            ScraperContext context = new ScraperContext();
            context.initContext();
            context.setConfig(config);
            context.setEventPort(runtime.getEventPort());

            new Scraper(runtime).execute(context);

            assertNotNull(context.getVar("answer"),
                "Historical XML must define answer through the plain-Java runtime: " + path);
            return context.getVar("answer").toString();
        }
    }
}

