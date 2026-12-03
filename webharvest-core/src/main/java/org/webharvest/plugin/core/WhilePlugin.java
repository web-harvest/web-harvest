/*
 * Copyright (c) 2006-2025 the original author or authors.
 *
 * Redistribution and use of this software in source and binary forms,
 * with or without modification, are permitted provided that the following
 * conditions are met:
 *
 * * Redistributions of source code must retain the above
 *   copyright notice, this list of conditions and the
 *   following disclaimer.
 *
 * * Redistributions in binary form must reproduce the above
 *   copyright notice, this list of conditions and the
 *   following disclaimer in the documentation and/or other
 *   materials provided with the distribution.
 *
 * * The name of Web-Harvest may not be used to endorse or promote
 *   products derived from this software without specific prior
 *   written permission.
 *
 * THIS SOFTWARE IS PROVIDED BY THE COPYRIGHT HOLDERS AND CONTRIBUTORS "AS IS"
 * AND ANY EXPRESS OR IMPLIED WARRANTIES, INCLUDING, BUT NOT LIMITED TO, THE
 * IMPLIED WARRANTIES OF MERCHANTABILITY AND FITNESS FOR A PARTICULAR PURPOSE
 * ARE DISCLAIMED. IN NO EVENT SHALL THE COPYRIGHT OWNER OR CONTRIBUTORS BE
 * LIABLE FOR ANY DIRECT, INDIRECT, INCIDENTAL, SPECIAL, EXEMPLARY, OR
 * CONSEQUENTIAL DAMAGES (INCLUDING, BUT NOT LIMITED TO, PROCUREMENT OF
 * SUBSTITUTE GOODS OR SERVICES; LOSS OF USE, DATA, OR PROFITS; OR BUSINESS
 * INTERRUPTION) HOWEVER CAUSED AND ON ANY THEORY OF LIABILITY, WHETHER IN
 * CONTRACT, STRICT LIABILITY, OR TORT (INCLUDING NEGLIGENCE OR OTHERWISE)
 * ARISING IN ANY WAY OUT OF THE USE OF THIS SOFTWARE, EVEN IF ADVISED OF THE
 * POSSIBILITY OF SUCH DAMAGE.
 */

package org.webharvest.plugin.core;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.webharvest.plugin.AbstractPlugin;
import org.webharvest.exception.ScraperExecutionExitException;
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
import org.webharvest.plugin.exceptions.PluginException;
import org.webharvest.plugin.exceptions.PluginValidationException;
import org.webharvest.runtime.DynamicScopeContext;
import org.webharvest.runtime.variables.EmptyVariable;
import org.webharvest.runtime.variables.ListVariable;
import org.webharvest.runtime.variables.NodeVariable;
import org.webharvest.runtime.variables.Variable;
import org.webharvest.WHConstants;
import org.webharvest.utils.CommonUtil;
import org.webharvest.runtime.templaters.BaseTemplater;
import org.webharvest.runtime.scripting.ScriptingLanguage;
import org.apache.commons.lang3.math.NumberUtils;
import java.util.ArrayList;
import java.util.List;

/**
 * Conditional iteration processor - repeats body execution while a boolean condition holds.
 *
 * <p>
 * The {@code &lt;while&gt;} processor evaluates its condition before each iteration,
 * runs child processors in the body while the condition is true and iteration limits
 * allow, and aggregates body results across iterations. Unlike {@code &lt;loop&gt;},
 * which walks a collection, {@code &lt;while&gt;} is intended for pagination,
 * polling, and other stop-when conditions.
 * </p>
 *
 * <h2>Condition attributes and evaluation</h2>
 * <p>
 * At runtime, the {@code test} attribute is read first; when absent or empty,
 * {@code condition} is used for backward compatibility (schema metadata still lists
 * {@code condition} as required). The attribute value is expanded with
 * {@link org.webharvest.runtime.templaters.BaseTemplater}, then evaluated with the
 * context scripting engine. A {@link Boolean} result is used directly; other
 * non-null values are interpreted via
 * {@link org.webharvest.utils.CommonUtil#isBooleanTrue(String)}. When the initial
 * evaluation throws, the implementation falls back to string truthiness on the
 * templated value. After each body iteration the condition is re-evaluated; a
 * re-evaluation failure stops the loop (condition treated as false). An empty or
 * whitespace-only condition typically yields no iterations.
 * </p>
 *
 * <h2>Iteration and safety limits</h2>
 * <p>
 * {@code maxloops} limits iterations: parsed as a number with default {@code 1000}
 * when omitted or non-numeric. The effective cap is
 * {@code Math.max(0, Math.min(parsedMax, 10000))}. Schema validation accepts
 * {@code maxloops} only in {@code 1}..{@code 1000000} when present. When the
 * condition literal is {@code true} (case-insensitive) and {@code maxloops} is not
 * set on the element, the loop stops after one iteration to avoid an unbounded
 * literal-true spin.
 * </p>
 *
 * <h2>Index variable lifecycle</h2>
 * <p>
 * Optional {@code index} names a zero-based counter in the parent scope: set to
 * {@code 0} before the loop, shadowed inside each nested iteration scope during
 * body execution, then advanced in the parent scope after each iteration completes.
 * </p>
 *
 * <h2>Nested scope and memory (Bug #19)</h2>
 * <p>
 * Each iteration runs inside
 * {@link DynamicScopeContext#executeWithinNewContext(java.util.concurrent.Callable)}
 * so temporary variables from the body are discarded after that iteration.
 * </p>
 *
 * <h2>Result aggregation and {@code empty}</h2>
 * <p>
 * When {@code empty} is false (default), each iteration's body result is flattened
 * with {@link Variable#toList()} into a {@link ListVariable}. When {@code empty} is
 * true, body output is not collected and {@link EmptyVariable} is returned.
 * An empty aggregate yields {@link EmptyVariable}.
 * </p>
 *
 * <h2>Exceptions and interruption</h2>
 * <p>
 * {@link org.webharvest.exception.ScraperExecutionExitException} propagates unchanged
 * (for example {@code &lt;exit&gt;} from the body). {@link InterruptedException} restores
 * the interrupt flag and propagates.
 * </p>
 *
 * <h2>Usage Examples</h2>
 *
 * <h3>Example 1: Bounded pagination with the loop index</h3>
 * <pre>{@code
 * &lt;?xml version="1.0" encoding="UTF-8"?&gt;
 * &lt;config xmlns="http://org.webharvest/schema/2.1/core"&gt;
 * &lt;while test="${i &lt; 5}" maxloops="20" index="i"&gt;
 *   &lt;http url="https://example.com/page/${i + 1}"/&gt;
 * &lt;/while&gt;
 * &lt;/config&gt;
 * }</pre>
 *
 * <h3>Example 2: Legacy {@code condition} attribute</h3>
 * <pre>{@code
 * &lt;while condition="${i &lt; 3}" maxloops="3" index="i"&gt;
 *   &lt;log&gt;Attempt ${i + 1}&lt;/log&gt;
 * &lt;/while&gt;
 * }</pre>
 *
 * <h3>Parameters</h3>
 * <ul>
 *   <li><strong>{@code test}</strong> (preferred) or <strong>{@code condition}</strong> — boolean expression evaluated each iteration</li>
 *   <li><strong>{@code index}</strong> — optional variable name for 0-based iteration counter</li>
 *   <li><strong>{@code maxloops}</strong> — iteration ceiling (runtime default 1000 when omitted; effective cap 10000)</li>
 *   <li><strong>{@code empty}</strong> — when true, discard aggregated output (default false)</li>
 *   <li><strong>{@code id}</strong> — optional element identifier</li>
 * </ul>
 *
 * <h3>Return Value</h3>
 * <p>
 * {@link ListVariable} of aggregated body values when {@code empty} is false and at least
 * one value was collected; otherwise {@link EmptyVariable}.
 * </p>
 *
 * <h3>Important Notes</h3>
 * <ul>
 *   <li><strong>Configuration snapshot</strong> — plugin configuration is read once at the start of {@link #doExecute(DynamicScopeContext)} so nested scope cleanup cannot invalidate a second read.</li>
 *   <li><strong>Schema vs runtime</strong> — {@code test} is the runtime-preferred attribute name but is not duplicated in {@link WhilePluginConfigurationSchema#getAttributeDefinitions()}.</li>
 *   <li><strong>Child allow-list</strong> — {@link WhilePluginMetadata#getAllowedChildPlugins()} returns an empty array (any child in visual metadata); XML body children are governed by {@link WhilePluginConfigurationSchema#getAllowedSubElements()}</li>
 * </ul>
 *
 * <h3>Related Processors</h3>
 * <ul>
 *   <li>{@code &lt;loop&gt;} — iterate over collections</li>
 *   <li>{@code &lt;if&gt;} — single-shot conditional execution</li>
 *   <li>{@code &lt;exit&gt;} — leave the while loop</li>
 * </ul>
 *
 * @author WebHarvest Team
 * @version 2.2.0
 * @since 1.0
 * @see LoopPlugin
 */

@CorePlugin(
    elementName = "while",
    description = "While plugin that provides while loop functionality",
    version = "2.1.0",
    category = "Control"
)
public class WhilePlugin extends AbstractPlugin {

    private static final Logger LOGGER = LoggerFactory.getLogger("org.webharvest.plugin.core.WhilePlugin");

    /**
     * Metadata for WhilePlugin.
     * 
     * <p>Master plugin - can contain any child plugins. Repeats execution while condition is true.</p>
     */
    public static class WhilePluginMetadata implements VisualPluginMetadata {
        /**
         * Returns the catalog identifier for this processor.
         *
         * @return stable plugin id
         */
        @Override
        public String getId() {
            return "while";
        }

        /**
         * Returns the display name shown in tooling.
         *
         * @return human-readable plugin name
         */
        @Override
        public String getName() {
            return "While";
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
            return "Repeats execution while condition remains true. Unlike loop which iterates over collections, while continues until condition becomes false or maxloops limit is reached. Essential for pagination, API polling, and conditional repetition.";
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
            CorePlugin annotation = WhilePlugin.class.getAnnotation(CorePlugin.class);
            return annotation != null ? annotation.category() : "Control";
        }

        /**
         * Returns search tags associated with this processor.
         *
         * @return tag array (never {@code null})
         */
        @Override
        public String[] getTags() {
            return new String[]{"core", "while", "loop", "iteration", "condition", "control", "container", "master"};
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
            return WhilePlugin.class.getName();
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
            return "while";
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
            return new WhilePluginConfigurationSchema();
        }
        
        // VisualPluginMetadata implementation
        /**
         * Returns the Font Awesome icon class for visual tooling.
         *
         * @return icon css classes
         */
        @Override
        public String getIcon() {
            return "fas fa-redo";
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
                new InputPort("condition", "Boolean condition to evaluate (from condition attribute)", PortType.STRING, true)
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
            return "Repeats execution while condition remains true. Unlike loop which iterates over collections, while continues until condition becomes false or maxloops limit is reached. Essential for pagination, API polling, and conditional repetition. Can contain any child plugins.";
        }
        
        /**
         * Returns editor shortcuts associated with this processor.
         *
         * @return shortcut definitions
         */
        @Override
        public KeyboardShortcut[] getKeyboardShortcuts() {
            return new KeyboardShortcut[]{
                new KeyboardShortcut("Cmd+Shift+W", "Add While", false)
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
                "While Plugin",
                "Repeats execution while condition remains true. Unlike loop which iterates over collections, while continues until condition becomes false or maxloops limit is reached.",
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
         * @return {@code null} because While is a standalone container processor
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
     * Configuration schema for WhilePlugin.
     */
    public static class WhilePluginConfigurationSchema implements PluginConfigurationSchema {
        /**
         * Returns attribute definitions supported by this element.
         *
         * @return attribute definition array
         */
        @Override
        public PluginConfigurationSchema.AttributeDefinition[] getAttributeDefinitions() {
            return new PluginConfigurationSchema.AttributeDefinition[]{
                        new PluginConfigurationSchema.AttributeDefinition() {
                            /**
                             * Returns the attribute name.
                             *
                             * @return attribute local name
                             */
                            @Override
                            public String getName() {
                                return "id";
                            }

                            /**
                             * Returns the attribute value type.
                             *
                             * @return attribute type
                             */
                            @Override
                            public PluginConfigurationSchema.AttributeType getType() {
                                return PluginConfigurationSchema.AttributeType.STRING;
                            }

                            /**
                             * Reports whether the attribute must be present on the element.
                             *
                             * @return {@code true} when required
                             */
                            @Override
                            public boolean isRequired() {
                                return false;
                            }

                            /**
                             * Returns the default attribute value when omitted.
                             *
                             * @return default value or {@code null} when none
                             */
                            @Override
                            public String getDefaultValue() {
                                return null;
                            }

                            /**
                             * Returns human-readable documentation for this attribute.
                             *
                             * @return attribute description
                             */
                            @Override
                            public String getDescription() {
                                return "Optional identifier for the while element";
                            }

                            @Override
                            public String[] getAllowedValues() {
                                return null;
                            }

                            /**
                             * Returns the minimum numeric constraint, if applicable.
                             *
                             * @return min value or {@code null} when not constrained
                             */
                            @Override
                            public Number getMinValue() {
                                return null;
                            }

                            /**
                             * Returns the maximum numeric constraint, if applicable.
                             *
                             * @return max value or {@code null} when not constrained
                             */
                            @Override
                            public Number getMaxValue() {
                                return null;
                            }

                            /**
                             * Returns a validation pattern for string attributes, if any.
                             *
                             * @return pattern or {@code null} when not used
                             */
                            @Override
                            public String getPattern() {
                                return null;
                            }
                        },
                        new PluginConfigurationSchema.AttributeDefinition() {
                            /**
                             * Returns the attribute name.
                             *
                             * @return attribute local name
                             */
                            @Override
                            public String getName() {
                                return "condition";
                            }

                            /**
                             * Returns the attribute value type.
                             *
                             * @return attribute type
                             */
                            @Override
                            public PluginConfigurationSchema.AttributeType getType() {
                                return PluginConfigurationSchema.AttributeType.STRING;
                            }

                            /**
                             * Reports whether the attribute must be present on the element.
                             *
                             * @return {@code true} when required
                             */
                            @Override
                            public boolean isRequired() {
                                return true;
                            }

                            /**
                             * Returns the default attribute value when omitted.
                             *
                             * @return default value or {@code null} when none
                             */
                            @Override
                            public String getDefaultValue() {
                                return null;
                            }

                            /**
                             * Returns human-readable documentation for this attribute.
                             *
                             * @return attribute description
                             */
                            @Override
                            public String getDescription() {
                                return "Condition to evaluate for loop continuation";
                            }

                            @Override
                            public String[] getAllowedValues() {
                                return null;
                            }

                            /**
                             * Returns the minimum numeric constraint, if applicable.
                             *
                             * @return min value or {@code null} when not constrained
                             */
                            @Override
                            public Number getMinValue() {
                                return null;
                            }

                            /**
                             * Returns the maximum numeric constraint, if applicable.
                             *
                             * @return max value or {@code null} when not constrained
                             */
                            @Override
                            public Number getMaxValue() {
                                return null;
                            }

                            /**
                             * Returns a validation pattern for string attributes, if any.
                             *
                             * @return pattern or {@code null} when not used
                             */
                            @Override
                            public String getPattern() {
                                return null;
                            }
                        },
                        new PluginConfigurationSchema.AttributeDefinition() {
                            /**
                             * Returns the attribute name.
                             *
                             * @return attribute local name
                             */
                            @Override
                            public String getName() {
                                return "index";
                            }

                            /**
                             * Returns the attribute value type.
                             *
                             * @return attribute type
                             */
                            @Override
                            public PluginConfigurationSchema.AttributeType getType() {
                                return PluginConfigurationSchema.AttributeType.STRING;
                            }

                            /**
                             * Reports whether the attribute must be present on the element.
                             *
                             * @return {@code true} when required
                             */
                            @Override
                            public boolean isRequired() {
                                return false;
                            }

                            /**
                             * Returns the default attribute value when omitted.
                             *
                             * @return default value or {@code null} when none
                             */
                            @Override
                            public String getDefaultValue() {
                                return null;
                            }

                            /**
                             * Returns human-readable documentation for this attribute.
                             *
                             * @return attribute description
                             */
                            @Override
                            public String getDescription() {
                                return "Variable name for loop index";
                            }

                            @Override
                            public String[] getAllowedValues() {
                                return null;
                            }

                            /**
                             * Returns the minimum numeric constraint, if applicable.
                             *
                             * @return min value or {@code null} when not constrained
                             */
                            @Override
                            public Number getMinValue() {
                                return null;
                            }

                            /**
                             * Returns the maximum numeric constraint, if applicable.
                             *
                             * @return max value or {@code null} when not constrained
                             */
                            @Override
                            public Number getMaxValue() {
                                return null;
                            }

                            /**
                             * Returns a validation pattern for string attributes, if any.
                             *
                             * @return pattern or {@code null} when not used
                             */
                            @Override
                            public String getPattern() {
                                return null;
                            }
                        },
                        new PluginConfigurationSchema.AttributeDefinition() {
                            /**
                             * Returns the attribute name.
                             *
                             * @return attribute local name
                             */
                            @Override
                            public String getName() {
                                return "maxloops";
                            }

                            /**
                             * Returns the attribute value type.
                             *
                             * @return attribute type
                             */
                            @Override
                            public PluginConfigurationSchema.AttributeType getType() {
                                return PluginConfigurationSchema.AttributeType.INTEGER;
                            }

                            /**
                             * Reports whether the attribute must be present on the element.
                             *
                             * @return {@code true} when required
                             */
                            @Override
                            public boolean isRequired() {
                                return false;
                            }

                            /**
                             * Returns the default attribute value when omitted.
                             *
                             * @return default value or {@code null} when none
                             */
                            @Override
                            public String getDefaultValue() {
                                return "1000";
                            }

                            /**
                             * Returns human-readable documentation for this attribute.
                             *
                             * @return attribute description
                             */
                            @Override
                            public String getDescription() {
                                return "Maximum number of loop iterations";
                            }

                            @Override
                            public String[] getAllowedValues() {
                                return null;
                            }

                            /**
                             * Returns the minimum numeric constraint, if applicable.
                             *
                             * @return min value or {@code null} when not constrained
                             */
                            @Override
                            public Number getMinValue() {
                                return 1;
                            }

                            /**
                             * Returns the maximum numeric constraint, if applicable.
                             *
                             * @return max value or {@code null} when not constrained
                             */
                            @Override
                            public Number getMaxValue() {
                                return 1000000;
                            }

                            /**
                             * Returns a validation pattern for string attributes, if any.
                             *
                             * @return pattern or {@code null} when not used
                             */
                            @Override
                            public String getPattern() {
                                return null;
                            }
                        },
                        new PluginConfigurationSchema.AttributeDefinition() {
                            /**
                             * Returns the attribute name.
                             *
                             * @return attribute local name
                             */
                            @Override
                            public String getName() {
                                return "empty";
                            }

                            /**
                             * Returns the attribute value type.
                             *
                             * @return attribute type
                             */
                            @Override
                            public PluginConfigurationSchema.AttributeType getType() {
                                return PluginConfigurationSchema.AttributeType.BOOLEAN;
                            }

                            /**
                             * Reports whether the attribute must be present on the element.
                             *
                             * @return {@code true} when required
                             */
                            @Override
                            public boolean isRequired() {
                                return false;
                            }

                            /**
                             * Returns the default attribute value when omitted.
                             *
                             * @return default value or {@code null} when none
                             */
                            @Override
                            public String getDefaultValue() {
                                return "false";
                            }

                            /**
                             * Returns human-readable documentation for this attribute.
                             *
                             * @return attribute description
                             */
                            @Override
                            public String getDescription() {
                                return "Whether to return empty result (true) or collect results (false)";
                            }

                            @Override
                            public String[] getAllowedValues() {
                                return new String[]{"true", "false"};
                            }

                            /**
                             * Returns the minimum numeric constraint, if applicable.
                             *
                             * @return min value or {@code null} when not constrained
                             */
                            @Override
                            public Number getMinValue() {
                                return null;
                            }

                            /**
                             * Returns the maximum numeric constraint, if applicable.
                             *
                             * @return max value or {@code null} when not constrained
                             */
                            @Override
                            public Number getMaxValue() {
                                return null;
                            }

                            /**
                             * Returns a validation pattern for string attributes, if any.
                             *
                             * @return pattern or {@code null} when not used
                             */
                            @Override
                            public String getPattern() {
                                return null;
                            }
                        }
                    };
                }
                
                /**
                 * Looks up a single attribute definition by name.
                 *
                 * @param name attribute name
                 * @return matching definition, or {@code null} when unknown
                 */
                @Override
                public PluginConfigurationSchema.AttributeDefinition getAttribute(String name) {
                    for (PluginConfigurationSchema.AttributeDefinition attr : getAttributeDefinitions()) {
                        if (attr.getName().equals(name)) {
                            return attr;
                        }
                    }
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
                 * @return required sub-element names (may be empty)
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
                    return new String[]{"id", "index", "maxloops", "empty"};
                }

                /**
                 * Returns required XML attribute names.
                 *
                 * @return required attribute names
                 */
                @Override
                public String[] getRequiredAttributes() {
                    return new String[]{"condition"};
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
                    
                    String condition = configuration.getProperty("condition");
                    // Allow empty condition - it will be treated as false
                    // if (condition == null || condition.trim().isEmpty()) {
                    //     throw new PluginValidationException("Condition attribute is required");
                    // }
                    
                    String maxloops = configuration.getProperty("maxloops");
                    if (maxloops != null && !maxloops.trim().isEmpty()) {
                        try {
                            int maxLoopsValue = Integer.parseInt(maxloops);
                            if (maxLoopsValue < 1 || maxLoopsValue > 1000000) {
                                throw new PluginValidationException("Maxloops must be between 1 and 1000000");
                            }
                        } catch (NumberFormatException e) {
                            throw new PluginValidationException("Maxloops must be a valid integer");
                        }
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
        return new WhilePluginMetadata();
    }

    /**
     * Returns the configuration schema for while attributes and executable body content.
     *
     * @return schema from {@link WhilePluginMetadata}
     */
    public PluginConfigurationSchema getConfigurationSchema() {
        return new WhilePluginMetadata().getConfigurationSchema();
    }

    /**
     * Validates configuration and prepares the processor for execution.
     *
     * @param configuration parsed while element configuration
     * @throws PluginException if initialization fails
     */
    @Override
    protected void doInitialize(PluginConfiguration configuration) throws PluginException {
        // Validate configuration first
        doValidateConfiguration(configuration);
        // Initialize plugin with configuration
    }

    /**
     * Validates while attributes; allows empty condition (treated as false at runtime).
     *
     * @param configuration configuration to validate
     * @throws PluginValidationException when configuration is {@code null} or maxloops is invalid
     */
    @Override
    protected void doValidateConfiguration(PluginConfiguration configuration) throws PluginValidationException {
        if (configuration == null) {
            throw new PluginValidationException("Configuration cannot be null");
        }
        
        String condition = configuration.getProperty("condition");
        // Allow empty condition - it will be treated as false
        // if (condition == null || condition.trim().isEmpty()) {
        //     throw new PluginValidationException("Condition attribute is required");
        // }
        
        String maxloops = configuration.getProperty("maxloops");
        if (maxloops != null && !maxloops.trim().isEmpty()) {
            try {
                int maxLoopsValue = Integer.parseInt(maxloops);
                if (maxLoopsValue < 1 || maxLoopsValue > 1000000) {
                    throw new PluginValidationException("Maxloops must be between 1 and 1000000");
                }
            } catch (NumberFormatException e) {
                throw new PluginValidationException("Maxloops must be a valid integer");
            }
        }
    }

    /**
     * Runs the while loop: evaluates condition, executes body in nested scopes, aggregates results.
     *
     * @param context execution scope
     * @return aggregated body results, or {@link EmptyVariable} when {@code empty} is true or no values collected
     * @throws InterruptedException when a nested processor is interrupted
     * @throws RuntimeException when plugin configuration is missing at execution time
     */
    @Override
    protected Variable doExecute(DynamicScopeContext context) throws InterruptedException {
        LOGGER.debug("WhilePlugin.doExecute: START");
        
        // Snapshot plugin configuration once so cleanup cannot invalidate a second read.
        PluginConfiguration config = getConfiguration();
        if (config == null) {
            throw new RuntimeException("WhilePlugin requires valid configuration - check XML structure");
        }
        LOGGER.trace("WhilePlugin.doExecute: config=" + config);
        LOGGER.trace("WhilePlugin.doExecute: config.getClass()=" + (config != null ? config.getClass().getName() : "null"));

        // Get while configuration - using the same logic as original WhileProcessor
        String index = config.getProperty("index", "");
        String maxLoopsString = config.getProperty("maxloops", "");
        // XML schema defines 'test' attribute (renamed from 'condition')
        String condition = config.getProperty("test", "");
        LOGGER.debug("doExecute: config.getProperty('test', '')='" + condition + "'");
        // If 'test' is not found, try 'condition' for backward compatibility
        if (condition.isEmpty()) {
            condition = config.getProperty("condition", "");
            LOGGER.debug("doExecute: config.getProperty('condition', '')='" + condition + "'");
        }
        boolean isEmpty = CommonUtil.getBooleanValue(config.getProperty("empty", "false"), false);

        LOGGER.trace("WhilePlugin.doExecute: condition='" + condition + "', index='" + index + "', maxLoops='" + maxLoopsString + "', isEmpty=" + isEmpty);

        final List<Object> resultList = new ArrayList<Object>();
        int i = 0;

        // Define the zero-based index in the parent scope. Each iteration temporarily
        // shadows it inside the nested scope; the next value is committed after that scope exits.
        if (index != null && !index.isEmpty()) {
            context.setLocalVar(index, new NodeVariable(String.valueOf(i)));
        }

        // Evaluate condition using BaseTemplater like original WhileProcessor
        String evaluatedCondition = BaseTemplater.evaluateToString(condition, context.getScriptingLanguage(), context);
        LOGGER.debug("doExecute: evaluatedCondition='" + evaluatedCondition + "'");
        LOGGER.trace("WhilePlugin.doExecute: context.getScriptingLanguage()=" + context.getScriptingLanguage());
        

        // Try to evaluate as boolean using BeanShell directly
        boolean conditionResult = false;
        try {
            // Use BeanShell to evaluate the already-evaluated condition as a boolean expression
            org.webharvest.runtime.scripting.ScriptSource scriptSource = 
                new org.webharvest.runtime.scripting.ScriptSource(evaluatedCondition, context.getScriptingLanguage());
            Object result = BaseTemplater.scriptEngineFactory.getEngine(scriptSource).evaluate(context, scriptSource);
            LOGGER.trace("WhilePlugin.doExecute: BeanShell result=" + result + ", type=" + (result != null ? result.getClass().getName() : "null"));
            
            if (result instanceof Boolean) {
                conditionResult = (Boolean) result;
            } else if (result != null) {
                // Try to convert to boolean
                String resultStr = result.toString();
                conditionResult = CommonUtil.isBooleanTrue(resultStr);
            }
            LOGGER.trace("WhilePlugin.doExecute: conditionResult=" + conditionResult);
        } catch (Exception e) {
            LOGGER.trace("WhilePlugin.doExecute: Error evaluating condition: " + e.getMessage());
            // Fallback to string evaluation
            conditionResult = CommonUtil.isBooleanTrue(evaluatedCondition);
        }

        // Iterates while testing variable represents boolean true or loop limit is exceeded
        final double maxLoops = NumberUtils.toDouble(maxLoopsString, 1000); // Use 1000 as default instead of DEFAULT_MAX_LOOPS
        
        // Apply safety limits to prevent infinite loops
        final double safeMaxLoops = Math.max(0, Math.min(maxLoops, 10000)); // Minimum 0, Maximum 10000 iterations
        LOGGER.trace("WhilePlugin.doExecute: maxLoops=" + maxLoops + ", safeMaxLoops=" + safeMaxLoops);

        // Use conditionResult from BaseTemplater.evaluateToVariable
        while (conditionResult && (i < safeMaxLoops)) {
            LOGGER.debug("doExecute: Loop iteration " + i + ", evaluatedCondition='" + evaluatedCondition + "'");
            
            // Bug #19 Fix: Execute each iteration in nested context
            // This automatically cleans up variables created in loop body
            final int currentIteration = i;
            
            try {
                Variable loopResult = context.executeWithinNewContext(() -> {
                    // Define current value of index variable in nested context
                    if (index != null && !index.isEmpty()) {
                        context.setLocalVar(index, new NodeVariable(String.valueOf(currentIteration)));
                    }
                    
                    // Execute body content using new architecture
                    LOGGER.debug("doExecute: About to execute body content");
                    Variable bodyResult = executeBody(context);
                    LOGGER.trace("WhilePlugin.doExecute: Body result.class=" + (bodyResult != null ? bodyResult.getClass().getName() : "null"));
                    LOGGER.trace("WhilePlugin.doExecute: Body result=" + bodyResult);
                    
                    return bodyResult;
                });
                
                if (!isEmpty) {
                    resultList.addAll(loopResult.toList());
                }
            } catch (ScraperExecutionExitException e) {
                throw e;
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw e;
            }

            i++;
            
            // Commit the next zero-based index outside the iteration scope.
            if (index != null && !index.isEmpty()) {
                context.setLocalVar(index, new NodeVariable(String.valueOf(i)));
            }

            // Re-evaluate condition for next iteration using BeanShell
            try {
                // Re-evaluate the condition using BaseTemplater first
                String reEvaluatedCondition = BaseTemplater.evaluateToString(condition, context.getScriptingLanguage(), context);
                LOGGER.debug("doExecute: Re-evaluated condition='" + reEvaluatedCondition + "'");
                
                // Then evaluate as boolean using BeanShell
                org.webharvest.runtime.scripting.ScriptSource scriptSource = 
                    new org.webharvest.runtime.scripting.ScriptSource(reEvaluatedCondition, context.getScriptingLanguage());
                Object result = BaseTemplater.scriptEngineFactory.getEngine(scriptSource).evaluate(context, scriptSource);
                LOGGER.trace("WhilePlugin.doExecute: Re-evaluated BeanShell result=" + result + ", type=" + (result != null ? result.getClass().getName() : "null"));
                
                if (result instanceof Boolean) {
                    conditionResult = (Boolean) result;
                } else if (result != null) {
                    String resultStr = result.toString();
                    conditionResult = CommonUtil.isBooleanTrue(resultStr);
                }
                LOGGER.trace("WhilePlugin.doExecute: Re-evaluated conditionResult=" + conditionResult);
            } catch (Exception e) {
                LOGGER.trace("WhilePlugin.doExecute: Error re-evaluating condition: " + e.getMessage());
                conditionResult = false;
            }

            // Preserve the single-iteration safety behavior only for a literal
            // constant true condition. A dynamic expression may evaluate to the
            // string "true" initially and still need further iterations.
            if ("true".equalsIgnoreCase(condition == null ? "" : condition.trim())
                    && i > 0 && maxLoopsString.isEmpty()) {
                LOGGER.trace("Breaking infinite loop for literal true condition without maxloops");
                break;
            }
        }

        LOGGER.trace("WhilePlugin.doExecute: Loop finished, i=" + i + ", resultList.size=" + resultList.size());
        if (isEmpty) {
            return EmptyVariable.INSTANCE;
        } else {
            return resultList.isEmpty() ? EmptyVariable.INSTANCE : new ListVariable(resultList);
        }
    }

    
}





