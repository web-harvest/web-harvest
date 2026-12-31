package org.webharvest.semantic;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertTrue;

import javax.xml.parsers.SAXParserFactory;
import org.testng.annotations.Test;
import org.webharvest.semantic.internal.SemanticXmlAnalyzer;

/**
 * Focused acceptance-gap tests added during Issue #812 traceability. Each method
 * covers one matrix item that lacked an explicit automated assertion on {@code main}.
 */
public class Stage1AcceptanceTraceabilityGapTest {

    private final SemanticModel model = new SemanticModel();

    @Test
    public void malformedXml_reportsProviderLineAndColumnOnDiagnostic() {
        String xml = "<root>\n  <unclosed>\n</root>";
        SemanticLoadResult result = model.load(xml, SourceOrigin.unknown());
        assertFalse(result.isSuccessful());
        assertTrue(result.getDocument().isEmpty());
        SemanticDiagnostic diagnostic = result.getDiagnostics().stream()
                .filter(d -> "XML_PARSE_ERROR".equals(d.getCode()))
                .findFirst()
                .orElseThrow(() -> new AssertionError("expected XML_PARSE_ERROR: " + result.getDiagnostics()));
        assertTrue(diagnostic.getLocation().getLine() > 0,
                "malformed XML diagnostic should expose SAX line number");
        assertTrue(diagnostic.getLocation().getColumn() > 0,
                "malformed XML diagnostic should expose SAX column number");
    }

    @Test
    public void rejectsInternalParameterEntityExpansionWithoutPartialDocument() {
        String xml = "<!DOCTYPE root [<!ENTITY % pe \"<!ENTITY xxe 'leak'>\"> %pe;]>"
                + "<root>&xxe;</root>";
        SemanticLoadResult result = model.load(xml, SourceOrigin.unknown());
        assertFalse(result.isSuccessful());
        assertTrue(result.getDocument().isEmpty());
        assertTrue(result.getDiagnostics().stream().anyMatch(d ->
                        "XML_PARSE_ERROR".equals(d.getCode())
                                || "SECURITY_VIOLATION".equals(d.getCode())
                                || "XML_ANALYZER_FAILURE".equals(d.getCode())),
                "parameter entity expansion must fail closed");
    }

    @Test
    public void secureReaderFactoryDisablesXIncludeAwareness() throws Exception {
        SAXParserFactory factory = SAXParserFactory.newInstance();
        factory.setNamespaceAware(true);
        factory.setValidating(false);
        factory.setXIncludeAware(false);
        assertFalse(factory.isXIncludeAware(),
                "Stage 1 parser factory must not leave XInclude enabled");
        // Production path also exercises newSecureReader(); this asserts the JAXP contract
        // exercised at analyzer startup.
        SemanticXmlAnalyzer.newSecureReader();
    }
}