package org.webharvest.plugin.ftp;

import org.apache.commons.net.ftp.FTPClient;
import org.testng.annotations.Test;
import org.webharvest.runtime.session.ExecutionDeadline;
import org.webharvest.runtime.session.ExecutionOwner;

import java.time.Duration;

import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertTrue;
import static org.testng.Assert.assertEquals;

public class FtpClientFactoryTest {

    @Test
    public void factoryRejectsLegacyPasvAddressTrustOverride() {
        String property = FTPClient.FTP_IP_ADDRESS_FROM_PASV_RESPONSE;
        String previous = System.getProperty(property);
        try {
            System.setProperty(property, "true");

            FTPClient legacyClient = new FTPClient();
            assertTrue(legacyClient.isIpAddressFromPasvResponse(),
                    "Test must prove the legacy system property enables the unsafe behavior");

            FTPClient safeClient = FtpClientFactory.create();
            assertFalse(safeClient.isIpAddressFromPasvResponse(),
                    "WebHarvest FTP clients must ignore the server-advertised PASV address");
        } finally {
            if (previous == null) {
                System.clearProperty(property);
            } else {
                System.setProperty(property, previous);
            }
        }
    }
    @Test
    public void factoryConfiguresFiniteTransportTimeouts() {
        FTPClient client = FtpClientFactory.create();

        assertEquals(client.getConnectTimeout(), FtpClientFactory.CONNECT_TIMEOUT_MILLIS);
        assertEquals(client.getDefaultTimeout(), FtpClientFactory.CONTROL_TIMEOUT_MILLIS);
        assertEquals(client.getDataTimeout().toMillis(), (long) FtpClientFactory.DATA_TIMEOUT_MILLIS);
    }

    @Test
    public void factoryCapsAllTransportTimeoutsToRemainingExecutionBudget() {
        ExecutionOwner owner = new ExecutionOwner("ftp-test-runtime", "ftp-test-session", 1);
        ExecutionDeadline deadline = ExecutionDeadline.after(owner, Duration.ofSeconds(2));

        FTPClient client = FtpClientFactory.create(deadline);

        assertTrue(client.getConnectTimeout() > 0);
        assertTrue(client.getConnectTimeout() <= 2_000);
        assertTrue(client.getDefaultTimeout() > 0);
        assertTrue(client.getDefaultTimeout() <= 2_000);
        assertTrue(client.getDataTimeout().toMillis() > 0);
        assertTrue(client.getDataTimeout().toMillis() <= 2_000L);
    }

    @Test
    public void factoryPreservesConfiguredTimeoutsForUnboundedExecution() {
        ExecutionOwner owner = new ExecutionOwner("ftp-test-runtime", "ftp-test-session", 1);
        ExecutionDeadline deadline = ExecutionDeadline.unbounded(owner);

        FTPClient client = FtpClientFactory.create(deadline);

        assertEquals(client.getConnectTimeout(), FtpClientFactory.CONNECT_TIMEOUT_MILLIS);
        assertEquals(client.getDefaultTimeout(), FtpClientFactory.CONTROL_TIMEOUT_MILLIS);
        assertEquals(client.getDataTimeout().toMillis(), (long) FtpClientFactory.DATA_TIMEOUT_MILLIS);
    }

    @Test
    public void factoryPreservesShorterConfiguredConnectTimeoutWhenBudgetIsLonger() {
        ExecutionOwner owner = new ExecutionOwner("ftp-test-runtime", "ftp-test-session", 1);
        ExecutionDeadline deadline = ExecutionDeadline.after(owner, Duration.ofSeconds(20));

        FTPClient client = FtpClientFactory.create(deadline);

        assertEquals(client.getConnectTimeout(), FtpClientFactory.CONNECT_TIMEOUT_MILLIS);
        assertTrue(client.getDefaultTimeout() > FtpClientFactory.CONNECT_TIMEOUT_MILLIS);
        assertTrue(client.getDefaultTimeout() <= 20_000);
        assertTrue(client.getDataTimeout().toMillis() > FtpClientFactory.CONNECT_TIMEOUT_MILLIS);
        assertTrue(client.getDataTimeout().toMillis() <= 20_000L);
    }

    @Test
    public void factoryRejectsExpiredExecutionBeforeOpeningFtpConnection() {
        ExecutionOwner owner = new ExecutionOwner("ftp-test-runtime", "ftp-test-session", 1);
        ExecutionDeadline deadline = ExecutionDeadline.after(owner, Duration.ZERO);

        try {
            FtpClientFactory.create(deadline);
            throw new AssertionError("An expired execution must not create an FTP transport");
        } catch (IllegalStateException expected) {
            assertTrue(expected.getMessage().contains("deadline expired"));
        }
    }

}
