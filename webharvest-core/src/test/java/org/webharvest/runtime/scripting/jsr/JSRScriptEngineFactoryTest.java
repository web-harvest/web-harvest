/*
 Copyright (c) 2006-2025 the original author or authors.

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

package org.webharvest.runtime.scripting.jsr;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertNotNull;
import static org.testng.Assert.assertTrue;
import static org.testng.Assert.fail;

import org.testng.annotations.AfterMethod;
import org.testng.annotations.BeforeMethod;
import org.testng.annotations.Test;
import org.webharvest.runtime.scripting.ScriptEngine;
import org.webharvest.runtime.scripting.ScriptSource;
import org.webharvest.runtime.scripting.ScriptingLanguage;

// We can't do more as testing if engines for all scripting languages declared
// in web harvest documentation as supported are accessible...
public class JSRScriptEngineFactoryTest {

    private JSRScriptEngineFactory factory;

    @BeforeMethod
    public void setUp() {
        this.factory = new JSRScriptEngineFactory();
    }

    @AfterMethod
    public void tearDown() {
        this.factory = null;
    }

    @Test
    public void getJSRBeanshellEngine() {
        final ScriptEngine engine = factory.getEngine(
                new ScriptSource("a = 2", ScriptingLanguage.BEANSHELL));
        assertNotNull(engine, "Null script engine");
    }

    @Test
    public void getGroovyEngine() {
        final ScriptEngine engine = factory.getEngine(new ScriptSource(
                "def name = 'mashup'", ScriptingLanguage.GROOVY));
        assertNotNull(engine, "Null script engine");

        final javax.script.ScriptEngine jsr223Engine =
                new javax.script.ScriptEngineManager().getEngineByName("groovy");
        assertNotNull(jsr223Engine, "The Groovy JSR-223 provider alias must be registered");
        try {
            final Object result = jsr223Engine.eval("def value = 41; value + 1");
            assertTrue(result instanceof Number);
            assertEquals(((Number) result).intValue(), 42,
                    "The production Groovy provider must evaluate a basic expression");
        } catch (javax.script.ScriptException e) {
            throw new AssertionError("Groovy JSR-223 provider failed to evaluate a basic expression", e);
        }
    }

    @Test
    public void getJavascriptEngine() {
        // JavaScript is a declared runtime capability. Missing its JSR-223
        // provider must fail the build rather than silently skip this test.
        final ScriptEngine engine = factory.getEngine(new ScriptSource(
                "var x = 123", ScriptingLanguage.JAVASCRIPT));
        assertNotNull(engine, "JavaScript JSR-223 engine provider must be available");

        final javax.script.ScriptEngine jsEngine =
                new javax.script.ScriptEngineManager().getEngineByName("javascript");
        assertNotNull(jsEngine, "The standard JavaScript engine alias must be registered");
        try {
            final Object result = jsEngine.eval("var x = 123; x + 1;");
            assertTrue(result instanceof Number);
            assertEquals(((Number) result).intValue(), 124,
                    "The restored JavaScript provider must evaluate scripts");
        } catch (javax.script.ScriptException e) {
            throw new AssertionError("JavaScript provider failed to evaluate a basic expression", e);
        }
    }

    @Test
    public void engineStateDoesNotLeakAcrossIndependentEvaluationsOnTheSameWorker() {
        assertNoPreviousEvaluationState(ScriptingLanguage.BEANSHELL);
        assertNoPreviousEvaluationState(ScriptingLanguage.GROOVY);
    }

    @Test
    public void beanShellMethodDefinitionsDoNotLeakAcrossIndependentEvaluationsOnTheSameWorker() {
        final String canary = "webharvest-session-method-canary";
        final ScriptSource firstScript = new ScriptSource(
                "webHarvestSessionMethodCanary() { return \"" + canary + "\"; }; "
                        + "webHarvestSessionMethodCanary()",
                ScriptingLanguage.BEANSHELL);
        final Object firstResult = factory.getEngine(firstScript).evaluate(
                new org.webharvest.runtime.ScraperContext(), firstScript);
        assertEquals(firstResult, canary,
                "The first BeanShell evaluation must define and invoke its method canary");

        // Binding cleanup does not necessarily clear methods retained in BeanShell's
        // internal NameSpace. Reuse the factory on this same worker with a fresh context.
        final ScriptSource secondScript = new ScriptSource(
                "webHarvestSessionMethodCanary()", ScriptingLanguage.BEANSHELL);
        try {
            final Object secondResult = factory.getEngine(secondScript).evaluate(
                    new org.webharvest.runtime.ScraperContext(), secondScript);
            assertTrue(!canary.equals(secondResult),
                    "A method defined by a previous session must not remain visible to the next session");
        } catch (org.webharvest.exception.ScriptException undefinedInFreshNamespace) {
            // A provider may reject the unknown method instead of returning null.
            final Throwable cause = undefinedInFreshNamespace.getCause();
            assertTrue(cause != null && cause.getMessage() != null
                            && cause.getMessage().contains("webHarvestSessionMethodCanary"),
                    "Only the expected undefined-method failure proves that the previous "
                            + "session's method is absent");
        }
    }

    @Test
    public void beanShellImportsDoNotLeakAcrossIndependentEvaluationsOnTheSameWorker() {
        final ScriptSource firstScript = new ScriptSource(
                "import java.util.concurrent.atomic.AtomicInteger; new AtomicInteger(7).get()",
                ScriptingLanguage.BEANSHELL);
        final Object firstResult = factory.getEngine(firstScript).evaluate(
                new org.webharvest.runtime.ScraperContext(), firstScript);
        assertTrue(firstResult instanceof Number,
                "The first BeanShell evaluation must resolve its explicitly imported class");
        assertEquals(((Number) firstResult).intValue(), 7);

        // Reuse the same cached BeanShell interpreter on this worker, but with a fresh context.
        // A retained import would make this unqualified class name resolvable in the next evaluation.
        final ScriptSource secondScript = new ScriptSource(
                "new AtomicInteger(8).get()", ScriptingLanguage.BEANSHELL);
        try {
            factory.getEngine(secondScript).evaluate(
                    new org.webharvest.runtime.ScraperContext(), secondScript);
            fail("A class import from the previous evaluation must not remain visible");
        } catch (org.webharvest.exception.ScriptException undefinedImportInFreshNamespace) {
            final Throwable cause = undefinedImportInFreshNamespace.getCause();
            final String message = cause != null ? cause.getMessage()
                    : undefinedImportInFreshNamespace.getMessage();
            assertTrue(message != null && message.contains("AtomicInteger"),
                    "Only the expected unresolved imported class proves that the import is absent");
        }
    }

    private void assertNoPreviousEvaluationState(ScriptingLanguage language) {
        final String canary = "webharvest-session-state-canary";
        final ScriptSource firstScript = new ScriptSource(
                "webHarvestSessionCanary = \"" + canary + "\"; webHarvestSessionCanary", language);
        final ScriptEngine firstEngine = factory.getEngine(firstScript);
        final Object firstResult = firstEngine.evaluate(new org.webharvest.runtime.ScraperContext(), firstScript);
        assertEquals(firstResult, canary, "The first evaluation must establish the canary in " + language);

        // The factory cache is ThreadLocal: this second, independent context on the
        // same test thread exercises the same underlying provider engine, as a
        // reused session worker does across sequential sessions.
        final ScriptSource secondScript = new ScriptSource("webHarvestSessionCanary", language);
        final ScriptEngine secondEngine = factory.getEngine(secondScript);
        try {
            final Object secondResult = secondEngine.evaluate(
                    new org.webharvest.runtime.ScraperContext(), secondScript);
            assertTrue(!canary.equals(secondResult),
                    "A previous evaluation's script namespace must not survive into the next " + language + " evaluation");
        } catch (org.webharvest.exception.ScriptException undefinedInFreshNamespace) {
            // A provider may report an unknown variable instead of returning null.
        }
    }
}
