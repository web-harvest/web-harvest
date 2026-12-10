package org.webharvest.runtime.service;

import com.google.inject.Guice;
import com.google.inject.Injector;
import org.testng.annotations.Test;
import org.webharvest.definition.Config;
import org.webharvest.definition.FileConfigSource;
import org.webharvest.definition.StreamingXmlParser;
import org.webharvest.definition.XMLConfig;
import org.webharvest.ioc.ScraperModule;
import org.webharvest.runtime.composition.CoreRuntime;
import org.webharvest.runtime.composition.SynchronousRuntimeEventPort;
import org.webharvest.runtime.session.SessionRegistryImpl;
import org.webharvest.runtime.session.ScraperSession;
import org.webharvest.runtime.session.SessionStatus;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.Executors;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertNotNull;
import static org.testng.Assert.assertSame;
import static org.testng.Assert.assertTrue;

/** Paired composition checks for plain-Java Core and the existing Guice host. */
public class WebHarvestServiceCompositionTest {

    @Test
    public void plainJavaDefaultServiceUsesOneCoreRuntimeAndSynchronousEvents() throws Exception {
        WebHarvestServiceImpl service = new WebHarvestServiceImpl();
        try {
            CoreRuntime runtime = coreRuntime(service);
            assertNotNull(runtime, "Plain-Java service composition must create CoreRuntime");
            assertTrue(runtime.getEventPort() instanceof SynchronousRuntimeEventPort,
                "Plain-Java composition must use the neutral synchronous event port");
            assertSame(eventPort(service), runtime.getEventPort());
            for (Constructor<?> constructor : WebHarvestServiceImpl.class.getConstructors()) {
                for (Class<?> parameter : constructor.getParameterTypes()) {
                    assertFalse(parameter.getName().equals("com.google.common.eventbus.EventBus"));
                    assertFalse(parameter.getName().equals("com.google.inject.Injector"));
                    assertFalse(parameter.getName().endsWith("RuntimeRegistrationCoordinator"));
                }
            }
        } finally {
            service.shutdown();
        }
    }

    @Test
    public void plainJavaDefaultServiceExecutesMinimalConfigurationSuccessfully() throws Exception {
        Path configFile = Files.createTempFile("webharvest-plain-java-service-", ".xml");
        WebHarvestServiceImpl service = null;
        try {
            String xml = "<?xml version=\"1.0\" encoding=\"UTF-8\"?>"
                + "<config xmlns=\"http://org.webharvest/schema/2.1/core\">"
                + "<def var=\"result\" value=\"plain-java-service-completed\"/>"
                + "</config>";
            Files.write(configFile, xml.getBytes(StandardCharsets.UTF_8));
            Config config = new XMLConfig(
                new FileConfigSource(configFile.toFile()), new StreamingXmlParser());
            config.reload();

            service = new WebHarvestServiceImpl();
            ScraperSession session = service.executeAsync(config, null, null);

            assertTrue(session.awaitCompletion(5000L),
                "The default plain-Java service must finish executing the valid configuration");
            assertEquals(session.getStatus(), SessionStatus.COMPLETED,
                "The representative configuration must reach successful terminal completion");
            assertNotNull(session.getContext(),
                "A successfully executed session must expose its completed context");
            assertEquals(session.getContext().getVar("result").toString(),
                "plain-java-service-completed",
                "The configuration's observable result variable must be preserved");
        } finally {
            try {
                if (service != null) {
                    service.shutdown();
                }
            } finally {
                Files.deleteIfExists(configFile);
            }
        }
    }

    @Test
    public void nullHostEventPortSelectsCoreOwnedSynchronousDefault() throws Exception {
        WebHarvestServiceImpl service = new WebHarvestServiceImpl(
            Executors.newSingleThreadExecutor(), new SessionRegistryImpl(), null);
        try {
            assertTrue(eventPort(service) instanceof SynchronousRuntimeEventPort,
                "A missing host event port must select CoreRuntime's plain-Java default");
        } finally {
            service.shutdown();
        }
    }

    @Test
    public void guiceHostProvidesServiceThroughNeutralRuntimePorts() throws Exception {
        Injector injector = Guice.createInjector(new ScraperModule(System.getProperty("user.dir")));
        WebHarvestService service = injector.getInstance(WebHarvestService.class);
        try {
            assertTrue(service instanceof WebHarvestServiceImpl);
            CoreRuntime runtime = coreRuntime((WebHarvestServiceImpl) service);
            assertNotNull(runtime, "Guice host composition must still create one CoreRuntime");
            assertSame(eventPort((WebHarvestServiceImpl) service), runtime.getEventPort());
        } finally {
            service.shutdown();
        }
    }

    private static CoreRuntime coreRuntime(WebHarvestServiceImpl service) throws Exception {
        Field field = WebHarvestServiceImpl.class.getDeclaredField("coreRuntime");
        field.setAccessible(true);
        return (CoreRuntime) field.get(service);
    }

    private static Object eventPort(WebHarvestServiceImpl service) throws Exception {
        Field field = WebHarvestServiceImpl.class.getDeclaredField("eventPort");
        field.setAccessible(true);
        return field.get(service);
    }
}
