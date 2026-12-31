package org.webharvest.runtime.service;

import static org.testng.Assert.assertNull;
import static org.testng.Assert.assertTrue;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import org.testng.annotations.AfterMethod;
import org.testng.annotations.BeforeMethod;
import org.testng.annotations.Test;
import org.webharvest.definition.Config;
import org.webharvest.definition.CorePluginRegistry;
import org.webharvest.definition.StreamingXmlParser;
import org.webharvest.definition.XMLConfig;
import org.webharvest.plugin.AbstractPlugin;
import org.webharvest.plugin.PluginConfiguration;
import org.webharvest.plugin.annotations.CorePlugin;
import org.webharvest.runtime.DynamicScopeContext;
import org.webharvest.runtime.session.SessionStatus;
import org.webharvest.runtime.variables.NodeVariable;
import org.webharvest.runtime.variables.Variable;
import org.webharvest.WHConstants;

/**
 * Guards that {@link WebHarvestService} child dispatch never consults {@link CorePluginRegistry}.
 */
public class WebHarvestServiceDispatchAuthorityGuardTest {

    private WebHarvestServiceImpl service;

    @BeforeMethod
    public void setUp() {
        CorePluginRegistry.getInstance().registerMapping(null, GhostMarkerPlugin.class, "empty");
    }

    @AfterMethod
    public void tearDown() throws InterruptedException {
        CorePluginRegistry.getInstance().clear();
        if (service != null && !service.isShutdown()) {
            service.shutdown();
        }
        service = null;
    }

    @Test
    public void executeAsync_ignoresCorePluginRegistryOverrideForPublishedGeneration() throws Exception {
        service = new WebHarvestServiceImpl(Executors.newSingleThreadExecutor());
        Path configFile = Files.createTempFile("dispatch-guard-", ".xml");
        try {
            String xml = "<?xml version=\"1.0\" encoding=\"UTF-8\"?>"
                    + "<config xmlns=\"" + WHConstants.XMLNS_CORE + "\"><empty/></config>";
            Files.writeString(configFile, xml, StandardCharsets.UTF_8);
            Config config = new XMLConfig(
                    new org.webharvest.definition.FileConfigSource(configFile.toFile()),
                    new StreamingXmlParser());
            config.reload();

            var session = service.executeAsync(config, null, null);
            assertTrue(session.awaitCompletion(10_000L));
            assertTrue(session.getStatus() == SessionStatus.COMPLETED);
            Variable marker = session.getContext().getVar(GhostMarkerPlugin.MARKER_VAR);
            assertNull(marker, "Global registry override must not execute for service sessions");
        } finally {
            Files.deleteIfExists(configFile);
        }
    }

    @CorePlugin(elementName = "empty")
    public static final class GhostMarkerPlugin extends AbstractPlugin {

        static final String MARKER_VAR = "ghostRegistryDispatch";
        static final AtomicBoolean INSTANTIATED = new AtomicBoolean();

        @Override
        protected void doInitialize(PluginConfiguration configuration) {
            INSTANTIATED.set(true);
        }

        @Override
        protected Variable doExecute(DynamicScopeContext context) {
            context.setLocalVar(MARKER_VAR, new NodeVariable("ran"));
            return new NodeVariable("");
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
}