package org.webharvest.runtime.composition;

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
        String xml = "<config xmlns=\"http://web-harvest.sourceforge.net/schema/1.0/config\">"
            + "<var-def name=\"answer\" value=\"forty-two\"/>"
            + "</config>";

        Config config = new XMLConfig(new BufferConfigSource(xml), new StreamingXmlParser());
        config.reload();
        assertEquals(config.getVersion(), Config.Version.v1);

        try (CoreRuntime runtime = CoreRuntime.builder()
                .runtimeId("plain-java-historical-xml-test")
                .build()) {
            ScraperContext context = new ScraperContext();
            context.initContext();
            context.setConfig(config);
            context.setEventPort(runtime.getEventPort());

            new Scraper(runtime).execute(context);

            assertNotNull(context.getVar("answer"),
                "Historical var-def must define the variable through the runtime dispatch generation");
            assertEquals(context.getVar("answer").toString(), "forty-two");
        }
    }
}
