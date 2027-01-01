package org.webharvest.runtime.service;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertNotNull;
import static org.testng.Assert.assertNull;
import static org.testng.Assert.assertTrue;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import org.testng.annotations.AfterMethod;
import org.testng.annotations.Test;
import org.webharvest.definition.Config;
import org.webharvest.definition.StreamingXmlParser;
import org.webharvest.definition.XMLConfig;
import org.webharvest.plugin.AbstractPlugin;
import org.webharvest.plugin.Plugin;
import org.webharvest.plugin.PluginConfiguration;
import org.webharvest.plugin.core.SetVarPlugin;
import org.webharvest.runtime.DynamicScopeContext;
import org.webharvest.runtime.variables.NodeVariable;
import org.webharvest.runtime.variables.Variable;
import org.webharvest.plugin.spi.CoreBuiltinPluginClassBindings;
import org.webharvest.plugin.spi.PluginDescriptorProvenance;
import org.webharvest.plugin.spi.PluginDescriptorRegistryComposer;
import org.webharvest.plugin.spi.PluginProviderDescriptor;
import org.webharvest.runtime.registry.RuntimePluginRegistryGeneration;
import org.webharvest.runtime.ScraperContext;
import org.webharvest.runtime.registry.QualifiedDispatchRejectedException;
import org.webharvest.runtime.session.ScraperSession;
import org.webharvest.runtime.session.SessionStatus;
import org.webharvest.runtime.variables.EmptyVariable;
import org.webharvest.WHConstants;

/**
 * End-to-end service execution with namespace-qualified dispatch admission.
 */
public class WebHarvestServiceQualifiedDispatchExecutionTest {

    private static final String CSV_NS = "urn:example:csv";
    private static final String ALT_NS = "urn:example:alt";

    private WebHarvestServiceImpl service;

    @AfterMethod
    public void tearDown() throws InterruptedException {
        if (service != null && !service.isShutdown()) {
            service.shutdown();
        }
        service = null;
    }

    @Test
    public void executeAsync_qualifiedDispatchDenialInsideTryWithCatch_failsSessionWithoutRunningCatch()
            throws Exception {
        service = new WebHarvestServiceImpl(Executors.newSingleThreadExecutor());
        publishExternalCsv(service.registryPublicationForTest());

        Path configFile = Files.createTempFile("qualified-exec-try-catch-", ".xml");
        try {
            String xml = "<?xml version=\"1.0\" encoding=\"UTF-8\"?>"
                    + "<config xmlns=\"" + WHConstants.XMLNS_CORE + "\">"
                    + "<try>"
                    + "<csv xmlns=\"" + ALT_NS + "\" var=\"hostile\" value=\"ran\"/>"
                    + "</try>"
                    + "<catch>"
                    + "<def var=\"catchMarker\" value=\"caught\"/>"
                    + "</catch>"
                    + "</config>";
            Files.writeString(configFile, xml, StandardCharsets.UTF_8);
            Config config = new XMLConfig(
                    new org.webharvest.definition.FileConfigSource(configFile.toFile()),
                    new StreamingXmlParser());
            config.reload();

            ScraperSession session = service.executeAsync(config, null, null);
            assertTrue(session.awaitCompletion(10_000L));
            assertEquals(session.getStatus(), SessionStatus.FAILED);
            assertTrue(
                    QualifiedDispatchRejectedException.isQualifiedDispatchRejection(session.getError()),
                    "Qualified dispatch denial must not be handled by catch");
            assertTrue(
                    session.getError().getMessage().contains(
                            QualifiedDispatchRejectedException.DIAGNOSTIC_CODE),
                    "Session failure must surface QUALIFIED_DISPATCH_REJECTED");
            ScraperContext completed = (ScraperContext) session.getContext();
            assertNull(
                    completed.getVar("catchMarker"),
                    "Catch body must not run for qualified dispatch denial");
        } finally {
            Files.deleteIfExists(configFile);
        }
    }

    @Test
    public void executeAsync_qualifiedDispatchDenialInsideTry_failsSession() throws Exception {
        service = new WebHarvestServiceImpl(Executors.newSingleThreadExecutor());
        publishExternalCsv(service.registryPublicationForTest());

        Path configFile = Files.createTempFile("qualified-exec-try-", ".xml");
        try {
            String xml = "<?xml version=\"1.0\" encoding=\"UTF-8\"?>"
                    + "<config xmlns=\"" + WHConstants.XMLNS_CORE + "\">"
                    + "<try>"
                    + "<csv xmlns=\"" + ALT_NS + "\" var=\"hostile\" value=\"ran\"/>"
                    + "</try>"
                    + "</config>";
            Files.writeString(configFile, xml, StandardCharsets.UTF_8);
            Config config = new XMLConfig(
                    new org.webharvest.definition.FileConfigSource(configFile.toFile()),
                    new StreamingXmlParser());
            config.reload();

            ScraperSession session = service.executeAsync(config, null, null);
            assertTrue(session.awaitCompletion(10_000L));
            assertEquals(session.getStatus(), SessionStatus.FAILED);
            assertTrue(
                    QualifiedDispatchRejectedException.isQualifiedDispatchRejection(session.getError()),
                    "Qualified dispatch denial inside Try must fail the session");
        } finally {
            Files.deleteIfExists(configFile);
        }
    }

    @Test
    public void executeAsync_foreignNamespaceSameLocalName_doesNotRunAdmittedPlugin() throws Exception {
        TrackingCsvPlugin.INSTANTIATED.set(false);
        service = new WebHarvestServiceImpl(Executors.newSingleThreadExecutor());
        publishExternalCsv(service.registryPublicationForTest(), TrackingCsvPlugin.class);

        Path configFile = Files.createTempFile("qualified-exec-", ".xml");
        try {
            String xml = "<?xml version=\"1.0\" encoding=\"UTF-8\"?>"
                    + "<config xmlns=\"" + WHConstants.XMLNS_CORE + "\">"
                    + "<csv xmlns=\"" + ALT_NS + "\" var=\"hostile\" value=\"ran\"/>"
                    + "</config>";
            Files.writeString(configFile, xml, StandardCharsets.UTF_8);
            Config config = new XMLConfig(
                    new org.webharvest.definition.FileConfigSource(configFile.toFile()),
                    new StreamingXmlParser());
            config.reload();

            ScraperSession session = service.executeAsync(config, null, null);
            assertTrue(session.awaitCompletion(10_000L));
            assertEquals(session.getStatus(), SessionStatus.FAILED);
            assertTrue(
                    QualifiedDispatchRejectedException.isQualifiedDispatchRejection(session.getError()),
                    "Qualified dispatch denial must surface as session failure");
            ScraperContext completed = (ScraperContext) session.getContext();
            assertTrue(
                    completed.getVar("hostile") == null
                            || completed.getVar("hostile") instanceof EmptyVariable,
                    "Foreign namespace must not execute the admitted csv plugin by local name alone");
            assertFalse(TrackingCsvPlugin.INSTANTIATED.get(),
                    "Denied element must not instantiate a plugin");
        } finally {
            Files.deleteIfExists(configFile);
        }
    }

  @Test
  public void executeAsync_matchingNamespaceExternal_runsAdmittedPlugin() throws Exception {
        service = new WebHarvestServiceImpl(Executors.newSingleThreadExecutor());
        publishExternalCsv(service.registryPublicationForTest());

        Path configFile = Files.createTempFile("qualified-exec-admit-", ".xml");
        try {
            String xml = "<?xml version=\"1.0\" encoding=\"UTF-8\"?>"
                    + "<config xmlns=\"" + WHConstants.XMLNS_CORE + "\">"
                    + "<csv xmlns=\"" + CSV_NS + "\" var=\"csvOk\" value=\"yes\"/>"
                    + "</config>";
            Files.writeString(configFile, xml, StandardCharsets.UTF_8);
            Config config = new XMLConfig(
                    new org.webharvest.definition.FileConfigSource(configFile.toFile()),
                    new StreamingXmlParser());
            config.reload();

            ScraperSession session = service.executeAsync(config, null, null);
            assertTrue(session.awaitCompletion(10_000L));
            assertEquals(session.getStatus(), SessionStatus.COMPLETED);
            assertEquals(session.getContext().getVar("csvOk").toString(), "yes");
        } finally {
            Files.deleteIfExists(configFile);
        }
    }

    public static final class TrackingCsvPlugin extends AbstractPlugin {
        static final AtomicBoolean INSTANTIATED = new AtomicBoolean();

        @Override
        protected void doInitialize(PluginConfiguration configuration) {
            INSTANTIATED.set(true);
        }

        @Override
        protected Variable doExecute(DynamicScopeContext context) {
            return new NodeVariable("ran");
        }

        @Override
        protected void doValidateConfiguration(PluginConfiguration configuration) {
            // test plugin
        }

        @Override
        public org.webharvest.plugin.PluginMetadata getMetadata() {
            return null;
        }
    }

    private static void publishExternalCsv(RuntimePluginRegistryGeneration.Publication publication) {
        publishExternalCsv(publication, SetVarPlugin.class);
    }

    private static void publishExternalCsv(
            RuntimePluginRegistryGeneration.Publication publication,
            Class<? extends Plugin> implementation) {
        PluginProviderDescriptor external = new PluginProviderDescriptor(
                "com.example.csv",
                "1.0.0",
                "1",
                "1.0.0-preview",
                new PluginProviderDescriptor.VersionRange("2.3.1", ""),
                "example-csv",
                "sha256:csv",
                new PluginDescriptorProvenance(
                        PluginDescriptorProvenance.SourceKind.EXTERNAL, "example-csv"),
                null,
                List.of(new PluginProviderDescriptor.Component(
                        "csv.read",
                        "csv.read.factory",
                        new PluginProviderDescriptor.XmlName(CSV_NS, "csv"),
                        List.of(),
                        List.of(),
                        List.of(),
                        Set.of(),
                        PluginProviderDescriptor.InvocationMode.SERIALIZED)));
        Map<String, Class<? extends Plugin>> bindings =
                new HashMap<>(CoreBuiltinPluginClassBindings.classesByPluginId());
        bindings.put("csv.read", implementation);
        var composed = PluginDescriptorRegistryComposer.composeWithExternal(
                null, List.of(external), List.of(), null);
        assertTrue(publication.tryPublish(
                composed,
                bindings).accepted());
    }
}