package org.webharvest.runtime.composition;

import org.testng.annotations.Test;
import org.webharvest.definition.BufferConfigSource;
import org.webharvest.definition.Config;
import org.webharvest.definition.StreamingXmlParser;
import org.webharvest.definition.XMLConfig;
import org.webharvest.runtime.Scraper;
import org.webharvest.runtime.ScraperContext;
import org.webharvest.runtime.scripting.jsr.JSRScriptEngineFactory;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertNotNull;

/**
 * End-to-end proof that CoreRuntime can execute a real JSR-223 script without an IoC container.
 */
public class PlainJavaScriptRuntimeExecutionTest {

    /**
     * Executes a Groovy script using only explicit Java composition and the context-owned factory.
     *
     * @throws Exception if XML parsing, script evaluation or plugin execution fails
     */
    @Test
    public void executesScriptThroughPlainJavaRuntimeComposition() throws Exception {
        String xml = "<config xmlns=\"http://org.webharvest/schema/2.1/core\">"
            + "<def var=\"value\" value=\"21\"/>"
            + "<def var=\"answer\">"
            + "<script language=\"groovy\">"
            + "<constant><![CDATA["
            + "def input = context.getVar(\"value\").toString().toInteger()"
            + "input * 2"
            + "]]></constant>"
            + "</script>"
            + "</def>"
            + "</config>";

        Config config = new XMLConfig(new BufferConfigSource(xml), new StreamingXmlParser());
        config.reload();

        try (CoreRuntime runtime = CoreRuntime.builder()
                .runtimeId("plain-java-script-execution-test")
                .build()) {
            ScraperContext context = new ScraperContext(new JSRScriptEngineFactory());
            context.initContext();
            context.setConfig(config);
            context.setEventPort(runtime.getEventPort());

            new Scraper(runtime).execute(context);

            assertNotNull(context.getVar("answer"),
                "The script must produce an answer through the CoreRuntime plugin factory");
            assertEquals(context.getVar("answer").toString(), "42",
                "The plain-Java execution path must evaluate the Groovy expression");
            assertEquals(runtime.isOpen(), true,
                "The runtime remains open until the host-owned try-with-resources scope closes it");
        }
    }
}
