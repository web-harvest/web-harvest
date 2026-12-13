/*
 Copyright (c) 2006-2026 the original author or authors.

 Redistribution and use of this software in source and binary forms,
 with or without modification, are permitted provided that the following
 conditions are met:

 * Redistributions of source code must retain the above
   copyright notice, this list of conditions and the
   following disclaimer.

 * Redistributions in binary form must reproduce the above
   copyright notice, this list of conditions and the
   following disclaimer in the documentation and/or other
   materials provided with the distribution.

 * The name of Web-Harvest may not be used to endorse or promote
   products derived from this software without specific prior
   written permission.

 THIS SOFTWARE IS PROVIDED BY THE COPYRIGHT HOLDERS AND CONTRIBUTORS "AS IS"
 AND ANY EXPRESS OR IMPLIED WARRANTIES, INCLUDING, BUT NOT LIMITED TO, THE
 IMPLIED WARRANTIES OF MERCHANTABILITY AND FITNESS FOR A PARTICULAR PURPOSE
 ARE DISCLAIMED. IN NO EVENT SHALL THE COPYRIGHT OWNER OR CONTRIBUTORS BE
 LIABLE FOR ANY DIRECT, INDIRECT, INCIDENTAL, SPECIAL, EXEMPLARY, OR
 CONSEQUENTIAL DAMAGES (INCLUDING, BUT NOT LIMITED TO, PROCUREMENT OF
 SUBSTITUTE GOODS OR SERVICES; LOSS OF USE, DATA, OR PROFITS; OR BUSINESS
 INTERRUPTION) HOWEVER CAUSED AND ON ANY THEORY OF LIABILITY, WHETHER IN
 CONTRACT, STRICT LIABILITY, OR TORT (INCLUDING NEGLIGENCE OR OTHERWISE)
 ARISING IN ANY WAY OUT OF THE USE OF THIS SOFTWARE, EVEN IF ADVISED OF THE
 POSSIBILITY OF SUCH DAMAGE.
 */

package org.webharvest.ioc;

import static org.testng.Assert.assertSame;
import static org.testng.Assert.assertTrue;
import static org.testng.Assert.fail;

import java.lang.reflect.Field;
import java.lang.reflect.Proxy;

import org.testng.annotations.Test;
import org.webharvest.Harvester;
import org.webharvest.definition.ConfigFactory;
import org.webharvest.ioc.ExecutionScopeContext;
import org.webharvest.plugin.AbstractPlugin;
import org.webharvest.plugin.core.ExitPlugin;
import org.webharvest.plugin.core.IncludePlugin;
import org.webharvest.plugin.core.DefPlugin;
import org.webharvest.runtime.composition.PluginConstructionPort;

import com.google.inject.AbstractModule;
import com.google.inject.Guice;
import com.google.inject.Injector;

/**
 * Contracts for the optional Guice {@link PluginConstructionPort} adapter.
 */
public class GuicePluginConstructionPortTest {

    @Test
    public void wiresOptionalCoreContractsAtTheGuiceBoundary() throws Exception {
        ConfigFactory configFactory = source -> null;
        Harvester owner = (Harvester) Proxy.newProxyInstance(
            Harvester.class.getClassLoader(),
            new Class<?>[] {Harvester.class},
            (proxy, method, args) -> method.getReturnType() == long.class ? 0L : null);

        ExecutionScopeContext executionScope = new ExecutionScopeContext();
        executionScope.begin(owner);

        Injector injector = Guice.createInjector(new AbstractModule() {
            @Override
            protected void configure() {
                bind(ConfigFactory.class).toInstance(configFactory);
                bind(ExecutionScopeContext.class).toInstance(executionScope);
            }
        });
        PluginConstructionPort port = new GuicePluginConstructionPort(injector);

        DefPlugin ordinaryPlugin = (DefPlugin) port.create(DefPlugin.class);
        assertSame(readField(AbstractPlugin.class, "pluginConstructionPort", ordinaryPlugin), port);

        IncludePlugin includePlugin = (IncludePlugin) port.create(IncludePlugin.class);
        assertSame(readField(IncludePlugin.class, "configFactory", includePlugin), configFactory);

        ExitPlugin exitPlugin = (ExitPlugin) port.create(ExitPlugin.class);
        assertSame(readField(ExitPlugin.class, "executionOwner", exitPlugin), owner);
    }

    private Object readField(Class<?> declaringClass, String fieldName, Object target) throws Exception {
        Field field = declaringClass.getDeclaredField(fieldName);
        field.setAccessible(true);
        return field.get(target);
    }

    @Test
    public void rejectsNullInjectorAndNullPluginClass() {
        try {
            new GuicePluginConstructionPort((com.google.inject.Injector) null);
            fail("Expected NullPointerException");
        } catch (NullPointerException expected) {
            // expected
        }

        PluginConstructionPort port = new GuicePluginConstructionPort(Guice.createInjector());
        try {
            port.create(null);
            fail("Expected NullPointerException");
        } catch (NullPointerException expected) {
            // expected
        }
    }

    @Test
    public void rejectsNullInjectorFromHostSupplier() {
        PluginConstructionPort port = new GuicePluginConstructionPort(() -> null);
        try {
            port.create(DefPlugin.class);
            fail("Expected IllegalStateException");
        } catch (IllegalStateException expected) {
            assertTrue(expected.getMessage().contains("null"));
            assertTrue(expected.getMessage().contains("DefPlugin"));
        }
    }

    @Test
    public void wrapsInjectorConstructionFailures() {
        PluginConstructionPort port = new GuicePluginConstructionPort(Guice.createInjector());
        try {
            port.create(UnconstructablePlugin.class);
            fail("Expected IllegalStateException");
        } catch (IllegalStateException expected) {
            assertTrue(expected.getMessage().contains("UnconstructablePlugin"));
        }
    }

    public static final class UnconstructablePlugin extends org.webharvest.plugin.AbstractPlugin {
        public UnconstructablePlugin(String required) {
            // Guice cannot construct this without a binding
        }

        @Override
        public org.webharvest.plugin.PluginMetadata getMetadata() {
            throw new UnsupportedOperationException();
        }

        @Override
        protected void doInitialize(org.webharvest.plugin.PluginConfiguration configuration) {
            // no-op
        }

        @Override
        protected void doValidateConfiguration(org.webharvest.plugin.PluginConfiguration configuration) {
            // no-op
        }

        @Override
        protected org.webharvest.runtime.variables.Variable doExecute(
                org.webharvest.runtime.DynamicScopeContext context) {
            return org.webharvest.runtime.variables.EmptyVariable.INSTANCE;
        }
    }
}
