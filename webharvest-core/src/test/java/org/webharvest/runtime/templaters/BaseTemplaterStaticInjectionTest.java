package org.webharvest.runtime.templaters;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import org.testng.annotations.Test;
import org.webharvest.runtime.DynamicScopeContext;
import org.webharvest.runtime.scripting.ScriptEngine;
import org.webharvest.runtime.scripting.ScriptEngineFactory;
import org.webharvest.runtime.scripting.ScriptSource;
import org.webharvest.runtime.scripting.ScriptingLanguage;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.testng.Assert.assertEquals;
import static org.testng.Assert.fail;

/**
 * Verifies that template evaluation uses only the factory owned by its context.
 */
public class BaseTemplaterStaticInjectionTest {

    @Test
    public void literalTemplateDoesNotRequireAScriptEngineFactory() {
        DynamicScopeContext context = contextWith(null);

        assertEquals(BaseTemplater.evaluateToString("literal text", null, context), "literal text");
    }

    @Test
    public void scriptEvaluationFailsWhenTheContextHasNoFactory() {
        DynamicScopeContext context = contextWith(null);

        try {
            BaseTemplater.evaluateToVariable("${value}", ScriptingLanguage.BEANSHELL, context);
            fail("Script evaluation must not borrow a process-global factory");
        } catch (IllegalStateException expected) {
            assertEquals(expected.getMessage(), "No ScriptEngineFactory is available for this context");
        }
    }

    @Test
    public void concurrentContextsUseTheirOwnScriptEngineFactories() throws Exception {
        DynamicScopeContext firstContext = contextWith(markerFactory("runtime-A"));
        DynamicScopeContext secondContext = contextWith(markerFactory("runtime-B"));

        ExecutorService executor = Executors.newFixedThreadPool(2);
        CountDownLatch start = new CountDownLatch(1);
        try {
            Future<String> firstResult = executor.submit(() -> {
                start.await();
                return BaseTemplater.evaluateToString("${value}", ScriptingLanguage.BEANSHELL, firstContext);
            });
            Future<String> secondResult = executor.submit(() -> {
                start.await();
                return BaseTemplater.evaluateToString("${value}", ScriptingLanguage.BEANSHELL, secondContext);
            });
            start.countDown();

            assertEquals(firstResult.get(5, TimeUnit.SECONDS), "runtime-A");
            assertEquals(secondResult.get(5, TimeUnit.SECONDS), "runtime-B");
        } finally {
            executor.shutdownNow();
        }
    }

    private static DynamicScopeContext contextWith(ScriptEngineFactory factory) {
        DynamicScopeContext context = mock(DynamicScopeContext.class);
        when(context.getScriptEngineFactory()).thenReturn(factory);
        when(context.getCharset()).thenReturn("UTF-8");
        when(context.getScriptingLanguage()).thenReturn(null);
        return context;
    }

    private static ScriptEngineFactory markerFactory(final String marker) {
        return new ScriptEngineFactory() {
            @Override
            public ScriptEngine getEngine(ScriptSource scriptSource) {
                return new ScriptEngine() {
                    @Override
                    public Object evaluate(DynamicScopeContext context, ScriptSource source) {
                        return marker;
                    }
                };
            }
        };
    }
}
