/*
 * Copyright (c) 2006-2026 the original author or authors.
 */

package org.webharvest.semantic;

import java.io.IOException;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.atomic.AtomicInteger;

import org.testng.annotations.BeforeMethod;
import org.testng.annotations.Test;
import org.webharvest.definition.Config;
import org.webharvest.definition.PluginConfigurationTree;
import org.webharvest.runtime.registry.RuntimePluginRegistryGeneration;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertNotNull;
import static org.testng.Assert.assertTrue;

/**
 * Security regressions for configuration XML loaded on the generation-bound execution path
 * ({@link GenerationBoundConfigLoader} as used from
 * {@link org.webharvest.runtime.service.WebHarvestServiceImpl#executeWithGenerationBoundValidation}).
 *
 * <p>Uses the same {@link org.webharvest.definition.StreamingXmlParser} production parser as runtime
 * config loading; these tests prove that admission-time reload cannot bypass XXE/XInclude hardening.</p>
 */
public class GenerationBoundConfigLoaderSecurityTest {

    private static final String CORE_NS = "http://org.webharvest/schema/2.1/core";

    private RuntimePluginRegistryGeneration generation;

    @BeforeMethod
    public void setUp() {
        generation = RuntimePluginRegistryGeneration.bootstrapBuiltIn("genbound-config-security");
    }

    @Test(groups = {"unit", "security", "parser"})
    public void load_rejectsExternalGeneralEntityWithoutExposingLocalFileContent() throws Exception {
        Path secret = Files.createTempFile("webharvest-genbound-xxe-", ".txt");
        String marker = "WEBHARVEST_GENBOUND_XXE_MUST_NOT_BE_READ";
        try {
            Files.write(secret, marker.getBytes(StandardCharsets.UTF_8));
            String xml = "<!DOCTYPE config [<!ENTITY xxe SYSTEM \"" + secret.toUri()
                    + "\">]><config xmlns=\"" + CORE_NS + "\">&xxe;</config>";
            assertLoadRejectsWithoutMarker(xml, marker);
        } finally {
            Files.deleteIfExists(secret);
        }
    }

    @Test(groups = {"unit", "security", "parser"})
    public void load_rejectsExternalDtdWithoutMakingNetworkRequest() throws Exception {
        AtomicInteger requests = new AtomicInteger();
        ServerSocket server = new ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"));
        server.setSoTimeout(1000);
        Thread responder = new Thread(() -> {
            try (Socket socket = server.accept()) {
                requests.incrementAndGet();
                socket.getOutputStream().write(
                        "HTTP/1.1 200 OK\r\nContent-Length: 0\r\nConnection: close\r\n\r\n"
                                .getBytes(StandardCharsets.US_ASCII));
            } catch (IOException ignored) {
                // No connection is expected.
            }
        }, "genbound-xxe-http-listener");
        responder.setDaemon(true);
        responder.start();

        try {
            String xml = "<!DOCTYPE config SYSTEM \"http://127.0.0.1:"
                    + server.getLocalPort() + "/external.dtd\">"
                    + "<config xmlns=\"" + CORE_NS + "\"/>";
            assertLoadRejects(xml);
            responder.join(1500);
            assertFalse(responder.isAlive(), "The bounded listener should finish");
            assertEquals(requests.get(), 0,
                    "Load must reject the DOCTYPE before opening an external connection");
        } finally {
            server.close();
            responder.join(2000);
        }
    }

    @Test(groups = {"unit", "security", "parser"})
    public void load_rejectsParameterEntitiesAndExpansionBomb() throws Exception {
        Path parameterEntityFile = Files.createTempFile("webharvest-genbound-parameter-", ".dtd");
        try {
            Files.write(parameterEntityFile,
                    "<!ENTITY leaked \"WEBHARVEST_GENBOUND_PARAMETER_ENTITY_MUST_NOT_BE_READ\">"
                            .getBytes(StandardCharsets.UTF_8));
            String parameterEntity = "<!DOCTYPE config [<!ENTITY % external SYSTEM \""
                    + parameterEntityFile.toUri() + "\"> %external;]>"
                    + "<config xmlns=\"" + CORE_NS + "\">&leaked;</config>";
            String expansion = "<!DOCTYPE config [<!ENTITY a \"1234567890\">"
                    + "<!ENTITY b \"&a;&a;&a;&a;&a;&a;&a;&a;&a;&a;\">]>"
                    + "<config xmlns=\"" + CORE_NS + "\">&b;</config>";

            assertLoadRejects(parameterEntity);
            assertLoadRejects(expansion);
        } finally {
            Files.deleteIfExists(parameterEntityFile);
        }
    }

    @Test(groups = {"unit", "security", "parser"})
    public void load_rejectsOrDoesNotExpandExternalXInclude() throws Exception {
        Path payload = Files.createTempFile("webharvest-genbound-xinclude-", ".xml");
        String marker = "GENBOUND_XINCLUDE_FILE_MUST_NOT_EXPAND";
        try {
            Files.write(payload, ("<constant xmlns=\"" + CORE_NS + "\">" + marker + "</constant>")
                    .getBytes(StandardCharsets.UTF_8));
            String xml = "<config xmlns=\"" + CORE_NS + "\" xmlns:xi=\"http://www.w3.org/2001/XInclude\">"
                    + "<xi:include href=\"" + payload.toUri() + "\" parse=\"xml\"/>"
                    + "</config>";
            assertLoadRejectsWithoutMarker(xml, marker);
        } finally {
            Files.deleteIfExists(payload);
        }
    }

    private static boolean treeTextContains(PluginConfigurationTree tree, String marker) {
        if (tree == null) {
            return false;
        }
        String text = tree.getConfiguration().getProperty("_textContent");
        if (text != null && text.contains(marker)) {
            return true;
        }
        for (PluginConfigurationTree child : tree.getChildren()) {
            if (treeTextContains(child, marker)) {
                return true;
            }
        }
        return false;
    }

    private void assertLoadRejectsWithoutMarker(String xml, String marker) {
        try {
            Config config = GenerationBoundConfigLoader.load(xml, generation);
            assertFalse(treeTextContains(config.getConfigurationTree(), marker),
                    "Unsafe XML must not expose local file content in the configuration tree");
            throw new AssertionError("Expected generation-bound config load to reject unsafe XML");
        } catch (IllegalArgumentException expected) {
            assertNotNull(expected.getMessage());
            assertFalse(containsMarker(expected, marker),
                    "Failure path must not embed attacker-controlled file or entity content");
        }
    }

    private static boolean containsMarker(Throwable failure, String marker) {
        for (Throwable cursor = failure; cursor != null; cursor = cursor.getCause()) {
            if (String.valueOf(cursor.getMessage()).contains(marker)) {
                return true;
            }
        }
        return false;
    }

    private void assertLoadRejects(String xml) {
        try {
            GenerationBoundConfigLoader.load(xml, generation);
            throw new AssertionError("Expected generation-bound config load to reject unsafe XML");
        } catch (IllegalArgumentException expected) {
            assertNotNull(expected.getMessage());
        }
    }
}