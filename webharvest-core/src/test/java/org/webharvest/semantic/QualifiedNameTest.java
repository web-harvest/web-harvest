package org.webharvest.semantic;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertFalse;

import org.testng.annotations.Test;

public class QualifiedNameTest {

    @Test
    public void normalizesNullNamespaceAndPrefix() {
        QualifiedName name = new QualifiedName(null, "local", null);
        assertEquals(name.getNamespaceUri(), "");
        assertEquals(name.getPrefix(), "");
        assertEquals(name.expandedName(), "{}local");
        assertEquals(name.toString(), "local");
    }

    @Test
    public void toStringUsesPrefixWhenPresent() {
        QualifiedName name = new QualifiedName("urn:ns", "tag", "p");
        assertEquals(name.toString(), "p:tag");
        assertEquals(name.expandedName(), "{urn:ns}tag");
    }

    @Test
    public void equalsIgnoresPrefixAndRejectsForeignTypes() {
        QualifiedName left = new QualifiedName("urn:ns", "tag", "a");
        QualifiedName right = new QualifiedName("urn:ns", "tag", "b");
        QualifiedName differentNs = new QualifiedName("urn:other", "tag", "a");
        QualifiedName differentLocal = new QualifiedName("urn:ns", "other", "a");

        assertEquals(left, right);
        assertEquals(left.hashCode(), right.hashCode());
        assertFalse(left.equals(differentNs));
        assertFalse(left.equals(differentLocal));
        assertFalse(left.equals("not-a-qualified-name"));
    }
}