package org.webharvest.definition;

import org.testng.annotations.Test;

import static org.testng.Assert.assertEquals;

/**
 * Regression coverage for the current Core XML namespace version classification.
 */
public class CurrentXmlNamespaceVersionTest {

    @Test
    public void recognizesCurrentCoreNamespaceAsVersionTwo() {
        String xml = "<config xmlns=\"http://org.webharvest/schema/2.1/core\"/>";
        Config config = new XMLConfig(new BufferConfigSource(xml), new StreamingXmlParser());

        config.reload();

        assertEquals(config.getVersion(), Config.Version.v2);
    }
}
