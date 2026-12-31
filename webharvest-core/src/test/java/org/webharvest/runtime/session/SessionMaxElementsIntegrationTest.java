package org.webharvest.runtime.session;

import static org.mockito.Mockito.mock;
import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertTrue;

import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import org.testng.annotations.AfterMethod;
import org.testng.annotations.BeforeMethod;
import org.testng.annotations.Test;
import org.webharvest.definition.Config;
import org.webharvest.definition.ConfigSource;
import org.webharvest.definition.CorePluginRegistry;
import org.webharvest.definition.PluginConfigurationTree;
import org.webharvest.definition.Version;
import org.webharvest.plugin.AbstractPlugin;
import org.webharvest.plugin.DefaultPluginConfiguration;
import org.webharvest.plugin.Plugin;
import org.webharvest.plugin.PluginConfiguration;
import org.webharvest.plugin.PluginConfigurationSchema;
import org.webharvest.plugin.PluginMetadata;
import org.webharvest.plugin.annotations.CorePlugin;
import org.webharvest.plugin.exceptions.PluginException;
import org.webharvest.plugin.exceptions.PluginValidationException;
import org.webharvest.runtime.DynamicScopeContext;
import org.webharvest.runtime.Scraper;
import org.webharvest.runtime.ScraperContext;
import org.webharvest.runtime.composition.CoreRuntime;
import org.webharvest.runtime.composition.SynchronousRuntimeEventPort;
import org.webharvest.runtime.registry.ImmutablePluginDispatchGeneration;
import org.webharvest.runtime.service.InlineExecutorService;
import org.webharvest.runtime.service.SessionOptions;
import org.webharvest.runtime.service.WebHarvestServiceImpl;
import org.webharvest.runtime.variables.EmptyVariable;
import org.webharvest.runtime.variables.Variable;

public class SessionMaxElementsIntegrationTest {

    @BeforeMethod
    public void setUp() {
        CorePluginRegistry.getInstance().clear();
        CorePluginRegistry.getInstance().registerMapping(null, CountingPlugin.class, "count");
        CorePluginRegistry.getInstance().registerMapping(null, NonAbstractCountingPlugin.class, "raw-count");
        CountingPlugin.EXECUTIONS.set(0);
        CountingPlugin.INITIALIZATIONS.set(0);
        NonAbstractCountingPlugin.EXECUTIONS.set(0);
    }

    @AfterMethod
    public void tearDown() {
        CorePluginRegistry.getInstance().clear();
    }

    @Test
    public void configChildrenStopAfterLimitWhileCompletingSuccessfully() throws Exception {
        bindBudgetAndRunConfigChildren(3, 2);

        assertEquals(CountingPlugin.EXECUTIONS.get(), 2);
        assertEquals(CountingPlugin.INITIALIZATIONS.get(), 2);
    }

    @Test
    public void unlimitedDefaultRunsAllChildren() {
        SessionMetrics metrics = new SessionMetrics();
        ScraperContext context = contextWithBudget(0, metrics);
        runConfigWithChildCount(context, 4);
        assertEquals(CountingPlugin.EXECUTIONS.get(), 4);
        assertEquals(metrics.getProcessedElements(), 4);
        assertFalse(metrics.isPluginInvocationLimitReached());
    }

    @Test
    public void directRootPluginCountsAgainstBudget() {
        SessionMetrics metrics = new SessionMetrics();
        ScraperContext context = contextWithBudget(1, metrics);

        DefaultPluginConfiguration root = new DefaultPluginConfiguration(
            "count", "urn:test", "count");
        PluginConfigurationTree rootTree = new PluginConfigurationTree(root, "count", CountingPlugin.class);
        context.setConfig(new StubConfig(rootTree));

        new Scraper().execute(context);

        assertEquals(CountingPlugin.EXECUTIONS.get(), 1);
        assertEquals(metrics.getProcessedElements(), 1);
        assertTrue(metrics.isPluginInvocationLimitReached());
    }

    @Test
    public void nonAbstractPluginUsesSameBudget() {
        SessionMetrics metrics = new SessionMetrics();
        ScraperContext context = contextWithBudget(1, metrics);

        DefaultPluginConfiguration root = new DefaultPluginConfiguration(
            "raw-count", "urn:test", "raw-count");
        PluginConfigurationTree rootTree =
            new PluginConfigurationTree(root, "raw-count", NonAbstractCountingPlugin.class);
        context.setConfig(new StubConfig(rootTree));

        new Scraper().execute(context);

        assertEquals(NonAbstractCountingPlugin.EXECUTIONS.get(), 1);
        assertEquals(metrics.getProcessedElements(), 1);
    }

    @Test
    public void serviceSessionCompletesSuccessfullyWhenLimitReached() throws Exception {
        Config config = mock(Config.class);
        DefaultPluginConfiguration root = new DefaultPluginConfiguration(
            "config", "http://org.webharvest/schema/2.1/core", "config");
        DefaultPluginConfiguration child = new DefaultPluginConfiguration("count", "urn:test", "count");
        root.setChildren(List.of(child, child, child));
        PluginConfigurationTree childTree = new PluginConfigurationTree(child, "count", CountingPlugin.class);
        PluginConfigurationTree rootTree = new PluginConfigurationTree(root, "config", null);
        rootTree.addChild(childTree);
        rootTree.addChild(new PluginConfigurationTree(child, "count", CountingPlugin.class));
        rootTree.addChild(new PluginConfigurationTree(child, "count", CountingPlugin.class));
        org.mockito.Mockito.when(config.getConfigurationTree()).thenReturn(rootTree);

        WebHarvestServiceImpl service = new WebHarvestServiceImpl(new InlineExecutorService());
        try {
            ScraperSession session = service.executeAsync(
                config,
                null,
                SessionOptions.builder().maxElements(2).build());
            assertTrue(session.awaitCompletion(30_000));
            assertTrue(session.getStatus().isSuccessful());
            assertEquals(session.getMetrics().getProcessedElements(), 2);
            assertTrue(session.getMetrics().isPluginInvocationLimitReached());
            assertEquals(CountingPlugin.EXECUTIONS.get(), 2);
        } finally {
            service.shutdown();
        }
    }

  @Test
  public void rejectedInvocationDoesNotInitializePlugin() {
    SessionMetrics metrics = new SessionMetrics();
    ScraperContext context = contextWithBudget(1, metrics);
    runConfigWithChildCount(context, 2);
    assertEquals(CountingPlugin.INITIALIZATIONS.get(), 1);
    assertEquals(CountingPlugin.EXECUTIONS.get(), 1);
    assertTrue(metrics.isPluginInvocationLimitReached());
  }

    private void bindBudgetAndRunConfigChildren(int childCount, long limit) {
        SessionMetrics metrics = new SessionMetrics();
        ScraperContext context = contextWithBudget(limit, metrics);
        runConfigWithChildCount(context, childCount);
        assertEquals(metrics.getProcessedElements(), limit);
        assertTrue(metrics.isPluginInvocationLimitReached());
    }

    private static ScraperContext contextWithBudget(long limit, SessionMetrics metrics) {
        ScraperContext context = new ScraperContext();
        context.setEventPort(new SynchronousRuntimeEventPort());
        SessionPluginInvocationBudget budget = new SessionPluginInvocationBudget(limit, metrics);
        context.setPluginInvocationBudget(budget);
        return context;
    }

    private static void runConfigWithChildCount(ScraperContext context, int childCount) {
        DefaultPluginConfiguration root = new DefaultPluginConfiguration(
            "config", "http://org.webharvest/schema/2.1/core", "config");
        DefaultPluginConfiguration child = new DefaultPluginConfiguration("count", "urn:test", "count");
        PluginConfigurationTree rootTree = new PluginConfigurationTree(root, "config", null);
        for (int i = 0; i < childCount; i++) {
            rootTree.addChild(new PluginConfigurationTree(child, "count", CountingPlugin.class));
        }
        root.setChildren(Collections.nCopies(childCount, child));
        context.setConfig(new StubConfig(rootTree));

        try (CoreRuntime runtime = CoreRuntime.builder()
            .runtimeId("max-elements-test")
            .dispatchGeneration(ImmutablePluginDispatchGeneration.builder()
                .put("count", CountingPlugin.class)
                .buildForRuntime("max-elements-test"))
            .localNameDispatchOnlyForTests()
            .build()) {
            new Scraper(runtime).execute(context);
        }
    }

    @CorePlugin(elementName = "count", description = "Counting test plugin", version = "1.0")
    public static class CountingPlugin extends AbstractPlugin {

        static final AtomicInteger EXECUTIONS = new AtomicInteger();
        static final AtomicInteger INITIALIZATIONS = new AtomicInteger();

        @Override
        protected void doInitialize(PluginConfiguration configuration) throws PluginException {
            INITIALIZATIONS.incrementAndGet();
        }

        @Override
        protected Variable doExecute(DynamicScopeContext context) throws InterruptedException {
            EXECUTIONS.incrementAndGet();
            return EmptyVariable.INSTANCE;
        }

        @Override
        public PluginMetadata getMetadata() {
            return CountingPluginMetadata.INSTANCE;
        }

    }

    public static final class NonAbstractCountingPlugin implements Plugin {

        static final AtomicInteger EXECUTIONS = new AtomicInteger();

        private PluginConfiguration configuration;
        private boolean initialized;
        private Plugin parentPlugin;
        private int runningLevel = 1;

        @Override
        public void initialize(PluginConfiguration configuration) throws PluginException {
            this.configuration = configuration;
            initialized = true;
        }

        @Override
        public void validateConfiguration(PluginConfiguration configuration) throws PluginValidationException {
        }

        @Override
        public Variable execute(DynamicScopeContext context) throws InterruptedException {
            if (!initialized) {
                throw new IllegalStateException("not initialized");
            }
            EXECUTIONS.incrementAndGet();
            return EmptyVariable.INSTANCE;
        }

        @Override
        public boolean isInitialized() {
            return initialized;
        }

        @Override
        public void cleanup() {
        }

        @Override
        public Plugin getParentPlugin() {
            return parentPlugin;
        }

        @Override
        public void setParentPlugin(Plugin parentPlugin) {
            this.parentPlugin = parentPlugin;
        }

        @Override
        public int getRunningLevel() {
            return runningLevel;
        }

        @Override
        public PluginMetadata getMetadata() {
            return CountingPluginMetadata.INSTANCE;
        }
    }

    private static final class CountingPluginMetadata implements PluginMetadata {
        static final CountingPluginMetadata INSTANCE = new CountingPluginMetadata();

        @Override
        public String getId() {
            return "count";
        }

        @Override
        public String getName() {
            return "Count";
        }

        @Override
        public String getVersion() {
            return "1.0";
        }

        @Override
        public String getDescription() {
            return "test";
        }

        @Override
        public String getAuthor() {
            return "test";
        }

        @Override
        public String getCategory() {
            return "test";
        }

        @Override
        public String[] getTags() {
            return new String[0];
        }

        @Override
        public String[] getDependencies() {
            return new String[0];
        }

        @Override
        public String getClassName() {
            return CountingPlugin.class.getName();
        }

        @Override
        public boolean isCorePlugin() {
            return true;
        }

        @Override
        public String getElementName() {
            return "count";
        }
    }

    private static final class StubConfig implements Config {
        private final PluginConfigurationTree tree;

        private StubConfig(PluginConfigurationTree tree) {
            this.tree = tree;
        }

        @Override
        public Version getVersion() {
            return Version.v2;
        }

        @Override
        public ConfigSource getConfigSource() {
            return null;
        }

        @Override
        public PluginConfigurationTree getConfigurationTree() {
            return tree;
        }

        @Override
        public void reload() {
        }
    }
}