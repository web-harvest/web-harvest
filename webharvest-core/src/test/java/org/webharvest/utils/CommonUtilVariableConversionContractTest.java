package org.webharvest.utils;

import org.testng.annotations.Test;
import org.webharvest.runtime.variables.EmptyVariable;
import org.webharvest.runtime.variables.ListVariable;
import org.webharvest.runtime.variables.NodeVariable;
import org.webharvest.runtime.variables.Variable;

import java.util.Arrays;
import java.util.List;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertSame;
import static org.testng.Assert.assertTrue;

/**
 * Public compatibility tests for CommonUtil object-to-variable conversion.
 *
 * <p>These tests characterize the existing public conversion contract without
 * changing the runtime variable implementations.</p>
 */
public class CommonUtilVariableConversionContractTest {

    @Test
    public void nullAndEmptyValuesUseTheCanonicalEmptyVariable() {
        assertSame(CommonUtil.createVariable(null), EmptyVariable.INSTANCE);
        assertSame(CommonUtil.createVariable(""), EmptyVariable.INSTANCE);
        assertSame(CommonUtil.createVariable(new NodeVariable("")), EmptyVariable.INSTANCE);
    }

    @Test
    public void nonEmptyVariableInstancesArePreserved() {
        Variable original = new NodeVariable("value");

        assertSame(CommonUtil.createVariable(original), original);
    }

    @Test
    public void collectionsBecomeListsAndOmitEmptyElements() {
        Variable converted = CommonUtil.createVariable(Arrays.asList("alpha", "", null, 7));

        assertTrue(converted instanceof ListVariable);
        assertEquals(converted.toString(), "alpha\n7");
        assertEquals(converted.toList().size(), 2);
    }

    @Test
    public void objectArraysBecomeListsAndPreserveVariableElements() {
        Variable second = new NodeVariable("second");
        Variable converted = CommonUtil.createVariable(new Object[] {"first", second, ""});

        assertTrue(converted instanceof ListVariable);
        List<Variable> values = converted.toList();
        assertEquals(values.size(), 2);
        assertEquals(values.get(0).toString(), "first");
        assertSame(values.get(1), second);
    }

    @Test
    public void ordinaryObjectsAreWrappedWithoutChangingTheirIdentity() {
        Object value = new StringBuilder("text");
        Variable converted = CommonUtil.createVariable(value);

        assertTrue(converted instanceof NodeVariable);
        assertSame(converted.getWrappedObject(), value);
        assertEquals(converted.toString(), "text");
    }
}
