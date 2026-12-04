package org.webharvest.plugin.mail;

import org.testng.annotations.Test;
import org.webharvest.plugin.ExternalEffectDisposition;
import org.webharvest.plugin.exceptions.PluginException;

import static org.testng.Assert.*;

/**
 * Test for MailPluginException.
 */
public class MailPluginExceptionTest {

    @Test
    public void testConstructorWithMessage() {
        String message = "Mail sending failed";
        MailPluginException exception = new MailPluginException(message);
        
        assertEquals(exception.getMessage(), message);
        assertNull(exception.getCause());
        assertTrue(exception instanceof PluginException);
    }

    @Test
    public void testConstructorWithCause() {
        RuntimeException cause = new RuntimeException("Root cause");
        MailPluginException exception = new MailPluginException(cause);
        
        assertEquals(exception.getCause(), cause);
        assertTrue(exception instanceof PluginException);
    }

    @Test
    public void testConstructorWithMessageAndCause() {
        String message = "Mail operation failed";
        RuntimeException cause = new RuntimeException("Root cause");
        MailPluginException exception = new MailPluginException(message, cause);
        
        assertEquals(exception.getMessage(), message);
        assertEquals(exception.getCause(), cause);
        assertTrue(exception instanceof PluginException);
    }

    @Test
    public void testConstructorWithNullMessage() {
        MailPluginException exception = new MailPluginException((String) null);
        
        assertNull(exception.getMessage());
        assertNull(exception.getCause());
    }

    @Test
    public void testConstructorWithNullCause() {
        MailPluginException exception = new MailPluginException((Throwable) null);
        
        assertNull(exception.getCause());
    }

    @Test
    public void testConstructorWithNullMessageAndCause() {
        MailPluginException exception = new MailPluginException(null, null);
        
        assertNull(exception.getMessage());
        assertNull(exception.getCause());
    }

    @Test
    public void testInheritance() {
        MailPluginException exception = new MailPluginException("Test");
        
        assertTrue(exception instanceof PluginException);
        assertTrue(exception instanceof Exception);
        assertTrue(exception instanceof Throwable);
    }

    @Test
    public void sharedDispositionFactoryPreservesLegacyAccessor() {
        RuntimeException cause = new RuntimeException("SMTP reply lost");
        MailPluginException exception = MailPluginException.withDisposition(
            "SMTP delivery outcome is unknown", ExternalEffectDisposition.UNKNOWN, cause);

        assertEquals(exception.getExternalEffectDisposition(), ExternalEffectDisposition.UNKNOWN);
        assertEquals(exception.getDeliveryDisposition(), MailPluginException.DeliveryDisposition.UNKNOWN);
        assertSame(exception.getCause(), cause);
    }

    @Test
    public void legacyDispositionConstructorMapsToSharedContract() {
        MailPluginException exception = new MailPluginException(
            "SMTP delivery outcome is unknown", MailPluginException.DeliveryDisposition.UNKNOWN, null);

        assertEquals(exception.getExternalEffectDisposition(), ExternalEffectDisposition.UNKNOWN);
        assertEquals(exception.getDeliveryDisposition(), MailPluginException.DeliveryDisposition.UNKNOWN);
    }

    @Test
    public void legacyConstructorsRemainWithoutDisposition() {
        assertNull(new MailPluginException("SMTP setup failed").getExternalEffectDisposition());
        assertNull(new MailPluginException("SMTP setup failed").getDeliveryDisposition());
        assertNull(new MailPluginException(new RuntimeException("SMTP setup failed"))
            .getExternalEffectDisposition());
    }

    @Test
    public void serialVersionUidRemainsCompatibleWithLegacyExceptionForm() {
        assertEquals(java.io.ObjectStreamClass.lookup(MailPluginException.class).getSerialVersionUID(),
            -8718915210210195420L);
    }

}










