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

import org.webharvest.plugin.AbstractPlugin;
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
import org.webharvest.runtime.scripting.ScriptEngineFactory;
import org.webharvest.runtime.scripting.ScriptSource;
import org.webharvest.runtime.scripting.ScriptingLanguage;
import org.webharvest.runtime.templaters.BaseTemplater;
import org.webharvest.runtime.variables.EmptyVariable;
import org.webharvest.runtime.variables.Variable;
import org.webharvest.utils.CommonUtil;
import com.google.inject.Inject;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Script execution processor - execute JavaScript, Groovy, or BeanShell code for complex logic.
 * 
 * <p>
 * The {@code <script>} processor enables execution of arbitrary code in multiple scripting
 * languages. This is essential for complex data transformations, arithmetic operations,
 * API calls, conditional logic, and any processing that's difficult to express in pure XML.
 * </p>
 * 
 * <p>When {@code language} is absent, the plugin inherits the active language from {@link DynamicScopeContext#getScriptingLanguage()}.</p>
 * <h2>Supported Languages</h2>
 * <ul>
 *   <li><strong>JavaScript:</strong> Rhino engine, ECMAScript 5 compatible</li>
 *   <li><strong>Groovy:</strong> Full Groovy language support with Java interop</li>
 *   <li><strong>BeanShell:</strong> Lightweight Java-like scripting</li>
 * </ul>
 * 
 * <h3>Context API</h3>
 * <p>Scripts have access to the WebHarvest context via the {@code context} object:</p>
 * <ul>
 *   <li><strong>context.getVar("name"):</strong> Get variable value (returns Variable object)</li>
 *   <li><strong>context.setVar("name", value):</strong> Set variable (deprecated, use return value)</li>
 *   <li><strong>context.getCharset():</strong> Get current character encoding</li>
 *   <li><strong>context.getScriptingLanguage():</strong> Get active scripting language</li>
 * </ul>
 * 
 * <p><strong>Accessing variable values as String:</strong></p>
 * <pre>{@code
 * var username = context.getVar("username").toString();
 * var count = parseInt(context.getVar("count").toString());
 * }</pre>
 * 
 * <h3>Usage Examples</h3>
 * 
 * <h3>Example 1: Arithmetic operations (real math, not string concat)</h3>
 * <pre>{@code
 * &lt;?xml version="1.0" encoding="UTF-8"?&gt;
 * &lt;config xmlns="http://org.webharvest/schema/2.1/core"&gt;
 * &lt;def var="price" value="99.99"/&gt;
 * &lt;def var="quantity" value="5"/&gt;
 * 
 * &lt;def var="total"&gt;
 *   &lt;script language="javascript"&gt;
 *     <![CDATA[
 *       var price = parseFloat(context.getVar("price").toString());
 *       var qty = parseInt(context.getVar("quantity").toString());
 *       price * qty;  // Returns: 499.95
 *     ]]>
 *   &lt;/script&gt;
 * &lt;/def&gt;
 * &lt;/config&gt;
 * }</pre>
 * 
 * <h3>Example 2: String manipulation</h3>
 * <pre>{@code
 * &lt;?xml version="1.0" encoding="UTF-8"?&gt;
 * &lt;config xmlns="http://org.webharvest/schema/2.1/core"&gt;
 * &lt;def var="email" value="USER@EXAMPLE.COM"/&gt;
 * 
 * &lt;def var="normalizedEmail"&gt;
 *   &lt;script&gt;
 *     <![CDATA[
 *       var email = context.getVar("email").toString();
 *       email.toLowerCase();  // Returns: user@example.com
 *     ]]>
 *   &lt;/script&gt;
 * &lt;/def&gt;
 * &lt;/config&gt;
 * }</pre>
 * 
 * <h3>Example 3: Conditional logic</h3>
 * <pre>{@code
 * &lt;?xml version="1.0" encoding="UTF-8"?&gt;
 * &lt;config xmlns="http://org.webharvest/schema/2.1/core"&gt;
 * &lt;def var="httpStatus" value="404"/&gt;
 * 
 * &lt;def var="shouldRetry"&gt;
 *   &lt;script&gt;
 *     <![CDATA[
 *       var status = parseInt(context.getVar("httpStatus").toString());
 *       
 *       if (status >= 500 && status < 600) {
 *         "true";  // Server error - retry
 *       } else if (status == 429) {
 *         "true";  // Rate limit - retry
 *       } else {
 *         "false";  // Don't retry
 *       }
 *     ]]>
 *   &lt;/script&gt;
 * &lt;/def&gt;
 * 
 * &lt;if condition="${shouldRetry}"&gt;
 *   &lt;sleep time="5000"/&gt;
 *   &lt;http url="${url}"/&gt;
 * &lt;/if&gt;
 * &lt;/config&gt;
 * }</pre>
 * 
 * <h3>Example 4: JSON parsing and manipulation</h3>
 * <pre>{@code
 * &lt;?xml version="1.0" encoding="UTF-8"?&gt;
 * &lt;config xmlns="http://org.webharvest/schema/2.1/core"&gt;
 * &lt;def var="jsonData"&gt;
 *   &lt;http url="https://api.example.com/data"/&gt;
 * &lt;/def&gt;
 * 
 * &lt;def var="extractedValue"&gt;
 *   &lt;script&gt;
 *     <![CDATA[
 *       var json = context.getVar("jsonData").toString();
 *       var obj = JSON.parse(json);
 *       obj.users[0].name;  // Extract nested value
 *     ]]>
 *   &lt;/script&gt;
 * &lt;/def&gt;
 * &lt;/config&gt;
 * }</pre>
 * 
 * <h3>Example 5: Date formatting</h3>
 * <pre>{@code
 * &lt;?xml version="1.0" encoding="UTF-8"?&gt;
 * &lt;config xmlns="http://org.webharvest/schema/2.1/core"&gt;
 * &lt;def var="timestamp" value="1609459200000"/&gt;
 * 
 * &lt;def var="formattedDate"&gt;
 *   &lt;script&gt;
 *     <![CDATA[
 *       var ts = parseInt(context.getVar("timestamp").toString());
 *       var date = new Date(ts);
 *       date.toISOString();  // Returns: 2021-01-01T00:00:00.000Z
 *     ]]>
 *   &lt;/script&gt;
 * &lt;/def&gt;
 * &lt;/config&gt;
 * }</pre>
 * 
 * <h3>Example 6: Complex URL building</h3>
 * <pre>{@code
 * &lt;?xml version="1.0" encoding="UTF-8"?&gt;
 * &lt;config xmlns="http://org.webharvest/schema/2.1/core"&gt;
 * &lt;def var="baseUrl" value="https://api.example.com"/&gt;
 * &lt;def var="endpoint" value="users"/&gt;
 * &lt;def var="userId" value="123"/&gt;
 * &lt;def var="fields"&gt;name,email,age&lt;/def&gt;
 * 
 * &lt;def var="fullUrl"&gt;
 *   &lt;script&gt;
 *     <![CDATA[
 *       var base = context.getVar("baseUrl").toString();
 *       var ep = context.getVar("endpoint").toString();
 *       var id = context.getVar("userId").toString();
 *       var fields = context.getVar("fields").toString();
 *       
 *       base + "/" + ep + "/" + id + "?fields=" + encodeURIComponent(fields);
 *       // Returns: https://api.example.com/users/123?fields=name%2Cemail%2Cage
 *     ]]>
 *   &lt;/script&gt;
 * &lt;/def&gt;
 * &lt;/config&gt;
 * }</pre>
 * 
 * <h3>Example 7: Groovy for Java library access</h3>
 * <pre>{@code
 * &lt;?xml version="1.0" encoding="UTF-8"?&gt;
 * &lt;config xmlns="http://org.webharvest/schema/2.1/core"&gt;
 * &lt;def var="uuid"&gt;
 *   &lt;script language="groovy"&gt;
 *     <![CDATA[
 *       import java.util.UUID
 *       UUID.randomUUID().toString()
 *     ]]>
 *   &lt;/script&gt;
 * &lt;/def&gt;
 * &lt;/config&gt;
 * }</pre>
 * 
 * <h3>Example 8: Compute and return an incremented value</h3>
 * <pre>{@code
 * &lt;?xml version="1.0" encoding="UTF-8"?&gt;
 * &lt;config xmlns="http://org.webharvest/schema/2.1/core"&gt;
 * &lt;def var="counter" value="4"/&gt;
 * &lt;def var="nextCounter"&gt;
 *   &lt;script&gt;
 *     <![CDATA[
 *       var current = parseInt(context.getVar("counter").toString());
 *       current + 1;
 *     ]]>
 *   &lt;/script&gt;
 * &lt;/def&gt;
 * &lt;/config&gt;
 * }</pre>
 * 
 * <h3>Language Selection</h3>
 * 
 * <p>Set language via attribute or config default:</p>
 * <pre>{@code
 * &lt;?xml version="1.0" encoding="UTF-8"?&gt;
 * &lt;config xmlns="http://org.webharvest/schema/2.1/core"&gt;
 * &lt;!-- Explicit JavaScript selection --&gt;
 * &lt;script language="javascript"&gt;
 *   var x = 42;
 * &lt;/script&gt;
 * 
 * &lt;!-- Groovy --&gt;
 * &lt;script language="groovy"&gt;
 *   def x = 42
 * &lt;/script&gt;
 * 
 * &lt;!-- BeanShell --&gt;
 * &lt;script language="beanshell"&gt;
 *   int x = 42;
 * &lt;/script&gt;
 * &lt;/config&gt;
 * }</pre>
 * 
 * <h3>Return Values</h3>
 * <p>
 * The last expression in the script is returned as the processor result.
 * It's automatically converted to a Variable object:
 * </p>
 * <ul>
 *   <li><strong>String:</strong> Wrapped in NodeVariable</li>
 *   <li><strong>Number:</strong> Converted to String, wrapped in NodeVariable</li>
 *   <li><strong>Boolean:</strong> Converted to "true"/"false"</li>
 *   <li><strong>null/undefined:</strong> EmptyVariable</li>
 *   <li><strong>Variable object:</strong> Returned as-is</li>
 * </ul>
 * 
 * <h3>Best Practices</h3>
 * <ul>
 *   <li><strong>Use CDATA:</strong> Wrap script in {@code <![CDATA[...]]>} to avoid XML escaping issues</li>
 *   <li><strong>Error handling:</strong> Use try-catch in scripts for robust execution</li>
 *   <li><strong>Variable conversion:</strong> Always call {@code .toString()} on Variable objects</li>
 *   <li><strong>Type safety:</strong> Use parseInt(), parseFloat() for numeric operations</li>
 *   <li><strong>Keep it simple:</strong> Complex logic should be in Java plugins, not scripts</li>
 * </ul>
 * 
 * <h3>Common Use Cases</h3>
 * <ul>
 *   <li><strong>Math operations:</strong> Real arithmetic (multiplication, division, etc.)</li>
 *   <li><strong>String processing:</strong> Regex, formatting, encoding</li>
 *   <li><strong>Date/time handling:</strong> Parsing, formatting, calculations</li>
 *   <li><strong>Conditional logic:</strong> Complex if/else branching</li>
 *   <li><strong>JSON manipulation:</strong> Parsing, transformation, extraction</li>
 *   <li><strong>API signatures:</strong> HMAC, OAuth, request signing</li>
 * </ul>
 * 
 * <h3>Performance Considerations</h3>
 * <ul>
 *   <li><strong>Engine lifecycle:</strong> The injected {@link ScriptEngineFactory} is asked for an engine on each execution; caching and reuse are factory-specific</li>
 *   <li><strong>Engine initialization:</strong> First script execution may be slower</li>
 *   <li><strong>Groovy overhead:</strong> Groovy is slower than JavaScript but more powerful</li>
 *   <li><strong>Avoid in loops:</strong> Extract logic outside loop when possible</li>
 * </ul>
 * 
 * <h3>Important Notes</h3>
 * <ul>
 *   <li><strong>CDATA required:</strong> Use {@code <![CDATA[...]]>} for any code with {@code <, >, &}</li>
 *   <li><strong>Context access:</strong> {@code context} object is always available</li>
 *   <li><strong>Last expression:</strong> The final evaluated expression is returned</li>
 *   <li><strong>No side effects:</strong> Prefer returning values over context.setVar()</li>
 *   <li><strong>Thread safety:</strong> Engine reuse and isolation are determined by the injected {@link ScriptEngineFactory} and scripting engine</li>
 * </ul>
 * 
 * <h3>Related Processors</h3>
 * <ul>
 *   <li>{@code <template>} - Simple variable interpolation (faster than script)</li>
 *   <li>{@code <def>} - Variable assignment</li>
 *   <li>{@code <function>} - Define reusable script functions</li>
 * </ul>
 * 
 * @author WebHarvest Team
 * @version 2.2.0
 * @since 1.0
 */
@CorePlugin(
    elementName = "script",
    description = "Script plugin that executes script code in various scripting languages",
    version = "2.1.0",
    category = "Processing"
)
public class ScriptPlugin extends AbstractPlugin {

    private static final Logger LOGGER = LoggerFactory.getLogger("org.webharvest.plugin.core.ScriptPlugin");

    @Inject
    private ScriptEngineFactory scriptEngineFactory;

    private ScriptEngineFactory runtimeDefaultScriptEngineFactory;

    /**
     * Supplies a host-owned script engine factory when the construction adapter
     * has not already injected one.
     *
     * @param scriptEngineFactory host-owned script engine factory
     */
    public void setScriptEngineFactoryIfAbsent(ScriptEngineFactory scriptEngineFactory) {
        if (this.scriptEngineFactory == null) {
            this.scriptEngineFactory = java.util.Objects.requireNonNull(
                scriptEngineFactory, "Script engine factory cannot be null");
        }
    }

    /**
     * Supplies the runtime-created fallback without replacing a host-owned factory.
     *
     * @param scriptEngineFactory runtime-scoped default script engine factory
     */
    public void setRuntimeDefaultScriptEngineFactoryIfAbsent(ScriptEngineFactory scriptEngineFactory) {
        if (this.runtimeDefaultScriptEngineFactory == null) {
            this.runtimeDefaultScriptEngineFactory = java.util.Objects.requireNonNull(
                scriptEngineFactory, "Runtime default script engine factory cannot be null");
        }
    }

    /**
     * Metadata for ScriptPlugin.
     * 
     * <p>Standalone plugin - executes script code in various scripting languages (JavaScript, Groovy, BeanShell).</p>
     */
    public static class ScriptPluginMetadata implements VisualPluginMetadata {
        /**
                * Returns the catalog identifier for this processor.
                *
                * @return stable plugin id
                */
        @Override
        public String getId() {
            return "script";
        }

        /**
                * Returns the display name shown in tooling.
                *
                * @return human-readable plugin name
                */
        @Override
        public String getName() {
            return "Script";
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
            return "Executes script code in various scripting languages (JavaScript, Groovy, BeanShell). Enables complex data transformations, arithmetic operations, string manipulations, and custom logic that cannot be expressed in XML. Essential for advanced data processing scenarios.";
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
                * Returns the palette category from the {@link CorePlugin} annotation when present..
                *
                * @return category label
                */
        @Override
        public String getCategory() {
            CorePlugin annotation = ScriptPlugin.class.getAnnotation(CorePlugin.class);
            return annotation != null ? annotation.category() : "Processing";
        }

        /**
                * Returns search tags associated with this processor.
                *
                * @return tag array (never {@code null})
                */
        @Override
        public String[] getTags() {
            return new String[]{"core", "script", "javascript", "groovy", "beanshell", "processing"};
        }

        /**
                * Returns plugin dependency identifiers required before use.
                *
                * @return dependency ids (empty when none)
                */
        @Override
        public String[] getDependencies() {
            return new String[]{"ScriptEngineFactory"};
        }

        /**
                * Returns the fully qualified implementation class name.
                *
                * @return plugin class name
                */
        @Override
        public String getClassName() {
            return ScriptPlugin.class.getName();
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
            return "script";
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
    /**
     * Returns the configuration schema for this processor element.
     *
     * @return configuration schema
     */
        public PluginConfigurationSchema getConfigurationSchema() {
            return new ScriptPluginConfigurationSchema();
        }
        
        // VisualPluginMetadata implementation
        /**
                * Returns the Font Awesome icon class for visual tooling.
                *
                * @return icon css classes
                */
        @Override
        public String getIcon() {
            return "fas fa-code";
        }
        
        /**
                * Returns the accent color used when rendering this node.
                *
                * @return hex color value
                */
        @Override
        public String getColor() {
            return "#F59E0B"; // Amber for scripting
        }
        
        /**
                * Returns the palette group label for this processor.
                *
                * @return UI group name
                */
        @Override
        public String getGroup() {
            return "Functions & Scripting";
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
                * @return configured input ports (may be empty)
                */
        @Override
        public InputPort[] getInputPorts() {
            return new InputPort[]{
                new InputPort("code", "Script code to execute (from body content)", PortType.STRING, false),
                new InputPort("language", "Scripting language (javascript, groovy, beanshell) (from language attribute)", PortType.STRING, false)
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
                new OutputPort("output", "Script execution result", PortType.MIXED)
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
            return "Executes script code in various scripting languages (JavaScript, Groovy, BeanShell). Enables complex data transformations, arithmetic operations, string manipulations, and custom logic. Essential for advanced data processing scenarios.";
        }
        
        /**
                * Returns editor shortcuts associated with this processor.
                *
                * @return shortcut definitions (may be empty)
                */
        @Override
        public KeyboardShortcut[] getKeyboardShortcuts() {
            return new KeyboardShortcut[]{
                new KeyboardShortcut("Cmd+Shift+S", "Add Script", false)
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
                "Script Plugin",
                "Executes script code in various scripting languages (JavaScript, Groovy, BeanShell).",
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
                * Returns the visual-metadata child allow-list (not the XML body schema).
                *
                * @return allowed child plugin ids (empty array here)
                */
        @Override
        public String[] getAllowedChildPlugins() {
            return new String[0]; // Can contain any child plugins
        }
    }
    
    /**
     * Configuration schema for ScriptPlugin.
     */
    public static class ScriptPluginConfigurationSchema implements PluginConfigurationSchema {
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
                                        * Returns the XML attribute name.
                                        *
                                        * @return XML attribute name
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
                                        * Returns a description of this XML attribute's purpose.
                                        *
                                        * @return human-readable attribute description
                                        */
                    @Override
                    public String getDescription() {
                        return "Optional identifier for the script element";
                    }

                    /**
                                        * Returns enumerated allowed values when the attribute is restricted.
                                        *
                                        * @return allowed values or {@code null} when unrestricted
                                        */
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
                                        * Returns the XML attribute name.
                                        *
                                        * @return XML attribute name
                                        */
                    @Override
                    public String getName() {
                        return "language";
                    }

                    /**
                                        * Returns the attribute value type.
                                        *
                                        * @return attribute type
                                        */
                    @Override
                    public PluginConfigurationSchema.AttributeType getType() {
                        return PluginConfigurationSchema.AttributeType.ENUM;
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
                                        * Returns a description of this XML attribute's purpose.
                                        *
                                        * @return human-readable attribute description
                                        */
                    @Override
                    public String getDescription() {
                        return "Scripting language to use (beanshell, javascript, groovy)";
                    }

                    /**
                                        * Returns enumerated allowed values when the attribute is restricted.
                                        *
                                        * @return allowed values or {@code null} when unrestricted
                                        */
                    @Override
                    public String[] getAllowedValues() {
                        return new String[]{"beanshell", "javascript", "groovy"};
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
                                        * Returns the XML attribute name.
                                        *
                                        * @return XML attribute name
                                        */
                    @Override
                    public String getName() {
                        return "return";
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
                                        * Returns a description of this XML attribute's purpose.
                                        *
                                        * @return human-readable attribute description
                                        */
                    @Override
                    public String getDescription() {
                        return "Return expression for backward compatibility with ver.2b1";
                    }

                    /**
                                        * Returns enumerated allowed values when the attribute is restricted.
                                        *
                                        * @return allowed values or {@code null} when unrestricted
                                        */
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
                *
                * @return allowed sub-element names
                */
        @Override
        public String[] getAllowedSubElements() {
            return new String[0]; // Can contain any child plugins
        }

        /**
                * Returns optional XML attribute names.
                *
                * @return optional attribute names
                */
        @Override
        public String[] getOptionalAttributes() {
            return new String[]{"id", "language", "return"};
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
            // Additional validation can be added here if needed
        }
    }

    /**
     * Returns visual and catalog metadata for this processor.
     *
     * @return plugin metadata instance
     */
    @Override
    public PluginMetadata getMetadata() {
        return new ScriptPluginMetadata();
    }

    /**
     * Returns the configuration schema for this processor element.
     *
     * @return configuration schema
     */
    public PluginConfigurationSchema getConfigurationSchema() {
        return new ScriptPluginMetadata().getConfigurationSchema();
    }

    /**
     * Initializes runtime state from configuration.
     *
     * @param configuration parsed element configuration
     * @throws PluginException if initialization fails
     */
    @Override
    protected void doInitialize(PluginConfiguration configuration) throws PluginException {
        // Initialize plugin with configuration
    }

    /**
     * Validates configuration; rejects null configuration and invalid attribute values.
     *
     * @param configuration parsed element configuration
     * @throws PluginValidationException when configuration is invalid
     */
    @Override
    protected void doValidateConfiguration(PluginConfiguration configuration) throws PluginValidationException {
        if (configuration == null) {
            throw new PluginValidationException("Configuration cannot be null");
        }
        
        // Validate scripting language if provided
        String languageStr = configuration.getProperty("language");
        if (languageStr != null && !languageStr.trim().isEmpty()) {
            ScriptingLanguage language = ScriptingLanguage.recognize(languageStr);
            if (language == null) {
                throw new PluginValidationException("Unsupported scripting language: " + languageStr);
            }
        }
    }

    /**
     * Executes the processor against the current scope.
     *
     * @param context execution scope
     * @return processor result variable
     * @throws InterruptedException when execution is interrupted
     */
    @Override
    protected Variable doExecute(DynamicScopeContext context) throws InterruptedException {
        // Execute body content to get script source code
        Variable bodyContent = executeBody(context);
        String sourceCode = "";
        
        if (bodyContent != null && !(bodyContent instanceof EmptyVariable)) {
            sourceCode = bodyContent.toString();
            LOGGER.debug("ScriptPlugin: Retrieved script content ({} characters)", sourceCode.length());
        } else {
            LOGGER.debug("ScriptPlugin: No body content available");
            return EmptyVariable.INSTANCE;
        }

        // For backward compatibility with ver.2b1 only!
        final String returnExpression = super.getConfiguration().getProperty("return");
        if (returnExpression != null) {
            sourceCode += ("; " + BaseTemplater.evaluateToString(returnExpression, null, context));
        }

        final ScriptSource scriptSource = new ScriptSource(sourceCode,
                evaluateScriptingLanguage(context));
        
        // Preserve the established container/host precedence. Builder-supplied
        // factories use the same host-owned field; only the runtime-created
        // fallback may be overridden by an explicit execution-context factory.
        final ScriptEngineFactory contextFactory = context.getScriptEngineFactory();
        final ScriptEngineFactory resolvedFactory = scriptEngineFactory != null
            ? scriptEngineFactory
            : contextFactory != null ? contextFactory : runtimeDefaultScriptEngineFactory;
        if (resolvedFactory != null) {
            return CommonUtil.createVariable(resolvedFactory
                    .getEngine(scriptSource).evaluate(context, scriptSource));
        }

        LOGGER.warn("ScriptEngineFactory not available on plugin or execution context; using legacy templater fallback");
        return BaseTemplater.evaluateToVariable(sourceCode, evaluateScriptingLanguage(context), context);
    }

    private ScriptingLanguage evaluateScriptingLanguage(
            final DynamicScopeContext context) {
        String languageStr = super.getConfiguration().getProperty("language");
        if (languageStr != null) {
            languageStr = BaseTemplater.evaluateToString(languageStr, null, context);
        }
        ScriptingLanguage language = ScriptingLanguage.recognize(languageStr);
        return language != null ? language : context.getScriptingLanguage();
    }
}