package org.webharvest.utils;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertNull;
import static org.testng.Assert.assertSame;
import static org.testng.Assert.assertTrue;

import org.testng.annotations.Test;

/**
 * Public compatibility tests for CommonUtil boolean and double parsing.
 */
public class CommonUtilBooleanAndDoubleParsingContractTest {

    @Test
    public void parsesDocumentedBooleanTokensCaseInsensitively() {
        assertSame(CommonUtil.getBooleanValue("1", Boolean.FALSE), Boolean.TRUE);
        assertSame(CommonUtil.getBooleanValue("true", Boolean.FALSE), Boolean.TRUE);
        assertSame(CommonUtil.getBooleanValue("TRUE", Boolean.FALSE), Boolean.TRUE);
        assertSame(CommonUtil.getBooleanValue("TrUe", Boolean.FALSE), Boolean.TRUE);
        assertSame(CommonUtil.getBooleanValue("yes", Boolean.FALSE), Boolean.TRUE);
        assertSame(CommonUtil.getBooleanValue("YeS", Boolean.FALSE), Boolean.TRUE);

        assertSame(CommonUtil.getBooleanValue("0", Boolean.TRUE), Boolean.FALSE);
        assertSame(CommonUtil.getBooleanValue("false", Boolean.TRUE), Boolean.FALSE);
        assertSame(CommonUtil.getBooleanValue("FALSE", Boolean.TRUE), Boolean.FALSE);
        assertSame(CommonUtil.getBooleanValue("no", Boolean.TRUE), Boolean.FALSE);
        assertSame(CommonUtil.getBooleanValue("No", Boolean.TRUE), Boolean.FALSE);
    }

    @Test
    public void preservesCallerDefaultForNullEmptyWhitespaceAndUnknownBooleanTokens() {
        Boolean defaultValue = Boolean.TRUE;

        assertSame(CommonUtil.getBooleanValue(null, defaultValue), defaultValue);
        assertSame(CommonUtil.getBooleanValue("", defaultValue), defaultValue);
        assertSame(CommonUtil.getBooleanValue(" true ", defaultValue), defaultValue);
        assertSame(CommonUtil.getBooleanValue("on", defaultValue), defaultValue);
        assertSame(CommonUtil.getBooleanValue("2", defaultValue), defaultValue);
        assertNull(CommonUtil.getBooleanValue("unknown", null));
    }

    @Test
    public void parsesStandardDoubleForms() {
        assertEquals(CommonUtil.getDoubleValue("0", -1.0d), 0.0d, 0.0d);
        assertEquals(CommonUtil.getDoubleValue("-1.5", 0.0d), -1.5d, 0.0d);
        assertEquals(CommonUtil.getDoubleValue("+1.5", 0.0d), 1.5d, 0.0d);
        assertEquals(CommonUtil.getDoubleValue("1.25e2", 0.0d), 125.0d, 0.0d);
        assertTrue(Double.isNaN(CommonUtil.getDoubleValue("NaN", 1.0d)));
        assertEquals(CommonUtil.getDoubleValue("Infinity", 1.0d),
                Double.POSITIVE_INFINITY, 0.0d);
        assertEquals(CommonUtil.getDoubleValue("-Infinity", 1.0d),
                Double.NEGATIVE_INFINITY, 0.0d);
    }

    @Test
    public void preservesCallerDefaultForNullAndMalformedDoubleInput() {
        assertEquals(CommonUtil.getDoubleValue(null, 7.5d), 7.5d, 0.0d);
        assertEquals(CommonUtil.getDoubleValue("", 7.5d), 7.5d, 0.0d);
        assertEquals(CommonUtil.getDoubleValue(" ", 7.5d), 7.5d, 0.0d);
        assertEquals(CommonUtil.getDoubleValue("not-a-number", 7.5d), 7.5d, 0.0d);
        assertTrue(Double.isNaN(CommonUtil.getDoubleValue(null, Double.NaN)));
    }
}
