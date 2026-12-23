package org.webharvest.utils;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertNotNull;
import static org.testng.Assert.assertNull;
import static org.testng.Assert.fail;

import java.io.File;
import java.io.IOException;
import java.io.OutputStream;
import java.io.UnsupportedEncodingException;
import java.net.InetSocketAddress;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

import org.testng.annotations.Test;

import com.sun.net.httpserver.HttpServer;

/**
 * Remaining reachable {@link CommonUtil} public contracts after the
 * serializeItem and remaining-branch characterization increments.
 *
 * <p>These tests record current behavior. They do not change production
 * utility semantics.</p>
 */
public class CommonUtilResidualReachableBranchContractTest {

    @Test
    public void defaultConstructorCanBeInstantiated() {
        assertNotNull(new CommonUtil());
    }

    @Test
    public void readStringFromUrlUsesUtf8WhenContentTypeIsMissing() throws Exception {
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/plain", exchange -> {
            byte[] body = "Zażółć".getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200, body.length);
            try (OutputStream output = exchange.getResponseBody()) {
                output.write(body);
            }
        });
        server.start();
        try {
            String url = "http://127.0.0.1:" + server.getAddress().getPort() + "/plain";
            assertEquals(CommonUtil.readStringFromUrl(new URL(url)), "Zażółć");
        } finally {
            server.stop(0);
        }
    }

    @Test(expectedExceptions = NullPointerException.class)
    public void fullUrlRejectsANullLink() {
        CommonUtil.fullUrl("http://example.com/page.html", null);
    }

    @Test
    public void fullUrlLeavesNonHierarchicalBaseUnnormalizedAfterParentSegmentJoin() {
        assertEquals(
                CommonUtil.fullUrl("mailto:user@example.com", "../inbox"),
                "mailto:user@example.com/../inbox");
    }

    @Test
    public void readStringFromFileRejectsOversizedFiles() throws Exception {
        File actualFile = Files.createTempFile("wh-string-oversized-", ".txt").toFile();
        try {
            File oversizedFile = new File(actualFile.getAbsolutePath()) {
                @Override
                public long length() {
                    return (long) Integer.MAX_VALUE + 1L;
                }
            };

            try {
                CommonUtil.readStringFromFile(oversizedFile, "UTF-8");
                fail("Expected oversized file to be rejected");
            } catch (IOException expected) {
                assertEquals(expected.getMessage(), "File too big for loading into a String!");
            }
        } finally {
            Files.deleteIfExists(actualFile.toPath());
        }
    }

    @Test
    public void readStringFromFileReturnsNullWhenTheFileDisappearsAfterTheLengthCheck()
            throws Exception {
        File actualFile = Files.createTempFile("wh-disappear-", ".txt").toFile();
        try {
            File disappearingFile = new File(actualFile.getAbsolutePath()) {
                private int existsCalls;

                @Override
                public boolean exists() {
                    existsCalls++;
                    return existsCalls == 1;
                }

                @Override
                public long length() {
                    return 0L;
                }
            };

            assertNull(CommonUtil.readStringFromFile(disappearingFile, "UTF-8"));
        } finally {
            Files.deleteIfExists(actualFile.toPath());
        }
    }

    @Test(expectedExceptions = UnsupportedEncodingException.class)
    public void readStringFromFileRejectsUnsupportedCharsetAfterOpeningTheFile() throws Exception {
        File file = Files.createTempFile("wh-bad-charset-", ".txt").toFile();
        try {
            Files.write(file.toPath(), "content".getBytes(StandardCharsets.UTF_8));
            CommonUtil.readStringFromFile(file, "NOT_A_REAL_CHARSET");
        } finally {
            Files.deleteIfExists(file.toPath());
        }
    }

    @Test
    public void readBytesFromFileRejectsAShortReadAgainstTheReportedLength() throws Exception {
        File actualFile = Files.createTempFile("wh-short-read-", ".bin").toFile();
        try {
            Files.write(actualFile.toPath(), new byte[] {1, 2});
            File shortReadFile = new File(actualFile.getAbsolutePath()) {
                @Override
                public long length() {
                    return 5L;
                }
            };

            try {
                CommonUtil.readBytesFromFile(shortReadFile);
                fail("Expected an incomplete file read to be rejected");
            } catch (IOException expected) {
                assertEquals(
                        expected.getMessage(),
                        "Could not completely read the file " + shortReadFile.getName());
            }
        } finally {
            Files.deleteIfExists(actualFile.toPath());
        }
    }
}
