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

import com.google.common.eventbus.EventBus;
import com.google.inject.Inject;
import org.webharvest.events.ScraperExecutionExitEvent;
import org.webharvest.exception.ScraperExecutionExitException;
import org.webharvest.ioc.ExecutionScopeContext;
import org.webharvest.ioc.ExecutionScopeContext;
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
import org.webharvest.runtime.templaters.BaseTemplater;
import org.webharvest.runtime.variables.EmptyVariable;
import org.webharvest.runtime.variables.Variable;
import org.webharvest.utils.CommonUtil;

/**
 * Exit/termination processor - stops scraper execution conditionally or unconditionally.
 * 
 * <p>
 * The {@code <exit>} processor immediately terminates scraper execution, optionally
 * with a custom message. It's useful for early termination on errors, completion conditions,
 * or when specific data is found.
 * </p>
 * 
 * <h2>Usage Examples</h2>
 * 
 * <h3>Example 1: Exit on error</h3>
 * <pre>{@code
 * <?xml version="1.0" encoding="UTF-8"?>
 * <config xmlns="http://org.webharvest/schema/2.1/core">
 * <def var="response">
 *   <http url="https://api.example.com/data"/>
 * </def>
 * 
 * <if condition="${empty(response)}">
 *   <exit message="API returned empty response - terminating"/>
 * </if>
 * </config>
 * }</pre>
 * 
 * <h3>Example 2: Exit when target found</h3>
 * <pre>{@code
 * <?xml version="1.0" encoding="UTF-8"?>
 * <config xmlns="http://org.webharvest/schema/2.1/core">
 * <loop item="item" maxloops="1000">
 *   <xpath expression="//item">...</xpath>
 *   
 *   <if condition="${item == 'TARGET'}">
 *     <file path="found.txt" action="write">Found target: ${item}</file>
 *     <exit message="Target item found, stopping search"/>
 *   </if>
 * </loop>
 * </config>
 * }</pre>
 * 
 * <h3>Example 3: Conditional exit based on quota</h3>
 * <pre>{@code
 * <?xml version="1.0" encoding="UTF-8"?>
 * <config xmlns="http://org.webharvest/schema/2.1/core">
 * <def var="requestCount" value="0"/>
 * 
 * <while condition="${hasMore}">
 *   <http url="https://api.example.com/data"/>
 *   
 *   <def var="requestCount">
 *     <script>parseInt(context.getVar("requestCount")) + 1</script>
 *   </def>
 *   
 *   <if condition="${requestCount >= 100}">
 *     <exit message="Request quota reached (100 requests)"/>
 *   </if>
 * </while>
 * </config>
 * }</pre>
 * 
 * <h3>Parameters</h3>
 * <ul>
 *   <li><strong>message:</strong> Optional exit message (logged and included in event)</li>
 *   <li><strong>condition:</strong> Optional boolean condition (exits only if true)</li>
 * </ul>
 * 
 * <h3>Important Notes</h3>
 * <ul>
 *   <li><strong>Immediate termination:</strong> Stops execution immediately (no cleanup)</li>
 *   <li><strong>Exit event:</strong> Fires ScraperExecutionExitEvent via EventBus</li>
 *   <li><strong>No return value:</strong> Execution never continues past exit</li>
 *   <li><strong>Use with care:</strong> May leave resources open (files, connections)</li>
 * </ul>
 * 
 * <h3>Related Processors</h3>
 * <ul>
 *   <li>{@code <if>} - Conditional exit logic</li>
 *   <li>{@code <return>} - Exit from function (not entire scraper)</li>
 *   <li>{@code <try>} - Exception handling instead of exit</li>
 * </ul>
 * 
 * @author WebHarvest Team
 * @version 2.2.0
 * @since 1.0
 */
@CorePlugin(
    elementName = "exit",
    description = "Exit plugin that provides conditional exit functionality",
    version = "2.1.0",
    category = "Utilities"
)
public class ExitPlugin extends AbstractPlugin {

    @Inject
    private EventBus eventBus;

    @Inject
    private ExecutionScopeContext executionScopeContext;

    @Inject
    private ExecutionScopeContext executionScope;

    /**
     * Metadata for ExitPlugin.
     * 
     * <p>Standalone plugin - terminates scraper execution immediately, optionally with condition and message.</p>
     */
    public static class ExitPluginMetadata implements VisualPluginMetadata {
        @Override
        public String getId() {
            return "exit";
        }

        @Override
        public String getName() {
            return "Exit";
        }

        @Override
        public String getVersion() {
            return "2.3.0";
        }

        @Override
        public String getDescription() {
            return "Immediately terminates scraper execution, optionally with a custom message. Supports conditional exit based on boolean expression. Useful for early termination on errors, completion conditions, or when specific data is found.";
        }

        @Override
        public String getAuthor() {
            return "Web-Harvest Team";
        }

        @Override
        public String getCategory() {
            CorePlugin annotation = ExitPlugin.class.getAnnotation(CorePlugin.class);
            return annotation != null ? annotation.category() : "Utilities";
        }

        @Override
        public String[] getTags() {
            return new String[]{"core", "exit", "condition", "control-flow", "termination", "utility"};
        }

        @Override
        public String[] getDependencies() {
            return new String[0];
        }

        @Override
        public String getClassName() {
            return ExitPlugin.class.getName();
        }

        @Override
        public boolean isCorePlugin() {
            return true;
        }

        @Override
        public String getElementName() {
            return "exit";
        }

        @Override
        public String getNamespace() {
            return "http://org.webharvest/schema/2.1/core";
        }

        @Override
        public PluginConfigurationSchema getConfigurationSchema() {
            return new ExitPluginConfigurationSchema();
        }
        
        // VisualPluginMetadata implementation
        @Override
        public String getIcon() {
            return "fas fa-stop-circle";
        }
        
        @Override
        public String getColor() {
            return "#EF4444"; // Red for termination/exit
        }
        
        @Override
        public String getGroup() {
            return "Utility";
        }
        
        @Override
        public int getDefaultWidth() {
            return 180;
        }
        
        @Override
        public int getDefaultHeight() {
            return 100;
        }
        
        @Override
        public InputPort[] getInputPorts() {
            return new InputPort[]{
                new InputPort("condition", "Boolean condition to evaluate (from condition attribute, default: true)", PortType.STRING, false),
                new InputPort("message", "Exit message (from message attribute)", PortType.STRING, false)
            };
        }
        
        @Override
        public OutputPort[] getOutputPorts() {
            return new OutputPort[0]; // No output - terminates execution
        }
        
        @Override
        public PortType getPortType() {
            return PortType.STRING;
        }
        
        @Override
        public String getTooltip() {
            return "Immediately terminates scraper execution, optionally with a custom message. Supports conditional exit based on boolean expression. Useful for early termination on errors or completion conditions.";
        }
        
        @Override
        public KeyboardShortcut[] getKeyboardShortcuts() {
            return new KeyboardShortcut[0]; // Rarely used directly
        }
        
        @Override
        public AccessibilityMetadata getAccessibility() {
            return new AccessibilityMetadata(
                "Exit Plugin",
                "Immediately terminates scraper execution, optionally with a custom message. Supports conditional exit based on boolean expression.",
                new String[]{"Tab", "Enter"}
            );
        }
        
        @Override
        public LinkedServiceMetadata[] getLinkedServices() {
            return new LinkedServiceMetadata[0];
        }
        
        @Override
        public ParentChildRelationship getParentRelationship() {
            return null; // Standalone plugin
        }
        
        @Override
        public String[] getAllowedChildPlugins() {
            return new String[0]; // No children
        }
    }
    
    /**
     * Configuration schema for ExitPlugin.
     */
    public static class ExitPluginConfigurationSchema implements PluginConfigurationSchema {
        @Override
        public PluginConfigurationSchema.AttributeDefinition[] getAttributeDefinitions() {
            return new PluginConfigurationSchema.AttributeDefinition[]{
                new PluginConfigurationSchema.AttributeDefinition() {
                    @Override
                    public String getName() {
                        return "id";
                    }

                    @Override
                    public PluginConfigurationSchema.AttributeType getType() {
                        return PluginConfigurationSchema.AttributeType.STRING;
                    }

                    @Override
                    public boolean isRequired() {
                        return false;
                    }

                    @Override
                    public String getDefaultValue() {
                        return null;
                    }

                    @Override
                    public String getDescription() {
                        return "Optional identifier for the exit element";
                    }

                    @Override
                    public String[] getAllowedValues() {
                        return null;
                    }

                    @Override
                    public Number getMinValue() {
                        return null;
                    }

                    @Override
                    public Number getMaxValue() {
                        return null;
                    }

                    @Override
                    public String getPattern() {
                        return null;
                    }
                },
                new PluginConfigurationSchema.AttributeDefinition() {
                    @Override
                    public String getName() {
                        return "condition";
                    }

                    @Override
                    public PluginConfigurationSchema.AttributeType getType() {
                        return PluginConfigurationSchema.AttributeType.STRING;
                    }

                    @Override
                    public boolean isRequired() {
                        return false;
                    }

                    @Override
                    public String getDefaultValue() {
                        return "true";
                    }

                    @Override
                    public String getDescription() {
                        return "Condition to evaluate for exit. If true, exit will be triggered";
                    }

                    @Override
                    public String[] getAllowedValues() {
                        return null;
                    }

                    @Override
                    public Number getMinValue() {
                        return null;
                    }

                    @Override
                    public Number getMaxValue() {
                        return null;
                    }

                    @Override
                    public String getPattern() {
                        return null;
                    }
                },
                new PluginConfigurationSchema.AttributeDefinition() {
                    @Override
                    public String getName() {
                        return "message";
                    }

                    @Override
                    public PluginConfigurationSchema.AttributeType getType() {
                        return PluginConfigurationSchema.AttributeType.STRING;
                    }

                    @Override
                    public boolean isRequired() {
                        return false;
                    }

                    @Override
                    public String getDefaultValue() {
                        return "";
                    }

                    @Override
                    public String getDescription() {
                        return "Optional message to include in the exit event";
                    }

                    @Override
                    public String[] getAllowedValues() {
                        return null;
                    }

                    @Override
                    public Number getMinValue() {
                        return null;
                    }

                    @Override
                    public Number getMaxValue() {
                        return null;
                    }

                    @Override
                    public String getPattern() {
                        return null;
                    }
                }
            };
        }
        
        @Override
        public PluginConfigurationSchema.AttributeDefinition getAttribute(String name) {
            for (PluginConfigurationSchema.AttributeDefinition attr : getAttributeDefinitions()) {
                if (attr.getName().equals(name)) {
                    return attr;
                }
            }
            return null;
        }

        @Override
        public String getVersion() {
            return "2.3.0";
        }

        @Override
        public boolean allowsBody() {
            return false;
        }

        @Override
        public String[] getRequiredSubElements() {
            return new String[0];
        }

        @Override
        public String[] getAllowedSubElements() {
            return new String[0];
        }

        @Override
        public String[] getOptionalAttributes() {
            return new String[]{"id", "condition", "message"};
        }

        @Override
        public String[] getRequiredAttributes() {
            return new String[0];
        }

        @Override
        public void validate(PluginConfiguration configuration) throws PluginValidationException {
            if (configuration == null) {
                throw new PluginValidationException("Configuration cannot be null");
            }
        }
    }

    @Override
    public PluginMetadata getMetadata() {
        return new ExitPluginMetadata();
    }

    public PluginConfigurationSchema getConfigurationSchema() {
        return new ExitPluginMetadata().getConfigurationSchema();
    }

    @Override
    protected void doInitialize(PluginConfiguration configuration) throws PluginException {
        // Initialize plugin with configuration
    }

    @Override
    protected void doValidateConfiguration(PluginConfiguration configuration) throws PluginValidationException {
        if (configuration == null) {
            throw new PluginValidationException("Configuration cannot be null");
        }
        // Additional validation can be added here if needed
    }

    @Override
    protected Variable doExecute(DynamicScopeContext context) throws InterruptedException {
        String condition = super.getConfiguration().getProperty("condition");
        if (condition == null || "".equals(condition)) {
            condition = "true";
        }

        // Evaluate condition using templater
        String evaluatedCondition = BaseTemplater.evaluateToString(condition, null, context);
        
        if (CommonUtil.isBooleanTrue(evaluatedCondition)) {
            String message = super.getConfiguration().getProperty("message");
            if (message == null) {
                message = "";
            }
            
            // Evaluate message using templater
            String evaluatedMessage = BaseTemplater.evaluateToString(message, null, context);
            if (evaluatedMessage == null) {
                evaluatedMessage = "";
            }
            
            // Post exit event
            // Address the event to the exact execution that owns this scoped plugin.
            // Legacy manually-created plugin instances may not have an execution scope.
            if (executionScope == null) {
                eventBus.post(new ScraperExecutionExitEvent(executionScopeContext.getHarvester(), evaluatedMessage));
            } else {
                eventBus.post(new ScraperExecutionExitEvent(
                    executionScope.getHarvester(), evaluatedMessage));
            }
            throw new ScraperExecutionExitException(evaluatedMessage);
        }

        return EmptyVariable.INSTANCE;
    }
}
