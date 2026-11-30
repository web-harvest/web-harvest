/*
 * Copyright (c) 2006-2025 the original author or authors.
 */

package org.webharvest.definition;

import java.io.IOException;
import java.io.StringReader;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.atomic.AtomicInteger;

import org.testng.annotations.BeforeMethod;
import org.testng.annotations.Test;
import org.webharvest.exception.ParserException;

import static org.testng.Assert.*;

/**
 * Security regressions for the actual runtime XML parser. These tests exercise
 * StreamingXmlParser.parseToTree rather than a separately configured SAX harness.
 */
public class StreamingXmlParserSecurityTest {

    private StreamingXmlParser parser;

    @BeforeMethod
    public void setUp() {
        parser = new StreamingXmlParser();
    }

    @Test(groups = {"unit", "security", "parser"})
    public void rejectsExternalGeneralEntityWithoutExposingLocalFileContent() throws Exception {
        Path secret = Files.createTempFile("webharvest-xxe-", ".txt");
        String marker = "WEBHARVEST_XXE_MUST_NOT_BE_READ";
        try {
            Files.write(secret, marker.getBytes(StandardCharsets.UTF_8));
            String xml = "<!DOCTYPE config [<!ENTITY xxe SYSTEM \"" + secret.toUri()
                + "\">]><config>&xxe;</config>";

            assertParserRejects(xml);
        } finally {
            Files.deleteIfExists(secret);
        }
    }

    @Test(groups = {"unit", "security", "parser"})
    public void rejectsExternalDtdWithoutMakingNetworkRequest() throws Exception {
        final AtomicInteger requests = new AtomicInteger();
        final ServerSocket server = new ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"));
        server.setSoTimeout(1000);
        Thread responder = new Thread(() -> {
            try (Socket socket = server.accept()) {
                requests.incrementAndGet();
                socket.getOutputStream().write(
                    "HTTP/1.1 200 OK\r\nContent-Length: 0\r\nConnection: close\r\n\r\n"
                        .getBytes(StandardCharsets.US_ASCII));
            } catch (IOException ignored) {
                // No connection is expected; the accept timeout or server close ends the listener.
            }
        }, "xxe-test-http-listener");
        responder.setDaemon(true);
        responder.start();

        try {
            String xml = "<!DOCTYPE config SYSTEM \"http://127.0.0.1:"
                + server.getLocalPort() + "/external.dtd\"><config/>";
            assertParserRejects(xml);
            responder.join(1500);
            assertFalse(responder.isAlive(), "The bounded listener should finish");
            assertEquals(requests.get(), 0,
                "The parser must reject the DOCTYPE before opening an external connection");
        } finally {
            server.close();
            responder.join(2000);
        }
    }

    @Test(groups = {"unit", "security", "parser"})
    public void rejectsParameterEntitiesAndInternalEntityExpansion() throws Exception {
        Path parameterEntityFile = Files.createTempFile("webharvest-xxe-parameter-", ".dtd");
        try {
            Files.write(parameterEntityFile,
                "<!ENTITY leaked \"WEBHARVEST_PARAMETER_ENTITY_MUST_NOT_BE_READ\">"
                    .getBytes(StandardCharsets.UTF_8));
            String parameterEntity = "<!DOCTYPE config [<!ENTITY % external SYSTEM \""
                + parameterEntityFile.toUri() + "\"> %external;]><config>&leaked;</config>";
            String expansion = "<!DOCTYPE config [<!ENTITY a \"1234567890\">"
                + "<!ENTITY b \"&a;&a;&a;&a;&a;&a;&a;&a;&a;&a;\">]>"
                + "<config>&b;</config>";

            assertParserRejects(parameterEntity);
            assertParserRejects(expansion);
        } finally {
            Files.deleteIfExists(parameterEntityFile);
        }
    }

    @Test(groups = {"unit", "security", "parser"})
    public void acceptsConfigurationExactlyAtInputLimit() {
        final int maximumCharacters = 5 * 1024 * 1024;
        final String openingTag = "<config>";
        final String closingTag = "</config>";
        StringBuilder xml = new StringBuilder(maximumCharacters);
        xml.append(openingTag);
        for (int i = openingTag.length() + closingTag.length();
                i < maximumCharacters; i++) {
            xml.append('x');
        }
        xml.append(closingTag);

        assertEquals(xml.length(), maximumCharacters);
        assertNotNull(parser.parseToTree(new BufferConfigSource(xml.toString())));
    }

    @Test(groups = {"unit", "security", "parser"})
    public void boundedReaderAccountsForSkippedCharacters() throws Exception {
        StreamingXmlParser.BoundedReader reader =
            new StreamingXmlParser.BoundedReader(new StringReader("123456"), 5);
        assertEquals(reader.skip(5), 5L);
        assertEquals(reader.read(), -1);
        reader.close();

        StreamingXmlParser.BoundedReader oversized =
            new StreamingXmlParser.BoundedReader(new StringReader("123456"), 5);
        try {
            oversized.skip(6);
            fail("Skipping beyond the configured input limit must fail");
        } catch (IOException expected) {
            assertTrue(expected.getMessage().contains("character limit"));
        } finally {
            oversized.close();
        }
    }

    @Test(groups = {"unit", "security", "parser"})
    public void rejectsConfigurationLargerThanInputLimit() {
        StringBuilder xml = new StringBuilder(5 * 1024 * 1024 + 32);
        xml.append("<config><constant>");
        while (xml.length() <= 5 * 1024 * 1024) {
            xml.append('x');
        }
        xml.append("</constant></config>");

        assertParserRejects(xml.toString());
    }

    @Test(groups = {"unit", "security", "parser"})
    public void rejectsExcessiveElementNesting() {
        StringBuilder xml = new StringBuilder("<config>");
        for (int i = 0; i < 260; i++) {
            xml.append("<nested>");
        }
        for (int i = 0; i < 260; i++) {
            xml.append("</nested>");
        }
        xml.append("</config>");

        assertParserRejects(xml.toString());
    }

    private void assertParserRejects(final String xml) {
        try {
            PluginConfigurationTree tree = parser.parseToTree(new BufferConfigSource(xml));
            fail("Expected the runtime XML parser to reject the unsafe/oversized document; got: " + tree);
        } catch (ParserException expected) {
            assertNotNull(expected.getCause(), "ParserException should retain the parser failure");
        }
    }
}
