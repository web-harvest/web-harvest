package org.webharvest.plugin.ftp;

import org.testng.annotations.Test;
import org.webharvest.plugin.ExternalEffectDisposition;
import org.webharvest.plugin.exceptions.PluginException;

import static org.testng.Assert.*;

/**
 * Test for FtpPluginException.
 */
public class FtpPluginExceptionTest {

    @Test
    public void testConstructorWithMessage() {
        String message = "FTP connection failed";
        FtpPluginException exception = new FtpPluginException(message);
        
        assertEquals(exception.getMessage(), message);
        assertNull(exception.getCause());
        assertTrue(exception instanceof PluginException);
    }

    @Test
    public void testConstructorWithCause() {
        RuntimeException cause = new RuntimeException("Root cause");
        FtpPluginException exception = new FtpPluginException(cause);
        
        assertEquals(exception.getCause(), cause);
        assertTrue(exception instanceof PluginException);
    }

    @Test
    public void testConstructorWithMessageAndCause() {
        String message = "FTP operation failed";
        RuntimeException cause = new RuntimeException("Root cause");
        FtpPluginException exception = new FtpPluginException(message, cause);
        
        assertEquals(exception.getMessage(), message);
        assertEquals(exception.getCause(), cause);
        assertTrue(exception instanceof PluginException);
    }

    @Test
    public void testConstructorWithTransferDisposition() {
        RuntimeException cause = new RuntimeException("Remote completion reply lost");
        FtpPluginException exception = new FtpPluginException(
            "FTP PUT outcome is unknown", FtpPluginException.TransferDisposition.UNKNOWN, cause);

        assertEquals(exception.getTransferDisposition(), FtpPluginException.TransferDisposition.UNKNOWN);
        assertEquals(exception.getExternalEffectDisposition(), ExternalEffectDisposition.UNKNOWN);
        assertSame(exception.getCause(), cause);
    }

    @Test
    public void testSharedDispositionFactoryPreservesLegacyAccessor() {
        RuntimeException cause = new RuntimeException("Remote completion reply lost");
        FtpPluginException exception = FtpPluginException.withDisposition(
            "FTP PUT outcome is unknown", ExternalEffectDisposition.UNKNOWN, cause);

        assertEquals(exception.getExternalEffectDisposition(), ExternalEffectDisposition.UNKNOWN);
        assertEquals(exception.getTransferDisposition(), FtpPluginException.TransferDisposition.UNKNOWN);
        assertSame(exception.getCause(), cause);
    }

    @Test
    public void testSerialVersionUidRemainsCompatibleWithLegacyExceptionForm() {
        assertEquals(java.io.ObjectStreamClass.lookup(FtpPluginException.class).getSerialVersionUID(),
            8430032180204508113L);
    }

    @Test(expectedExceptions = NullPointerException.class)
    public void testConstructorRejectsNullTransferDisposition() {
        new FtpPluginException("FTP PUT outcome", null, null);
    }

    @Test
    public void testTransferDispositionClassificationIsConservative() {
        assertEquals(FtpPluginException.disposition(false, false, false),
            FtpPluginException.TransferDisposition.NOT_STARTED);
        assertEquals(FtpPluginException.disposition(true, false, false),
            FtpPluginException.TransferDisposition.UNKNOWN);
        assertEquals(FtpPluginException.externalDisposition(false, false, false),
            ExternalEffectDisposition.NOT_STARTED);
        assertEquals(FtpPluginException.externalDisposition(true, false, false),
            ExternalEffectDisposition.UNKNOWN);
        assertEquals(FtpPluginException.externalDisposition(true, true, false),
            ExternalEffectDisposition.CONFIRMED);
        assertEquals(FtpPluginException.externalDisposition(true, false, true),
            ExternalEffectDisposition.FAILED);
        assertEquals(FtpPluginException.disposition(false, true, false),
            FtpPluginException.TransferDisposition.CONFIRMED);
        assertEquals(FtpPluginException.disposition(true, false, true),
            FtpPluginException.TransferDisposition.FAILED);
        assertEquals(FtpPluginException.disposition(true, true, true),
            FtpPluginException.TransferDisposition.CONFIRMED,
            "A confirmed server completion remains authoritative after later cleanup failure");
    }

    @Test
    public void testLegacyConstructorsHaveNoTransferDisposition() {
        assertNull(new FtpPluginException("FTP failed").getTransferDisposition());
        assertNull(new FtpPluginException("FTP failed").getExternalEffectDisposition());
        RuntimeException cause = new RuntimeException("FTP failed");
        FtpPluginException wrapped = new FtpPluginException(cause);
        assertNull(wrapped.getTransferDisposition());
        assertNull(wrapped.getExternalEffectDisposition());
        assertEquals(wrapped.getMessage(), cause.toString(),
            "The legacy cause constructor must retain Throwable's original message semantics");
    }

    @Test
    public void testConstructorWithNullMessage() {
        FtpPluginException exception = new FtpPluginException((String) null);
        
        assertNull(exception.getMessage());
        assertNull(exception.getCause());
    }

    @Test
    public void testConstructorWithNullCause() {
        FtpPluginException exception = new FtpPluginException((Throwable) null);
        
        assertNull(exception.getCause());
    }

    @Test
    public void testConstructorWithNullMessageAndCause() {
        FtpPluginException exception = new FtpPluginException(null, null);
        
        assertNull(exception.getMessage());
        assertNull(exception.getCause());
    }

    @Test
    public void testInheritance() {
        FtpPluginException exception = new FtpPluginException("Test");
        
        assertTrue(exception instanceof PluginException);
        assertTrue(exception instanceof Exception);
        assertTrue(exception instanceof Throwable);
    }
}










