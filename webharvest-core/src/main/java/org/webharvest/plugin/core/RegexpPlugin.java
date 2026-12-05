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

package org.webharvest.plugin.core;

import org.apache.commons.lang3.math.NumberUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.webharvest.WHConstants;
import org.webharvest.plugin.AbstractPlugin;
import org.webharvest.plugin.DefaultPluginBodyExecutor;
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
import org.webharvest.plugin.exceptions.PluginException;
import org.webharvest.plugin.exceptions.PluginValidationException;
import org.webharvest.exception.ScraperExecutionExitException;
import org.webharvest.plugin.annotations.CorePlugin;
import org.webharvest.runtime.DynamicScopeContext;
import org.webharvest.runtime.variables.EmptyVariable;
import org.webharvest.runtime.variables.ListVariable;
import org.webharvest.runtime.variables.NodeVariable;
import org.webharvest.runtime.variables.Variable;
import org.webharvest.utils.CommonUtil;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Regular expression processor for matching, extraction, capture groups, and replacement.
 *
 * <p>
 * The {@code &lt;regexp&gt;} element compiles a {@code java.util.regex.Pattern} against source text
 * from {@link RegexpPatternPlugin} and {@link RegexpSourcePlugin} children (or {@code pattern}/
 * {@code source} properties when children are absent, as in unit tests). Optional
 * {@link RegexpResultPlugin} supplies per-match output templates.
 * </p>
 *
 * <h2>Usage Examples</h2>
 *
 * <h3>Example 1: Extract capture groups</h3>
 * <pre>{@code
 * &lt;?xml version="1.0" encoding="UTF-8"?&gt;
 * &lt;config xmlns="http://org.webharvest/schema/2.1/core"&gt;
 * &lt;regexp&gt;
 *   &lt;regexp-pattern&gt;&lt;![CDATA[(\w+)=(\d+)]]&gt;&lt;/regexp-pattern&gt;
 *   &lt;regexp-source&gt;id=7&lt;/regexp-source&gt;
 * &lt;/regexp&gt;
 * &lt;/config&gt;
 * }</pre>
 *
 * <h3>Example 2: Find-and-replace with a result template</h3>
 * <pre>{@code
 * &lt;?xml version="1.0" encoding="UTF-8"?&gt;
 * &lt;config xmlns="http://org.webharvest/schema/2.1/core"&gt;
 * &lt;regexp replace="true"&gt;
 *   &lt;regexp-pattern&gt;\d+&lt;/regexp-pattern&gt;
 *   &lt;regexp-source&gt;a12b34&lt;/regexp-source&gt;
 *   &lt;regexp-result&gt;#&lt;/regexp-result&gt;
 * &lt;/regexp&gt;
 * &lt;/config&gt;
 * }</pre>
 *
 * <h3>Parameters</h3>
 * <ul>
 *   <li><strong>{@code replace}</strong> — when {@code true}, rewrites source via {@code Matcher.appendReplacement} (default {@code false})</li>
 *   <li><strong>{@code max}</strong> — maximum {@code matcher.find()} iterations (defaults to {@link org.webharvest.WHConstants#DEFAULT_MAX_LOOPS} when blank)</li>
 *   <li><strong>{@code flag-caseinsensitive}</strong>, <strong>{@code flag-multiline}</strong>, <strong>{@code flag-dotall}</strong>, <strong>{@code flag-unicodecase}</strong>, <strong>{@code flag-canoneq}</strong> — map to {@code Pattern} flags (attribute absent ⇒ {@code false} unless the value is unparsable, then dotall/unicodecase fall back to {@code true})</li>
 *   <li><strong>Children</strong> — {@code regexp-pattern} and {@code regexp-source} required; {@code regexp-result} optional</li>
 * </ul>
 *
 * <h3>Return Value</h3>
 * <p>
 * Returns a {@link org.webharvest.runtime.variables.ListVariable}. Match mode adds one
 * {@link org.webharvest.runtime.variables.NodeVariable} per match after template processing.
 * Replace mode returns a single item with the rewritten source. Empty pattern or empty
 * source yields an empty list without running the matcher. Matcher failures yield an empty list.
 * </p>
 *
 * <h3>Important Notes</h3>
 * <ul>
 *   <li><strong>Capture groups</strong> — {@code group0} is the full match; {@code group1}… are parentheses groups, cleared before each match (Bug #62)</li>
 *   <li><strong>Default result</strong> — when {@code regexp-result} is omitted, each list item uses {@code group0}</li>
 *   <li><strong>Detail plugins</strong> — {@link RegexpPatternPlugin}, {@link RegexpSourcePlugin}, and {@link RegexpResultPlugin} are configuration placeholders; matching runs in this processor</li>
 *   <li><strong>Interruption</strong> — {@link InterruptedException} propagates and restores the interrupt flag</li>
 * </ul>
 *
 * <h3>Related Processors</h3>
 * <ul>
 *   <li>{@code &lt;regexp-pattern&gt;} — pattern text ({@link RegexpPatternPlugin})</li>
 *   <li>{@code &lt;regexp-source&gt;} — haystack text ({@link RegexpSourcePlugin})</li>
 *   <li>{@code &lt;regexp-result&gt;} — per-match template ({@link RegexpResultPlugin})</li>
 *   <li>{@code &lt;tokenize&gt;} — delimiter splitting without regex groups</li>
 * </ul>
 *
 * @author WebHarvest Team
 * @version 2.2.0
 * @since 1.0
 * @see java.util.regex.Pattern
 * @see RegexpPatternPlugin
 * @see RegexpSourcePlugin
 * @see RegexpResultPlugin
 */
@CorePlugin(
    elementName = "regexp",
    description = "Regular expression plugin with group isolation (Bug #62 fixed in v2.2.0)",
    version = "2.2.0",
    category = "Extraction"
)
public class RegexpPlugin extends AbstractPlugin {
    
    private static final Logger LOGGER = LoggerFactory.getLogger("org.webharvest.plugin.core.RegexpPlugin");

    /**
     * Resolves pattern, source, and result from child configurations or properties, then matches or replaces.
     *
     * @param context execution scope receiving {@code groupN} variables for each match
     * @return match or replacement results as a {@link org.webharvest.runtime.variables.ListVariable}
     * @throws InterruptedException when nested child evaluation is interrupted
     */
    @Override
    protected Variable doExecute(DynamicScopeContext context) throws InterruptedException {
        LOGGER.debug("RegexpPlugin.doExecute: START - Method entered");
        LOGGER.debug("RegexpPlugin.doExecute: START - Method entered");
        PluginConfiguration config = getConfiguration();
        
        String pattern = "";
        String source = "";
        String result = "";
        
        // v2.2.x ULTRA-LEAN: Get data from child configurations
        // StreamingXmlParser populates children with PluginConfiguration objects
        if (config.hasChildren()) {
            for (PluginConfiguration child : config.getChildren()) {
                String elementName = child.getElementName();

                if ("regexp-pattern".equals(elementName)) {
                    pattern = extractChildText(child, context);
                } else if ("regexp-source".equals(elementName)) {
                    source = extractChildText(child, context);
                } else if ("regexp-result".equals(elementName)) {
                    result = child.getProperty("_textContent", "");
                }
            }
        }
        
        // Fallback to configuration properties for testing or when no children
        if (pattern.isEmpty()) {
            pattern = config.getProperty("pattern", "");
            LOGGER.debug("RegexpPlugin: Pattern from config = '{}'", pattern);
        }
        if (source.isEmpty()) {
            source = config.getProperty("source", "");
            LOGGER.debug("RegexpPlugin: Source from config = '{}'", source);
        }
        if (result.isEmpty()) {
            result = config.getProperty("result", "");
            LOGGER.debug("RegexpPlugin: Result from config = '{}'", result);
        }
        
        LOGGER.debug("RegexpPlugin.doExecute: Final pattern = '" + pattern + "'");
        LOGGER.debug("RegexpPlugin.doExecute: Final source = '" + source + "'");
        LOGGER.debug("RegexpPlugin: Final pattern = '{}'", pattern);
        LOGGER.debug("RegexpPlugin: Final source = '{}'", source);
        
        // Use executeBody() to get content from children if source is empty
        if (source.isEmpty()) {
            LOGGER.debug("RegexpPlugin.doExecute: Using executeBody() to get source content");
            LOGGER.debug("RegexpPlugin: Using executeBody() to get source content");
            Variable bodyResult = executeBody(context);
            if (bodyResult != null && !(bodyResult instanceof EmptyVariable)) {
                source = bodyResult.toString();
                LOGGER.debug("RegexpPlugin.doExecute: Source from executeBody(): '" + source + "'");
                LOGGER.debug("RegexpPlugin: Source from executeBody(): '{}'", source);
            } else {
                LOGGER.debug("RegexpPlugin.doExecute: executeBody() returned null or EmptyVariable");
                LOGGER.debug("RegexpPlugin: executeBody() returned null or EmptyVariable");
            }
        }

        // Get configuration properties for flags and options
        String replace = config.getProperty("replace", "false");
        String flagCaseInsensitive = config.getProperty("flag-caseinsensitive", "false");
        String flagMultiline = config.getProperty("flag-multiline", "false");
        String flagDotall = config.getProperty("flag-dotall", "false");
        String flagUnicodecase = config.getProperty("flag-unicodecase", "false");
        String flagCanoneq = config.getProperty("flag-canoneq", "false");
        String max = config.getProperty("max", "");

        if (pattern.isEmpty()) {
            LOGGER.warn("No pattern specified for regexp plugin");
            return new ListVariable();
        }

        if (source.isEmpty()) {
            LOGGER.warn("No source specified for regexp plugin");
            LOGGER.debug("RegexpPlugin.doExecute: No source specified, returning empty ListVariable");
            return new ListVariable();
        }

        LOGGER.debug("RegexpPlugin.doExecute: About to execute regexp on source: '" + source + "'");
        LOGGER.debug("RegexpPlugin: About to execute regexp on source: '{}'", source);

        try {
            // Build regex flags
            int flags = 0;
            if (CommonUtil.getBooleanValue(flagCaseInsensitive, false)) {
                flags |= Pattern.CASE_INSENSITIVE;
            }
            if (CommonUtil.getBooleanValue(flagMultiline, false)) {
                flags |= Pattern.MULTILINE;
            }
            if (CommonUtil.getBooleanValue(flagDotall, true)) { // Default to true as in original
                flags |= Pattern.DOTALL;
            }
            if (CommonUtil.getBooleanValue(flagUnicodecase, true)) { // Default to true as in original
                flags |= Pattern.UNICODE_CASE;
            }
            if (CommonUtil.getBooleanValue(flagCanoneq, false)) {
                flags |= Pattern.CANON_EQ;
            }

            LOGGER.debug("RegexpPlugin.doExecute: Pattern: '" + pattern + "'");
            LOGGER.debug("RegexpPlugin.doExecute: Source: '" + source + "'");
            LOGGER.debug("RegexpPlugin.doExecute: Flags: " + flags);
            
            final Pattern compiledPattern = Pattern.compile(pattern, flags);
            final List<NodeVariable> resultList = new ArrayList<>();
            final boolean isReplace = CommonUtil.isBooleanTrue(replace);
            final double maxLoops = NumberUtils.toDouble(max, WHConstants.DEFAULT_MAX_LOOPS);
            
            // Log debug information instead of setting properties
            LOGGER.debug("RegexpPlugin: isReplace={}, maxLoops={}", isReplace, maxLoops);
            LOGGER.debug("Flags configured for RegexpPlugin pattern matching");

            List<Variable> sourceList = new ArrayList<>();
            sourceList.add(new NodeVariable(source));
            for (final Variable currVar : sourceList) {
                String text = currVar.toString();
                Matcher matcher = compiledPattern.matcher(text);
                int groupCount = matcher.groupCount();

                StringBuffer buffer = new StringBuffer();
                int index = 0;
                while (matcher.find()) {
                    index++;

                    if (maxLoops < index) {
                        break;
                    }

                    // BUGFIX #62: Clear ALL previous group variables before setting new ones
                    // This prevents group values from previous regexp executions from persisting
                    clearAllGroupVariables(context);

                    // Set group variables in context for THIS regexp execution
                    for (int i = 0; i <= groupCount; i++) {
                        String groupValue = matcher.group(i);
                        context.setLocalVar("group" + i, new NodeVariable(groupValue != null ? groupValue : ""));
                    }

                    String currResult = (result == null || result.isEmpty()) ? matcher.group(0) : result;
                    if (isReplace) {
                        matcher.appendReplacement(buffer, currResult);
                    } else {
                        // Process the result template if it contains var elements
                        String processedResult = processResultTemplate(currResult, context);
                        resultList.add(new NodeVariable(processedResult));
                    }
                }

                if (isReplace) {
                    matcher.appendTail(buffer);
                    resultList.add(new NodeVariable(buffer.toString()));
                }
            }
            LOGGER.debug("RegexpPlugin.doExecute: Regexp executed successfully, returning ListVariable with " + resultList.size() + " results");
            LOGGER.debug("RegexpPlugin: Regexp executed successfully, returning ListVariable with {} results", resultList.size());
            return new ListVariable(resultList);

        } catch (ScraperExecutionExitException exit) {
            throw exit;
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw interrupted;
        } catch (Exception e) {
            rethrowExecutionExitIfPresent(e);
            InterruptedException interruption = interruptionFrom(e, "Regexp execution interrupted");
            if (interruption != null) {
                throw interruption;
            }
            LOGGER.error("Error executing regexp plugin: " + e.getMessage(), e);
            return new ListVariable();
        }
    }

    /**
     * Process the result template, replacing var elements with variable values.
     * This provides full regression compatibility with the old RegexpProcessor.
     */
    private String processResultTemplate(String template, DynamicScopeContext context) throws InterruptedException {
        if (template == null || template.isEmpty()) {
            return template;
        }

        try {
            // v2.2.x ULTRA-LEAN: Find regexp-result child in configuration
            PluginConfiguration resultConfig = null;
            if (getConfiguration().hasChildren()) {
                for (PluginConfiguration child : getConfiguration().getChildren()) {
                    if ("regexp-result".equals(child.getElementName())) {
                        resultConfig = child;
                        break;
                    }
                }
            }
            
            if (resultConfig != null && resultConfig.hasChildren()) {
                // Process the result template by executing child elements
                // Use PluginBodyExecutor to execute regexp-result children
                org.webharvest.plugin.PluginBodyExecutor executor =
                    org.webharvest.plugin.DefaultPluginBodyExecutor.forContext(context);
                Variable execResult = executor.executeBody(resultConfig, context);
                return execResult != null ? execResult.toString() : template;
            }
            
            // Fallback to simple regex processing
            return processSimpleTemplate(template, context);
            
        } catch (ScraperExecutionExitException exit) {
            throw exit;
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw interrupted;
        } catch (Exception e) {
            rethrowExecutionExitIfPresent(e);
            InterruptedException interruption = interruptionFrom(e, "Regexp result template interrupted");
            if (interruption != null) {
                throw interruption;
            }
            LOGGER.warn("Error processing result template: " + e.getMessage(), e);
            return template;
        }
    }

    static void rethrowExecutionExitIfPresent(Throwable failure) {
        ScraperExecutionExitException exit = findExecutionExitException(failure);
        if (exit != null) {
            throw exit;
        }
    }

    static ScraperExecutionExitException findExecutionExitException(Throwable failure) {
        Throwable current = failure;
        while (current != null) {
            if (current instanceof ScraperExecutionExitException) {
                return (ScraperExecutionExitException) current;
            }
            current = current.getCause();
        }
        return null;
    }

    static InterruptedException findInterruptedException(Throwable failure) {
        Throwable current = failure;
        while (current != null) {
            if (current instanceof InterruptedException) {
                return (InterruptedException) current;
            }
            current = current.getCause();
        }
        return null;
    }

    static InterruptedException interruptionFrom(Throwable failure, String message) {
        InterruptedException interruption = findInterruptedException(failure);
        if (interruption != null) {
            Thread.currentThread().interrupt();
            return interruption;
        }
        if (Thread.currentThread().isInterrupted()) {
            InterruptedException interrupted = new InterruptedException(message);
            interrupted.initCause(failure);
            return interrupted;
        }
        return null;
    }

    /**
     * Simple template processing for var elements using regex.
     */
    private String processSimpleTemplate(String template, DynamicScopeContext context) {
        // Simple template processing for var elements
        // Pattern: <var name='group0'/> -> value of group0 variable
        Pattern varPattern = Pattern.compile("<var\\s+name=['\"]([^'\"]+)['\"][^>]*/>");
        Matcher matcher = varPattern.matcher(template);
        
        StringBuffer result = new StringBuffer();
        while (matcher.find()) {
            String varName = matcher.group(1);
            Variable varValue = context.getVar(varName);
            String replacement = (varValue != null) ? varValue.toString() : "";
            matcher.appendReplacement(result, replacement);
        }
        matcher.appendTail(result);
        
        return result.toString();
    }

    /**
     * Metadata for RegexpPlugin.
     * 
     * <p>Master plugin - requires regexp-pattern and regexp-source as children. Provides powerful regular expression capabilities for pattern matching, text extraction using capture groups, search and replace operations, and complex text parsing.</p>
     */
    public static class RegexpPluginMetadata implements VisualPluginMetadata {
        /**
         * Returns the catalog identifier for this processor.
         *
         * @return stable plugin id
         */
        @Override
        public String getId() {
            return "regexp";
        }

        /**
         * Returns the display name shown in tooling.
         *
         * @return human-readable plugin name
         */
        @Override
        public String getName() {
            return "Regular Expression";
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
            return "Regular expression processor providing powerful pattern matching, text extraction using capture groups, search and replace operations, and complex text parsing. Automatically stores captured groups as variables (group0-group99) for easy access. Supports multiple matches, regex flags (case-insensitive, multiline, dotall, etc.), and search/replace operations with templates.";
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
            CorePlugin annotation = RegexpPlugin.class.getAnnotation(CorePlugin.class);
            return annotation != null ? annotation.category() : "Extraction";
        }

        /**
         * Returns search tags associated with this processor.
         *
         * @return tag array (never {@code null})
         */
        @Override
        public String[] getTags() {
            return new String[]{"core", "regexp", "regex", "pattern", "matching", "replacement", "extraction", "text-processing"};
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
            return RegexpPlugin.class.getName();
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
            return "regexp";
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
            return new RegexpPluginConfigurationSchema();
        }
        
        /**
         * Returns the Font Awesome icon class for visual tooling.
         *
         * @return icon css classes
         */
        @Override
        public String getIcon() {
            return "fas fa-search";
        }
        
        /**
         * Returns the accent color used when rendering this node.
         *
         * @return hex color value
         */
        @Override
        public String getColor() {
            return "#10B981"; // Green for extraction/text processing
        }
        
        /**
         * Returns the palette group label for this processor.
         *
         * @return UI group name
         */
        @Override
        public String getGroup() {
            return "Extraction";
        }
        
        /**
         * Returns the default diagram width for this processor.
         *
         * @return width in pixels
         */
        @Override
        public int getDefaultWidth() {
            return 220;
        }
        
        /**
         * Returns the default diagram height for this processor.
         *
         * @return height in pixels
         */
        @Override
        public int getDefaultHeight() {
            return 140;
        }
        
        /**
         * Describes optional input ports for visual metadata consumers.
         *
         * @return configured input ports
         */
        @Override
        public InputPort[] getInputPorts() {
            return new InputPort[]{
                new InputPort("source", "Text source to match against", PortType.STRING, true)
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
                new OutputPort("matches", "List of matched results", PortType.MIXED),
                new OutputPort("replaced", "Text with replacements applied (if replace attribute used)", PortType.STRING)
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
            return "Regular expression processor for pattern matching, text extraction, and search/replace. Automatically stores captured groups as variables (group0-group99).";
        }
        
        /**
         * Returns editor shortcuts associated with this processor.
         *
         * @return shortcut definitions
         */
        @Override
        public KeyboardShortcut[] getKeyboardShortcuts() {
            return new KeyboardShortcut[]{
                new KeyboardShortcut("Cmd+Shift+R", "Add Regexp", false)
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
                "Regular Expression Plugin",
                "Pattern matching and text extraction using regular expressions. Captures groups automatically as variables.",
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
         * @return parent relationship, or {@code null} when standalone
         */
        @Override
        public ParentChildRelationship getParentRelationship() {
            return null; // Standalone plugin
        }
        
        /**
         * Returns regexp child element ids for visual metadata.
         *
         * @return allowed child plugin ids
         */
        @Override
        public String[] getAllowedChildPlugins() {
            return new String[]{"regexp-pattern", "regexp-source", "regexp-result"};
        }
    }
    
    /**
     * Configuration schema for RegexpPlugin.
     */
    public static class RegexpPluginConfigurationSchema implements PluginConfigurationSchema {
        /**
         * Returns attribute definitions supported by this element.
         *
         * @return attribute definition array (empty for regexp)
         */
        @Override
        public PluginConfigurationSchema.AttributeDefinition[] getAttributeDefinitions() {
            return new PluginConfigurationSchema.AttributeDefinition[0];
        }
        
        /**
         * Looks up a single attribute definition by name.
         *
         * @param name attribute name
         * @return matching definition, or {@code null} when unknown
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
         * Returns required nested element names.
         *
         * @return required sub-element names
         */
        @Override
        public String[] getRequiredSubElements() {
            return new String[]{"regexp-pattern", "regexp-source"};
        }

        /**
         * Returns allowed nested element names from the configuration schema.
         *
         * @return allowed sub-element names
         */
        @Override
        public String[] getAllowedSubElements() {
            return new String[]{"regexp-pattern", "regexp-source", "regexp-result"};
        }

        /**
         * Returns optional XML attribute names.
         *
         * @return optional attribute names
         */
        @Override
        public String[] getOptionalAttributes() {
            return new String[]{"replace", "max", "flag-caseinsensitive", "flag-multiline", "flag-dotall", "flag-unicodecase", "flag-canoneq"};
        }

        /**
         * Returns required XML attribute names.
         *
         * @return required attribute names
         */
        @Override
        public String[] getRequiredAttributes() {
            return new String[0];
        }

        /**
         * Performs schema-level validation before execution.
         *
         * @param configuration configuration to validate
         * @throws PluginValidationException when configuration is invalid
         */
        @Override
        public void validate(PluginConfiguration configuration) throws PluginValidationException {
            if (configuration == null) {
                throw new PluginValidationException("Configuration cannot be null");
            }
        }
    }

    /**
     * Returns visual and catalog metadata for this processor.
     *
     * @return plugin metadata instance
     */
    @Override
    public PluginMetadata getMetadata() {
        return new RegexpPluginMetadata();
    }

    /**
     * Returns the configuration schema for regexp children and optional flags.
     *
     * @return schema from {@link RegexpPluginMetadata}
     */
    public PluginConfigurationSchema getConfigurationSchema() {
        return new RegexpPluginMetadata().getConfigurationSchema();
    }

    /**
     * Validates configuration before execution.
     *
     * @param configuration parsed regexp element configuration
     */
    @Override
    protected void doInitialize(PluginConfiguration configuration) {
        // Validate configuration first
        doValidateConfiguration(configuration);
        // Initialize plugin with configuration
    }

    /**
     * Ensures configuration is non-null; regexp-specific rules are enforced at runtime.
     *
     * @param configuration configuration to validate
     */
    @Override
    protected void doValidateConfiguration(PluginConfiguration configuration) {
        // No specific validation needed for regexp plugin placeholder
    }

    private String extractChildText(PluginConfiguration child, DynamicScopeContext context) throws InterruptedException {
        String direct = child.getProperty("_textContent", "");
        if (direct != null && !direct.trim().isEmpty()) {
            return direct;
        }

        DefaultPluginBodyExecutor executor = DefaultPluginBodyExecutor.forContext(context);
        Variable evaluated = executor.getBodyTextContent(child, context);
        if (evaluated == null || evaluated instanceof EmptyVariable) {
            return "";
        }
        return evaluated.toString();
    }

    /**
     * Clear all group variables from context (group0, group1, group2, etc.)
     * This fixes Bug #62: prevents group values from previous regexp executions
     * from persisting and interfering with subsequent regexp calls.
     * 
     * @param context the context to clear group variables from
     */
    private void clearAllGroupVariables(DynamicScopeContext context) {
        // Clear up to 100 group variables (more than enough for any practical regexp)
        // We don't know how many groups existed before, so clear a reasonable maximum
        for (int i = 0; i < 100; i++) {
            String groupVarName = "group" + i;
            try {
                // Try to remove the variable if it exists
                // Note: ScraperContext doesn't have a removeVar method, so we set to empty
                context.setLocalVar(groupVarName, EmptyVariable.INSTANCE);
            } catch (Exception e) {
                // Ignore any exceptions (e.g., if variable doesn't exist)
                // This is just defensive cleanup
            }
        }
    }
}
