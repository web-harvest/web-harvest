package org.webharvest.utils;

import org.testng.annotations.Test;

import static org.testng.Assert.assertEquals;

/**
 * Public compatibility tests for CommonUtil integer parsing.
 *
 * <p>These tests characterize the existing decimal parsing and fallback contract.</p>
 */
public class CommonUtilIntegerParsingContractTest {

    @Test
    public void parsesSignedDecimalIntegers() {
        assertEquals(CommonUtil.getIntValue("0", -1), 0);
        assertEquals(CommonUtil.getIntValue("42", -1), 42);
        assertEquals(CommonUtil.getIntValue("-42", -1), -42);
        assertEquals(CommonUtil.getIntValue("+42", -1), 42);
        assertEquals(CommonUtil.getIntValue("0042", -1), 42);
    }

    @Test
    public void returnsCallerDefaultForNullMalformedAndOutOfRangeInput() {
        assertEquals(CommonUtil.getIntValue(null, 17), 17);
        assertEquals(CommonUtil.getIntValue("", 17), 17);
        assertEquals(CommonUtil.getIntValue(" 42 ", 17), 17);
        assertEquals(CommonUtil.getIntValue("4.2", 17), 17);
        assertEquals(CommonUtil.getIntValue("2147483648", 17), 17);
        assertEquals(CommonUtil.getIntValue("-2147483649", 17), 17);
    }

    @Test
    public void preservesDistinctCallerDefaults() {
        assertEquals(CommonUtil.getIntValue("not-an-integer", 0), 0);
        assertEquals(CommonUtil.getIntValue("not-an-integer", Integer.MIN_VALUE), Integer.MIN_VALUE);
        assertEquals(CommonUtil.getIntValue("not-an-integer", Integer.MAX_VALUE), Integer.MAX_VALUE);
    }
}
