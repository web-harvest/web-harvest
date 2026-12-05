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

 You can contact Vladimir Nikic by sending e-mail to
 nikic_vladimir@yahoo.com. Please include the word "Web-Harvest" in the
 subject line.
*/
package org.webharvest.plugin.core;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.webharvest.plugin.AbstractPlugin;
import org.webharvest.exception.ScraperExecutionExitException;
import org.webharvest.plugin.DefaultPluginBodyExecutor;
import org.webharvest.plugin.DefaultPluginConfiguration;
import org.webharvest.plugin.PluginConfiguration;
import org.webharvest.plugin.PluginConfigurationSchema;
import org.webharvest.plugin.PluginMetadata;
import org.webharvest.plugin.VisualPluginMetadata;
import org.webharvest.plugin.InputPort;
import org.webharvest.plugin.OutputPort;
import org.webharvest.plugin.PortType;
import org.webharvest.plugin.KeyboardShortcut;
import org.webharvest.plugin.AccessibilityMetadata;
import org.webharvest.plugin.LinkedServiceMetadata;
import org.webharvest.plugin.ParentChildRelationship;
import org.webharvest.plugin.annotations.CorePlugin;
import org.webharvest.runtime.DynamicScopeContext;
import org.webharvest.runtime.templaters.BaseTemplater;
import org.webharvest.runtime.variables.EmptyVariable;
import org.webharvest.runtime.variables.NodeVariable;
import org.webharvest.runtime.variables.Variable;

/**
 * Collection iterator processor - repeats body execution for each resolved item.
 *
 * <p>
 * The {@code &lt;loop&gt;} processor normalizes an input collection once, then runs its body
 * once per item (or up to {@code maxloops} when no collection is present). Each iteration
 * executes inside {@link DynamicScopeContext#executeWithinNewContext(java.util.concurrent.Callable)}
 * so body-local variables are isolated; the outer scope retains the final {@code item} and
 * {@code index} values after the loop completes.
 * </p>
 *
 * <h2>Input source resolution</h2>
 * <p>Source normalization is delegated to package-private {@code LoopInputSourceResolver}
 * (not part of the public API) and follows this precedence:</p>
 * <ol>
 *   <li><strong>{@code items} attribute</strong> — literal delimited text, or an exact
 *       {@code ${variable}} reference. {@link org.webharvest.runtime.variables.ListVariable}
 *       members are iterated with their {@link Variable} types preserved; scalars are split
 *       with the configured delimiter (comma by default).</li>
 *   <li><strong>Leading {@code &lt;list&gt;} or {@code &lt;xpath&gt;} child</strong> —
 *       evaluated once in an isolated scope; the result is flattened to an ordered item list.</li>
 *   <li><strong>Inline text</strong> — {@code _textContent} split by delimiter (newline by default),
 *       with the same exact-variable reference rules as {@code items}.</li>
 *   <li><strong>No source</strong> — count-only mode: up to {@code maxloops} iterations with an
 *       empty {@link NodeVariable} item (unless {@code maxloops} is negative, which performs
 *       zero iterations without a source).</li>
 * </ol>
 * <p>An optional {@code &lt;body&gt;} wrapper is unwrapped. When a source is present and the
 * resolved body has no child processors, each iteration returns the current source item unless
 * the body explicitly returns a non-empty value.</p>
 *
 * <h2>Usage Examples</h2>
 *
 * <h3>Example 1: Delimited items attribute</h3>
 * <pre>{@code
 * &lt;?xml version="1.0" encoding="UTF-8"?&gt;
 * &lt;config xmlns="http://org.webharvest/schema/2.1/core"&gt;
 * &lt;loop item="url" items="https://example.com/a,https://example.com/b" delimiter="," maxloops="50"&gt;
 *   &lt;http url="${url}"/&gt;
 * &lt;/loop&gt;
 * &lt;/config&gt;
 * }</pre>
 *
 * <h3>Example 2: Loop over an XPath source child</h3>
 * <pre>{@code
 * &lt;?xml version="1.0" encoding="UTF-8"?&gt;
 * &lt;config xmlns="http://org.webharvest/schema/2.1/core"&gt;
 * &lt;loop item="product" index="i"&gt;
 *   &lt;xpath expression="//div[@class='product']"&gt;
 *     &lt;html-to-xml&gt;
 *       &lt;http url="https://example.com/products"/&gt;
 *     &lt;/html-to-xml&gt;
 *   &lt;/xpath&gt;
 *   &lt;def var="name"&gt;
 *     &lt;xpath expression=".//h3/text()"&gt;${product}&lt;/xpath&gt;
 *   &lt;/def&gt;
 * &lt;/loop&gt;
 * &lt;/config&gt;
 * }</pre>
 *
 * <h3>Example 3: Skip empty items</h3>
 * <pre>{@code
 * &lt;?xml version="1.0" encoding="UTF-8"?&gt;
 * &lt;config xmlns="http://org.webharvest/schema/2.1/core"&gt;
 * &lt;loop item="link" empty="true"&gt;
 *   &lt;xpath expression="//a/@href"&gt;...&lt;/xpath&gt;
 *   &lt;http url="${link}"/&gt;
 * &lt;/loop&gt;
 * &lt;/config&gt;
 * }</pre>
 *
 * <h3>Parameters</h3>
 * <ul>
 *   <li><strong>{@code items}</strong> — optional literal string or exact {@code ${variable}} reference</li>
 *   <li><strong>{@code item}</strong> — variable name for the current item (default {@code _item})</li>
 *   <li><strong>{@code index}</strong> — variable name for the 0-based source position (default {@code _index})</li>
 *   <li><strong>{@code maxloops}</strong> — maximum body executions (default {@code 100}).
 *       {@code 0} returns an empty result without evaluating a child source.
 *       Negative values remove the execution cap when a source is present.
 *       Skipped {@code empty="true"} items do not increment the execution counter but retain
 *       the source index position.</li>
 *   <li><strong>{@code delimiter}</strong> — literal separator ({@code ,} for {@code items},
 *       newline for inline text by default)</li>
 *   <li><strong>{@code empty}</strong> — when {@code true}, skip items for which
 *       {@link Variable#isEmpty()} is {@code true} (default {@code false})</li>
 *   <li><strong>{@code filter}</strong> — optional {@code unique} stable de-duplication or
 *       {@code xpath:<predicate>} for XML-node items. Filtering runs after source resolution and
 *       before {@code empty}; retained items keep their original zero-based source indexes.</li>
 * </ul>
 *
 * <h3>Return Value</h3>
 * <p>
 * Returns a {@link NodeVariable} whose string value is the concatenation of each iteration's
 * body result (non-null and not {@link EmptyVariable}). {@code maxloops=0} yields an empty
 * string without resolving input.
 * </p>
 *
 * <h3>Important Notes</h3>
 * <ul>
 *   <li><strong>Scope</strong> — body variables are confined to the iteration scope; outer
 *       variables overridden in the body are restored. The final item and index remain visible
 *       in the outer scope (including after a body failure).</li>
 *   <li><strong>Index</strong> — 0-based; stored as a string {@link NodeVariable}</li>
 *   <li><strong>Exceptions</strong> — {@link ScraperExecutionExitException} and
 *       {@link InterruptedException} propagate; other body failures propagate after cleanup;
 *       unexpected checked exceptions wrap in {@link IllegalStateException}</li>
 *   <li><strong>Child allow-list</strong> — {@link LoopPluginMetadata#getAllowedChildPlugins()}
 *       returns an empty array (any child in visual metadata); XML body children are governed
 *       by {@link LoopPluginConfigurationSchema#getAllowedSubElements()}</li>
 * </ul>
 *
 * <h3>Related Processors</h3>
 * <ul>
 *   <li>{@code &lt;while&gt;} — conditional iteration</li>
 *   <li>{@code &lt;xpath&gt;} / {@code &lt;list&gt;} — typical loop input sources</li>
 *   <li>{@code &lt;exit&gt;} — exit the scraper from within a loop body</li>
 * </ul>
 *
 * @author WebHarvest Team
 * @version 2.3.0
 * @since 1.0
 */
@CorePlugin(
    elementName = "loop",
    description = "Loop plugin for iterations",
    version = "2.1.0",
    category = "Control"
)
public class LoopPlugin extends AbstractPlugin {
    
    private static final Logger LOGGER = LoggerFactory.getLogger("org.webharvest.plugin.core.LoopPlugin");

    /**
     * Resolves the iteration collection, runs the body per item, and aggregates iteration results.
     *
     * @param context execution scope; receives final {@code item} and {@code index} bindings
     * @return concatenated body output as a {@link NodeVariable}, or empty when {@code maxloops=0}
     * @throws InterruptedException when a nested processor or body is interrupted
     * @throws ScraperExecutionExitException when a nested {@code exit} aborts the scraper
     * @throws RuntimeException when the loop body fails (iteration scope is cleaned first)
     * @throws IllegalStateException when an unexpected checked exception occurs during execution
     */
    @Override
    @SuppressWarnings("PMD.AvoidInstantiatingObjectsInLoops")
    protected Variable doExecute(final DynamicScopeContext context) throws InterruptedException {
        final PluginConfiguration config = getConfiguration();
        final String item = config.getProperty("item", "");
        final String index = config.getProperty("index", "");
        final String maxloops = config.getProperty("maxloops", "100");
        final String filter = config.getProperty("filter", "");
        final boolean skipEmpty = Boolean.parseBoolean(config.getProperty("empty", "false"));

        final String itemVarName = item == null || item.isBlank() ? "_item" : item.trim();
        final String indexVarName = index == null || index.isBlank() ? "_index" : index.trim();

        try {
            LoopFilter.validate(filter);
            final int maxIterations = resolveMaxLoops(maxloops, context);
            if (maxIterations == 0) {
                return new NodeVariable("");
            }

            final LoopInputSourceResolver.ResolvedInput input =
                LoopInputSourceResolver.resolve(config, context);
            final java.util.List<LoopFilter.FilteredItem> filteredItems =
                LoopFilter.apply(filter, input.getItems());
            final int availableItems = input.hasSource() ? filteredItems.size()
                : (maxIterations < 0 ? 0 : maxIterations);

            final DefaultPluginConfiguration bodyConfiguration = new DefaultPluginConfiguration(
                "loop-body", config.getNamespace(), "loop-body", new java.util.Properties());
            bodyConfiguration.setChildren(input.getBodyChildren());
            final DefaultPluginBodyExecutor bodyExecutor = DefaultPluginBodyExecutor.forContext(context);
            final NodeVariable emptyItem = new NodeVariable("");
            final StringBuilder result = new StringBuilder();

            int executedIterations = 0;
            for (int i = 0; i < availableItems; i++) {
                if (maxIterations >= 0 && executedIterations >= maxIterations) {
                    break;
                }

                final LoopFilter.FilteredItem filteredItem = input.hasSource()
                    ? filteredItems.get(i) : null;
                final int currentIndex = filteredItem == null ? i : filteredItem.getSourceIndex();
                final Variable currentItem = filteredItem == null
                    ? emptyItem : filteredItem.getItem();
                final NodeVariable currentIndexVariable =
                    new NodeVariable(String.valueOf(currentIndex));

                if (skipEmpty && (currentItem == null || currentItem.isEmpty())) {
                    continue;
                }

                try {
                    final Variable bodyResult = context.executeWithinNewContext(() -> {
                        context.setLocalVar(itemVarName, currentItem);
                        context.setLocalVar(indexVarName, currentIndexVariable);

                        if (input.requiresCustomBodyExecution()) {
                            if (input.getBodyChildren().isEmpty()) {
                                return input.hasSource() ? currentItem : EmptyVariable.INSTANCE;
                            }
                            return bodyExecutor.executeBody(bodyConfiguration, context);
                        }

                        final Variable iterationBodyResult = executeBody(context);
                        if (input.hasSource() && input.getBodyChildren().isEmpty()
                                && (iterationBodyResult == null
                                    || iterationBodyResult instanceof EmptyVariable)) {
                            return currentItem;
                        }
                        return iterationBodyResult;
                    });

                    if (bodyResult != null && !(bodyResult instanceof EmptyVariable)) {
                        result.append(bodyResult.toString());
                    }
                    executedIterations++;
                } finally {
                    // Keep the historical final item/index visibility even
                    // when a body fails, while body-local values are cleaned
                    // by executeWithinNewContext().
                    context.setLocalVar(itemVarName, currentItem);
                    context.setLocalVar(indexVarName, currentIndexVariable);
                }
            }

            LOGGER.debug("LoopPlugin: Final result: {}", result);
            return new NodeVariable(result.toString());

        } catch (ScraperExecutionExitException e) {
            throw e;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw e;
        } catch (RuntimeException e) {
            LOGGER.error("Error in LoopPlugin: {}", e.getMessage(), e);
            throw e;
        } catch (Exception e) {
            LOGGER.error("Error in LoopPlugin: {}", e.getMessage(), e);
            throw new IllegalStateException("Loop execution failed", e);
        }
    }

    /**
     * Resolves template expressions in the iteration limit against the current
     * execution context before parsing the numeric value.
     */
    private int resolveMaxLoops(String configuredValue, DynamicScopeContext context) {
        String resolvedValue = configuredValue;

        if (configuredValue != null && configuredValue.contains(BaseTemplater.VAR_START)) {
            if (BaseTemplater.scriptEngineFactory != null && context.getScriptingLanguage() != null) {
                resolvedValue = BaseTemplater.evaluateToString(
                    configuredValue, context.getScriptingLanguage(), context);
            }

            // Keep simple variable references usable in lightweight contexts where
            // the scripting engine has not been initialized (for example unit tests).
            if (resolvedValue != null && resolvedValue.contains(BaseTemplater.VAR_START)) {
                String expression = configuredValue.trim();
                if (expression.startsWith(BaseTemplater.VAR_START)
                        && expression.endsWith(BaseTemplater.VAR_END)
                        && expression.indexOf(BaseTemplater.VAR_START,
                            BaseTemplater.VAR_START.length()) < 0) {
                    String variableName = expression.substring(
                        BaseTemplater.VAR_START.length(),
                        expression.length() - BaseTemplater.VAR_END.length()).trim();
                    Variable variable = context.getVar(variableName);
                    if (variable != null) {
                        resolvedValue = variable.toString();
                    }
                }
            }
        }

        return parseMaxLoops(resolvedValue);
    }

    private int parseMaxLoops(String maxloops) {
        if (maxloops == null) {
            return 100;
        }

        try {
            return Integer.parseInt(maxloops.trim());
        } catch (NumberFormatException e) {
            LOGGER.warn("LoopPlugin: Invalid maxloops '{}', defaulting to 100", maxloops);
            return 100;
        }
    }

    /**
     * Metadata for LoopPlugin.
     *
     * <p>Master plugin — may contain arbitrary nested body processors. Iterates over collections.</p>
     */
    public static class LoopPluginMetadata implements VisualPluginMetadata {
        /**
         * Returns the catalog identifier for this processor.
         *
         * @return stable plugin id
         */
        @Override
        public String getId() {
            return "loop";
        }

        /**
         * Returns the display name shown in tooling.
         *
         * @return human-readable plugin name
         */
        @Override
        public String getName() {
            return "Loop";
        }

        /**
         * Returns the metadata schema version string.
         *
         * @return metadata version
         */
        @Override
        public String getVersion() {
            return "2.3.0";
        }

        /**
         * Returns a summary of what this processor does at runtime.
         *
         * @return plugin description for catalogs
         */
        @Override
        public String getDescription() {
            return "Iterates over collections of data, executing body content once for each item. Supports XPath results, variables, and delimited strings. Essential for scraping paginated data, product lists, and repeating structures.";
        }

        /**
         * Returns the documented author of this processor.
         *
         * @return author name
         */
        @Override
        public String getAuthor() {
            return "Web-Harvest Team";
        }

        /**
         * Returns the palette category from the {@link CorePlugin} annotation when present.
         *
         * @return category label
         */
        @Override
        public String getCategory() {
            CorePlugin annotation = LoopPlugin.class.getAnnotation(CorePlugin.class);
            return annotation != null ? annotation.category() : "Control";
        }

        /**
         * Returns search tags associated with this processor.
         *
         * @return tag array (never {@code null})
         */
        @Override
        public String[] getTags() {
            return new String[]{"loop", "iteration", "core", "control", "container"};
        }

        /**
         * Returns plugin dependency identifiers required before use.
         *
         * @return dependency ids (empty when none)
         */
        @Override
        public String[] getDependencies() {
            return new String[0];
        }

        /**
         * Returns the fully qualified implementation class name.
         *
         * @return plugin class name
         */
        @Override
        public String getClassName() {
            return LoopPlugin.class.getName();
        }

        /**
         * Reports whether this processor belongs to the core schema.
         *
         * @return {@code true} for core plugins
         */
        @Override
        public boolean isCorePlugin() {
            return true;
        }

        /**
         * Returns the local XML element name for this processor.
         *
         * @return element name
         */
        @Override
        public String getElementName() {
            return "loop";
        }

        /**
         * Returns the XML namespace URI for this core element.
         *
         * @return core schema namespace
         */
        @Override
        public String getNamespace() {
            return "http://org.webharvest/schema/2.1/core";
        }

        /**
         * Returns the configuration schema for this processor element.
         *
         * @return attribute and body schema
         */
        @Override
        public PluginConfigurationSchema getConfigurationSchema() {
            return new LoopPluginConfigurationSchema();
        }
        
        // VisualPluginMetadata implementation
        /**
         * Returns the Font Awesome icon class for visual tooling.
         *
         * @return icon css classes
         */
        @Override
        public String getIcon() {
            return "fas fa-sync-alt";
        }
        
        /**
         * Returns the accent color used when rendering this node.
         *
         * @return hex color value
         */
        @Override
        public String getColor() {
            return "#10B981"; // Green for control flow
        }
        
        /**
         * Returns the palette group label for this processor.
         *
         * @return UI group name
         */
        @Override
        public String getGroup() {
            return "Control Flow";
        }
        
        /**
         * Returns the default diagram width for this processor.
         *
         * @return width in pixels
         */
        @Override
        public int getDefaultWidth() {
            return 240;
        }
        
        /**
         * Returns the default diagram height for this processor.
         *
         * @return height in pixels
         */
        @Override
        public int getDefaultHeight() {
            return 180;
        }
        
        /**
         * Describes optional input ports for visual metadata consumers.
         *
         * @return configured input ports
         */
        @Override
        public InputPort[] getInputPorts() {
            return new InputPort[]{
                new InputPort("collection", "Collection to iterate (from body content)", PortType.MIXED, false)
            };
        }
        
        /**
         * Describes output ports exposed by this processor in tooling.
         *
         * @return configured output ports
         */
        @Override
        public OutputPort[] getOutputPorts() {
            return new OutputPort[]{
                new OutputPort("output", "Aggregated results from all iterations", PortType.MIXED)
            };
        }
        
        /**
         * Returns the primary port type for this processor node.
         *
         * @return port type constant
         */
        @Override
        public PortType getPortType() {
            return PortType.MIXED;
        }
        
        /**
         * Returns hover text for design surfaces.
         *
         * @return tooltip summary
         */
        @Override
        public String getTooltip() {
            return "Iterates over collections of data, executing body content once for each item. Supports XPath results, variables, and delimited strings. Can contain any child plugins. Essential for scraping paginated data and repeating structures.";
        }
        
        /**
         * Returns editor shortcuts associated with this processor.
         *
         * @return shortcut definitions
         */
        @Override
        public KeyboardShortcut[] getKeyboardShortcuts() {
            return new KeyboardShortcut[]{
                new KeyboardShortcut("Cmd+Shift+L", "Add Loop", false)
            };
        }
        
        /**
         * Returns accessibility hints for assistive tooling.
         *
         * @return accessibility metadata
         */
        @Override
        public AccessibilityMetadata getAccessibility() {
            return new AccessibilityMetadata(
                "Loop Plugin",
                "Iterates over collections of data, executing body content once for each item. Supports XPath results, variables, and delimited strings.",
                new String[]{"Tab", "Enter", "Escape"}
            );
        }
        
        /**
         * Returns external service links for integration metadata.
         *
         * @return linked service entries (empty when none)
         */
        @Override
        public LinkedServiceMetadata[] getLinkedServices() {
            return new LinkedServiceMetadata[0];
        }
        
        /**
         * Returns parent element requirements for detail plugins.
         *
         * @return {@code null} because Loop is a standalone container processor
         */
        @Override
        public ParentChildRelationship getParentRelationship() {
            return null; // Standalone plugin
        }
        
        /**
         * Returns the visual-metadata child allow-list (not the XML body schema).
         * An empty array means any nested processor may appear in tooling diagrams.
         * XML body children are governed by
         * {@link PluginConfigurationSchema#getAllowedSubElements()}.
         *
         * @return allowed child plugin ids (empty array means unrestricted in visual metadata)
         */
        @Override
        public String[] getAllowedChildPlugins() {
            return new String[0]; // Empty array means can contain any child plugins
        }

        /**
         * Reports whether visual tooling should accept arbitrary nested children.
         *
         * @return {@code true} for this container processor
         */
        @Override
        public boolean acceptsArbitraryChildren() {
            return true;
        }
    }
    
    /**
     * Configuration schema for LoopPlugin.
     */
    public static class LoopPluginConfigurationSchema implements PluginConfigurationSchema {
        /**
         * Returns attribute definitions supported by this element.
         *
         * @return attribute definition array (empty; attributes are listed via optional names only)
         */
        @Override
        public PluginConfigurationSchema.AttributeDefinition[] getAttributeDefinitions() {
            return new PluginConfigurationSchema.AttributeDefinition[0];
        }

        /**
         * Looks up a single attribute definition by name.
         *
         * @param name attribute name
         * @return matching definition, or {@code null} when none are declared
         */
        @Override
        public PluginConfigurationSchema.AttributeDefinition getAttribute(String name) {
            return null;
        }

        /**
         * Returns the metadata schema version string.
         *
         * @return metadata version
         */
        @Override
        public String getVersion() {
            return "2.3.0";
        }

        /**
         * Reports whether this element may contain nested body processors or text.
         *
         * @return {@code true} when a body is allowed
         */
        @Override
        public boolean allowsBody() {
            return true;
        }

        /**
         * Returns required nested element names, if any.
         *
         * @return required sub-element names (empty)
         */
        @Override
        public String[] getRequiredSubElements() {
            return new String[0];
        }

        /**
         * Returns allowed nested element names from the configuration schema.
         * An empty array means any core child processor may appear in the XML body.
         *
         * @return allowed sub-element names
         */
        @Override
        public String[] getAllowedSubElements() {
            return new String[0]; // Empty means can contain any child plugins
        }

        /**
         * Returns optional XML attribute names.
         *
         * @return optional attribute names
         */
        @Override
        public String[] getOptionalAttributes() {
            return new String[]{"items", "item", "index", "maxloops", "filter", "empty", "delimiter"};
        }

        /**
         * Returns required XML attribute names.
         *
         * @return required attribute names (none)
         */
        @Override
        public String[] getRequiredAttributes() {
            return new String[0];
        }

        /**
         * Performs schema-level validation before execution.
         * Defers element rules to plugin lifecycle hooks where noted in code.
         *
         * @param configuration configuration to validate
         * @throws org.webharvest.plugin.exceptions.PluginValidationException when configuration is invalid
         */
        @Override
        public void validate(PluginConfiguration configuration) throws org.webharvest.plugin.exceptions.PluginValidationException {
            // No validation needed for now
        }
    }

    /**
     * Returns visual and catalog metadata for this processor.
     *
     * @return plugin metadata instance
     */
    @Override
    public PluginMetadata getMetadata() {
        return new LoopPluginMetadata();
    }
    
    /**
     * Returns the configuration schema for loop attributes and executable body content.
     *
     * @return schema from {@link LoopPluginMetadata}
     */
    public PluginConfigurationSchema getConfigurationSchema() {
        return new LoopPluginMetadata().getConfigurationSchema();
    }

    /**
     * Accepts configuration; this processor requires no extra initialization state.
     *
     * @param configuration parsed loop element configuration
     */
    @Override
    protected void doInitialize(PluginConfiguration configuration) {
        // No initialization needed
    }

    /**
     * Performs no additional configuration checks beyond the base plugin lifecycle.
     *
     * @param configuration configuration to validate
     */
    @Override
    protected void doValidateConfiguration(PluginConfiguration configuration) {
        LoopFilter.validate(configuration.getProperty("filter", ""));
    }
}