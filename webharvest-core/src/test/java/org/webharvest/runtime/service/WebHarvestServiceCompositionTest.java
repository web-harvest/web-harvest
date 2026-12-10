package org.webharvest.runtime.service;

import com.google.inject.Guice;
import com.google.inject.Injector;
import org.testng.annotations.Test;
import org.webharvest.ioc.ScraperModule;
import org.webharvest.runtime.composition.CoreRuntime;
import org.webharvest.runtime.composition.SynchronousRuntimeEventPort;
import org.webharvest.runtime.session.SessionRegistryImpl;

import java.util.concurrent.Executors;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;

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
