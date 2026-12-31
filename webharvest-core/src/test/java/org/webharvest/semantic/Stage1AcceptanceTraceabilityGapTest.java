package org.webharvest.semantic;

import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertTrue;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import javax.xml.XMLConstants;
import org.testng.annotations.Test;
import org.webharvest.semantic.internal.SemanticXmlAnalyzer;
import org.xml.sax.XMLReader;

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
    public void rejectsExternalParameterEntityWithoutPartialDocument() throws Exception {
        Path parameterEntityFile = Files.createTempFile("webharvest-stage1-parameter-", ".dtd");
        try {
            Files.write(parameterEntityFile,
                    "<!ENTITY leaked \"STAGE1_EXTERNAL_PARAMETER_ENTITY_MUST_NOT_BE_READ\">"
                            .getBytes(StandardCharsets.UTF_8));
            String xml = "<!DOCTYPE root [<!ENTITY % external SYSTEM \""
                    + parameterEntityFile.toUri() + "\"> %external;]><root/>";
            SemanticLoadResult result = model.load(xml, SourceOrigin.unknown());
            assertFalse(result.isSuccessful());
            assertTrue(result.getDocument().isEmpty());
            assertTrue(result.getDiagnostics().stream().anyMatch(d ->
                            "XML_PARSE_ERROR".equals(d.getCode())
                                    || "SECURITY_VIOLATION".equals(d.getCode())
                                    || "XML_ANALYZER_FAILURE".equals(d.getCode())),
                    "external parameter entity must fail closed: " + result.getDiagnostics());
        } finally {
            Files.deleteIfExists(parameterEntityFile);
        }
    }

    @Test
    public void productionSecureReaderDoesNotExpandXInclude() throws Exception {
        XMLReader reader = SemanticXmlAnalyzer.newSecureReader();
        assertTrue(reader.getFeature(XMLConstants.FEATURE_SECURE_PROCESSING),
                "production reader from newSecureReader() must enable secure processing");

        String marker = "STAGE1_XINCLUDE_MUST_NOT_EXPAND_THIS";
        String xml = "<root xmlns:xi=\"http://www.w3.org/2001/XInclude\">"
                + "<payload id=\"p\"><marker>" + marker + "</marker></payload>"
                + "<host><xi:include href=\"#p\" parse=\"xml\"/></host>"
                + "</root>";
        SemanticLoadResult result = model.load(xml, SourceOrigin.unknown());
        assertTrue(result.isSuccessful(), diagnosticText(result));
        SemanticElement host = (SemanticElement) result.getDocument().get().getRoot().getContent().stream()
                .filter(c -> c instanceof SemanticElement e && "host".equals(e.getName().getLocalName()))
                .findFirst()
                .orElseThrow();
        boolean xiIncludeRetained = host.getContent().stream().anyMatch(c -> c instanceof SemanticElement e
                && "include".equals(e.getName().getLocalName())
                && "http://www.w3.org/2001/XInclude".equals(e.getName().getNamespaceUri()));
        boolean markerExpandedIntoHost = host.getContent().stream().anyMatch(c -> c instanceof SemanticElement e
                && "marker".equals(e.getName().getLocalName()));
        assertTrue(xiIncludeRetained, "XInclude must not expand: xi:include element should remain");
        assertFalse(markerExpandedIntoHost,
                "XInclude must not expand payload into host; found marker element under host");
    }

    private static String diagnosticText(SemanticLoadResult result) {
        return result.getDiagnostics().stream()
                .map(d -> d.getCode() + ": " + d.getMessage())
                .reduce((a, b) -> a + "; " + b)
                .orElse("no diagnostics");
    }
}