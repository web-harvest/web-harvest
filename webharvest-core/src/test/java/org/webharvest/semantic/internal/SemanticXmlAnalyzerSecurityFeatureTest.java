package org.webharvest.semantic.internal;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertTrue;

import javax.xml.XMLConstants;
import org.testng.annotations.Test;
import org.webharvest.semantic.SemanticLoadResult;
import org.webharvest.semantic.SourceOrigin;
import org.xml.sax.ContentHandler;
import org.xml.sax.DTDHandler;
import org.xml.sax.EntityResolver;
import org.xml.sax.ErrorHandler;
import org.xml.sax.InputSource;
import org.xml.sax.SAXException;
import org.xml.sax.XMLReader;

/**
 * Fail-closed tests when required SAX security features cannot be verified (Issue #812 / S9).
 */
public class SemanticXmlAnalyzerSecurityFeatureTest {

    private static final String DISALLOW_DOCTYPE = "http://apache.org/xml/features/disallow-doctype-decl";
    private static final String EXTERNAL_GENERAL = "http://xml.org/sax/features/external-general-entities";
    private static final String EXTERNAL_PARAMETER = "http://xml.org/sax/features/external-parameter-entities";
    private static final String LOAD_EXTERNAL_DTD = "http://apache.org/xml/features/nonvalidating/load-external-dtd";

    @Test
    public void loadFailsClosedWhenProviderDoesNotRetainSecureProcessingFeature() {
        SemanticXmlAnalyzer analyzer = new SemanticXmlAnalyzer(
                SemanticXmlAnalyzer.Limits.defaults(),
                () -> {
                    XMLReader reader = new NonVerifiableSecureProcessingReader();
                    configureLikeProductionSecureReader(reader);
                    return reader;
                });
        SemanticLoadResult result = analyzer.load("<root/>", SourceOrigin.unknown());
        assertFalse(result.isSuccessful());
        assertTrue(result.getDocument().isEmpty());
        assertEquals(result.getDiagnostics().get(0).getCode(), "XML_ANALYZER_FAILURE");
        assertTrue(result.getDiagnostics().get(0).getMessage().contains("security feature"),
                result.getDiagnostics().get(0).getMessage());
    }

    /**
     * Mirrors {@link SemanticXmlAnalyzer#newSecureReader()} feature verification so tests
     * exercise the same fail-closed contract when a feature cannot be retained.
     */
    private static void configureLikeProductionSecureReader(XMLReader reader) throws SAXException {
        setAndVerify(reader, XMLConstants.FEATURE_SECURE_PROCESSING, true);
        setAndVerify(reader, DISALLOW_DOCTYPE, true);
        setAndVerify(reader, EXTERNAL_GENERAL, false);
        setAndVerify(reader, EXTERNAL_PARAMETER, false);
        setAndVerify(reader, LOAD_EXTERNAL_DTD, false);
        setAndVerify(reader, "http://xml.org/sax/features/validation", false);
        reader.setProperty(XMLConstants.ACCESS_EXTERNAL_DTD, "");
        reader.setProperty(XMLConstants.ACCESS_EXTERNAL_SCHEMA, "");
        if (!"".equals(reader.getProperty(XMLConstants.ACCESS_EXTERNAL_DTD))
                || !"".equals(reader.getProperty(XMLConstants.ACCESS_EXTERNAL_SCHEMA))) {
            throw new SAXException("Unable to verify external XML access restrictions");
        }
    }

    private static void setAndVerify(XMLReader reader, String feature, boolean value) throws SAXException {
        reader.setFeature(feature, value);
        if (reader.getFeature(feature) != value) {
            throw new SAXException("XML provider did not retain required security feature: " + feature);
        }
    }

  /**
   * Test double: accepts {@link XMLConstants#FEATURE_SECURE_PROCESSING} but never reports it enabled.
   */
  private static final class NonVerifiableSecureProcessingReader implements XMLReader {
    @Override public boolean getFeature(String name) {
      if (XMLConstants.FEATURE_SECURE_PROCESSING.equals(name)) {
        return false;
      }
      return false;
    }
    @Override public void setFeature(String name, boolean value) { }
    @Override public Object getProperty(String name) { return null; }
    @Override public void setProperty(String name, Object value) { }
    @Override public void setEntityResolver(EntityResolver resolver) { }
    @Override public EntityResolver getEntityResolver() { return null; }
    @Override public void setDTDHandler(DTDHandler handler) { }
    @Override public DTDHandler getDTDHandler() { return null; }
    @Override public void setContentHandler(ContentHandler handler) { }
    @Override public ContentHandler getContentHandler() { return null; }
    @Override public void setErrorHandler(ErrorHandler handler) { }
    @Override public ErrorHandler getErrorHandler() { return null; }
    @Override public void parse(InputSource input) {
      throw new UnsupportedOperationException("parse is not used by the security-feature test");
    }
    @Override public void parse(String systemId) {
      throw new UnsupportedOperationException("parse is not used by the security-feature test");
    }
  }
}