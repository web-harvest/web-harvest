package org.webharvest.plugin.semantic;

import static org.testng.Assert.*;

import java.util.Set;
import org.testng.annotations.Test;

/** Regression tests for immutable snapshots created by {@link PluginSemantics.Builder}. */
public class PluginSemanticsImmutabilityTest {

    @Test
    public void buildingDoesNotRetainMutableBuilderCollections() {
        PluginSemantics.Builder builder = PluginSemantics.builder()
                .addAllowedChild("first-child")
                .addRequiredParent("outer-parent");
        PluginSemantics first = builder.build();

        builder.addAllowedChild("second-child")
                .addRequiredParent("second-parent")
                .role(PluginNodeRole.BODY_EVALUATOR);
        PluginSemantics second = builder.build();

        assertEquals(first.getAllowedChildElements(), Set.of("first-child"));
        assertEquals(first.getRequiredParentElements(), Set.of("outer-parent"));
        assertEquals(first.getRoles(), Set.of(PluginNodeRole.LEAF));

        assertEquals(second.getAllowedChildElements(), Set.of("first-child", "second-child"));
        assertEquals(second.getRequiredParentElements(), Set.of("outer-parent", "second-parent"));
        assertEquals(second.getRoles(), Set.of(PluginNodeRole.BODY_EVALUATOR));
    }
}
