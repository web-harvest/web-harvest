package org.webharvest.utils;

import org.testng.annotations.Test;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertTrue;

/**
 * Public compatibility tests for CommonUtil's basic string helpers.
 *
 * <p>These tests record existing public behavior without changing production semantics.</p>
 */
public class CommonUtilStringHelpersContractTest {

    @Test
    public void emptyStringPredicatesDistinguishBlankFromEmpty() {
        assertTrue(CommonUtil.isEmptyString(null));
        assertTrue(CommonUtil.isEmptyString(""));
        assertTrue(CommonUtil.isEmptyString(" \t\n"));
        assertFalse(CommonUtil.isEmptyString(" value "));

        assertTrue(CommonUtil.isEmpty((String) null));
        assertTrue(CommonUtil.isEmpty(""));
        assertFalse(CommonUtil.isEmpty(" "));
    }

    @Test
    public void nvlUsesDefaultOnlyForNullAndStringifiesOtherValues() {
        assertEquals(CommonUtil.nvl(null, "fallback"), "fallback");
        assertEquals(CommonUtil.nvl("value", "fallback"), "value");
        assertEquals(CommonUtil.nvl(Integer.valueOf(42), "fallback"), "42");
        assertEquals(CommonUtil.nvl(null, null), null);
    }

    @Test
    public void adaptFilenameNormalizesWindowsSeparatorsAndPreservesNull() {
        assertEquals(CommonUtil.adaptFilename(null), null);
        assertEquals(CommonUtil.adaptFilename("plain/name.txt"), "plain/name.txt");
        assertEquals(CommonUtil.adaptFilename("C:\\work\\data\\file.xml"),
                "C:/work/data/file.xml");
        assertEquals(CommonUtil.adaptFilename("\\\\server\\share\\file.txt"),
                "//server/share/file.txt");
    }

    @Test
    public void escapeXmlEscapesMetacharactersAndPreservesRecognizedEntities() {
        assertEquals(CommonUtil.escapeXml(null), null);
        assertEquals(CommonUtil.escapeXml(""), "");
        assertEquals(CommonUtil.escapeXml("<tag attr=\"a&b\">'text'</tag>"),
                "&lt;tag attr=&quot;a&amp;b&quot;&gt;&apos;text&apos;&lt;/tag&gt;");
        assertEquals(CommonUtil.escapeXml("&amp; &apos; &quot; &lt; &gt;"),
                "&amp; &apos; &quot; &lt; &gt;");
        assertEquals(CommonUtil.escapeXml("&unknown;"), "&amp;unknown;");
    }

    @Test
    @SuppressWarnings("deprecation")
    public void indentReturnsFourSpacesPerPositiveLevel() {
        assertEquals(CommonUtil.indent(-1), "");
        assertEquals(CommonUtil.indent(0), "");
        assertEquals(CommonUtil.indent(1), "");
        assertEquals(CommonUtil.indent(2), "    ");
        assertEquals(CommonUtil.indent(4), "            ");
        assertEquals(CommonUtil.indent(40).length(), 156);
        assertTrue(CommonUtil.indent(40).chars().allMatch(ch -> ch == ' '));
    }
}
