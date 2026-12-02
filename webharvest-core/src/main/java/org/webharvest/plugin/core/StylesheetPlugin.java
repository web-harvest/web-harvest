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
import org.webharvest.runtime.variables.EmptyVariable;
import org.webharvest.runtime.variables.Variable;

/**
 * XSLT stylesheet definition - used within {@code <xslt>} to specify transformation.
 * 
 * <p>
 * The {@code <stylesheet>} processor defines the XSLT stylesheet content for XML transformations.
 * Must be used as a child element of {@code <xslt>}. Supports XSLT 1.0 and 2.0 transformations
 * with Saxon engine.
 * </p>
 * 
 * <h2>Usage Examples</h2>
 * 
 * <h3>Example 1: Basic XML transformation</h3>
 * <pre>{@code
 * &lt;?xml version="1.0" encoding="UTF-8"?&gt;
 * &lt;config xmlns="http://org.webharvest/schema/2.1/core"&gt;
 * &lt;xslt&gt;
 *   &lt;stylesheet&gt;
 *     &lt;![CDATA[
 *     &lt;xsl:stylesheet version="1.0" xmlns:xsl="http://www.w3.org/1999/XSL/Transform"&gt;
 *       &lt;xsl:template match="/"&gt;
 *         &lt;html&gt;
 *           &lt;head&gt;&lt;title&gt;Product Catalog&lt;/title&gt;&lt;/head&gt;
 *           &lt;body&gt;
 *             &lt;h1&gt;Products&lt;/h1&gt;
 *             &lt;xsl:for-each select="//product"&gt;
 *               &lt;div class="product"&gt;
 *                 &lt;h2&gt;&lt;xsl:value-of select="name"/&gt;&lt;/h2&gt;
 *                 &lt;p&gt;Price: $&lt;xsl:value-of select="price"/&gt;&lt;/p&gt;
 *               &lt;/div&gt;
 *             &lt;/xsl:for-each&gt;
 *           &lt;/body&gt;
 *         &lt;/html&gt;
 *       &lt;/xsl:template&gt;
 *     &lt;/xsl:stylesheet&gt;
 *     ]]&gt;
 *   &lt;/stylesheet&gt;
 *   &lt;xml&gt;${sourceXml}&lt;/xml&gt;
 * &lt;/xslt&gt;
 * &lt;/config&gt;
 * }</pre>
 * 
 * <h3>Example 2: Data transformation with filtering</h3>
 * <pre>{@code
 * &lt;?xml version="1.0" encoding="UTF-8"?&gt;
 * &lt;config xmlns="http://org.webharvest/schema/2.1/core"&gt;
 * &lt;xslt&gt;
 *   &lt;stylesheet&gt;
 *     &lt;![CDATA[
 *     &lt;xsl:stylesheet version="1.0" xmlns:xsl="http://www.w3.org/1999/XSL/Transform"&gt;
 *       &lt;xsl:template match="/"&gt;
 *         &lt;products&gt;
 *           &lt;xsl:for-each select="//product[price &gt; 100]"&gt;
 *             &lt;xsl:sort select="price" order="ascending"/&gt;
 *             &lt;product&gt;
 *               &lt;id&gt;&lt;xsl:value-of select="@id"/&gt;&lt;/id&gt;
 *               &lt;name&gt;&lt;xsl:value-of select="name"/&gt;&lt;/name&gt;
 *               &lt;price&gt;&lt;xsl:value-of select="price"/&gt;&lt;/price&gt;
 *               &lt;category&gt;&lt;xsl:value-of select="category"/&gt;&lt;/category&gt;
 *             &lt;/product&gt;
 *           &lt;/xsl:for-each&gt;
 *         &lt;/products&gt;
 *       &lt;/xsl:template&gt;
 *     &lt;/xsl:stylesheet&gt;
 *     ]]&gt;
 *   &lt;/stylesheet&gt;
 *   &lt;xml&gt;${productCatalog}&lt;/xml&gt;
 * &lt;/xslt&gt;
 * &lt;/config&gt;
 * }</pre>
 * 
 * <h3>Example 3: Complex transformation with parameters</h3>
 * <pre>{@code
 * &lt;?xml version="1.0" encoding="UTF-8"?&gt;
 * &lt;config xmlns="http://org.webharvest/schema/2.1/core"&gt;
 * &lt;def var="currency"&gt;USD&lt;/def&gt;
 * &lt;def var="discountRate"&gt;0.1&lt;/def&gt;
 * 
 * &lt;xslt&gt;
 *   &lt;stylesheet&gt;
 *     &lt;![CDATA[
 *     &lt;xsl:stylesheet version="1.0" xmlns:xsl="http://www.w3.org/1999/XSL/Transform"&gt;
 *       &lt;xsl:param name="currency"/&gt;
 *       &lt;xsl:param name="discountRate"/&gt;
 *       
 *       &lt;xsl:template match="/"&gt;
 *         &lt;catalog&gt;
 *           &lt;xsl:for-each select="//product"&gt;
 *             &lt;item&gt;
 *               &lt;name&gt;&lt;xsl:value-of select="name"/&gt;&lt;/name&gt;
 *               &lt;originalPrice&gt;&lt;xsl:value-of select="price"/&gt;&lt;/originalPrice&gt;
 *               &lt;discountedPrice&gt;
 *                 &lt;xsl:value-of select="price * (1 - $discountRate)"/&gt;
 *               &lt;/discountedPrice&gt;
 *               &lt;currency&gt;&lt;xsl:value-of select="$currency"/&gt;&lt;/currency&gt;
 *             &lt;/item&gt;
 *           &lt;/xsl:for-each&gt;
 *         &lt;/catalog&gt;
 *       &lt;/xsl:template&gt;
 *     &lt;/xsl:stylesheet&gt;
 *     ]]&gt;
 *   &lt;/stylesheet&gt;
 *   &lt;param name="currency"&gt;${currency}&lt;/param&gt;
 *   &lt;param name="discountRate"&gt;${discountRate}&lt;/param&gt;
 *   &lt;xml&gt;${sourceData}&lt;/xml&gt;
 * &lt;/xslt&gt;
 * &lt;/config&gt;
 * }</pre>
 * 
 * <h3>Example 4: HTML to structured data</h3>
 * <pre>{@code
 * &lt;?xml version="1.0" encoding="UTF-8"?&gt;
 * &lt;config xmlns="http://org.webharvest/schema/2.1/core"&gt;
 * &lt;xslt&gt;
 *   &lt;stylesheet&gt;
 *     &lt;![CDATA[
 *     &lt;xsl:stylesheet version="1.0" xmlns:xsl="http://www.w3.org/1999/XSL/Transform"&gt;
 *       &lt;xsl:template match="/"&gt;
 *         &lt;structuredData&gt;
 *           &lt;xsl:for-each select="//div[@class='product']"&gt;
 *             &lt;product&gt;
 *               &lt;title&gt;&lt;xsl:value-of select="h2/text()"/&gt;&lt;/title&gt;
 *               &lt;price&gt;&lt;xsl:value-of select="span[@class='price']/text()"/&gt;&lt;/price&gt;
 *               &lt;description&gt;&lt;xsl:value-of select="p[@class='description']/text()"/&gt;&lt;/description&gt;
 *               &lt;image&gt;&lt;xsl:value-of select="img/@src"/&gt;&lt;/image&gt;
 *             &lt;/product&gt;
 *           &lt;/xsl:for-each&gt;
 *         &lt;/structuredData&gt;
 *       &lt;/xsl:template&gt;
 *     &lt;/xsl:stylesheet&gt;
 *     ]]&gt;
 *   &lt;/stylesheet&gt;
 *   &lt;xml&gt;
 *     &lt;html-to-xml&gt;
 *       &lt;http url="https://shop.example.com/products"/&gt;
 *     &lt;/html-to-xml&gt;
 *   &lt;/xml&gt;
 * &lt;/xslt&gt;
 * &lt;/config&gt;
 * }</pre>
 * 
 * <h3>Parameters</h3>
 * <ul>
 *   <li><strong>Content (body)</strong>: XSLT stylesheet content</li>
 * </ul>
 * 
 * <h3>XSLT Features</h3>
 * <ul>
 *   <li><strong>Templates:</strong> xsl:template for pattern matching</li>
 *   <li><strong>Loops:</strong> xsl:for-each for iteration</li>
 *   <li><strong>Conditionals:</strong> xsl:if and xsl:choose for branching</li>
 *   <li><strong>Sorting:</strong> xsl:sort for ordering results</li>
 *   <li><strong>Parameters:</strong> xsl:param for external values</li>
 * </ul>
 * 
 * <h3>Important Notes</h3>
 * <ul>
 *   <li><strong>Parent Element</strong>: Must be used as child of {@code <xslt>} element</li>
 *   <li><strong>XSLT Syntax</strong>: Uses XSLT 1.0/2.0 syntax with Saxon engine</li>
 *   <li><strong>CDATA Usage</strong>: Use CDATA for stylesheets with special XML characters</li>
 *   <li><strong>Namespace Support</strong>: Supports XML namespaces in transformations</li>
 *   <li><strong>Parameter Binding</strong>: Use {@code <param>} to pass external parameters</li>
 * </ul>
 * 
 * <h3>Related Processors</h3>
 * <ul>
 *   <li>{@code <xslt>} - Main XSLT processor (parent element)</li>
 *   <li>{@code <param>} - XSLT parameter binding</li>
 *   <li>{@code <xml>} - Source XML for transformation</li>
 *   <li>{@code <html-to-xml>} - Convert HTML to XML for transformation</li>
 * </ul>
 * 
 * @author WebHarvest Team
 * @version 2.2.0
 * @since 1.0
 * @see XsltPlugin
 */
@CorePlugin(
    elementName = "stylesheet",
    description = "Stylesheet plugin that provides stylesheet functionality",
    version = "2.1.0"
)
public class StylesheetPlugin extends AbstractPlugin {

    /**
     * Metadata for StylesheetPlugin.
     * 
     * <p>Detail plugin - requires xslt as parent. Defines the XSLT stylesheet content for XML transformations. Supports XSLT 1.0 and 2.0 transformations with Saxon engine.</p>
     */
    public static class StylesheetPluginMetadata implements VisualPluginMetadata {
        /**
         * Returns the catalog identifier for this processor.
         *
         * @return stable plugin id
         */
        @Override
        public String getId() { return "stylesheet"; }
        /**
         * Returns the display name shown in tooling.
         *
         * @return human-readable plugin name
         */
        @Override
        public String getName() { return "XSLT Stylesheet"; }
        /**
         * Returns the metadata schema version string.
         *
         * @return metadata version
         */
        @Override
        public String getVersion() { return "2.3.0"; }
        /**
         * Returns a summary of what this processor does at runtime.
         *
         * @return plugin description for catalogs
         */
        @Override
        public String getDescription() {
            return "Defines the XSLT stylesheet content for XML transformations. Must be used within xslt element. Supports XSLT 1.0 and 2.0 transformations with Saxon engine. Includes templates (xsl:template), loops (xsl:for-each), conditionals (xsl:if, xsl:choose), sorting (xsl:sort), and parameters (xsl:param). Use CDATA for stylesheets with special XML characters.";
        }
        /**
         * Returns the documented author of this processor.
         *
         * @return author name
         */
        @Override
        public String getAuthor() { return "Web-Harvest Team"; }
        /**
         * Returns the palette category from the {@link CorePlugin} annotation when present.
         *
         * @return category label
         */
        @Override
        public String getCategory() {
            CorePlugin annotation = StylesheetPlugin.class.getAnnotation(CorePlugin.class);
            return annotation != null ? annotation.category() : "Processing";
        }
        /**
         * Returns search tags associated with this processor.
         *
         * @return tag array (never {@code null})
         */
        @Override
        public String[] getTags() {
            return new String[]{"core", "stylesheet", "xslt", "xml", "transformation", "processing"};
        }
        /**
         * Returns plugin dependency identifiers required before use.
         *
         * @return dependency ids (empty when none)
         */
        @Override
        public String[] getDependencies() { return new String[]{"TransformerFactory"}; }
        /**
         * Returns the fully qualified implementation class name.
         *
         * @return plugin class name
         */
        @Override
        public String getClassName() { return StylesheetPlugin.class.getName(); }
        /**
         * Reports whether this processor belongs to the core schema.
         *
         * @return {@code true} for core plugins
         */
        @Override
        public boolean isCorePlugin() { return true; }
        /**
         * Returns the local XML element name for this processor.
         *
         * @return element name
         */
        @Override
        public String getElementName() { return "stylesheet"; }
        /**
         * Returns the XML namespace URI for this core element.
         *
         * @return core schema namespace
         */
        @Override
        public String getNamespace() { return "http://org.webharvest/schema/2.1/core"; }
        /**
         * Returns the configuration schema for this processor element.
         *
         * @return attribute and body schema
         */
        @Override
        public PluginConfigurationSchema getConfigurationSchema() {
            return new StylesheetPluginConfigurationSchema();
        }
        /**
         * Returns the Font Awesome icon class for visual tooling.
         *
         * @return icon css classes
         */
        @Override
        public String getIcon() { return "fas fa-file-code"; }
        /**
         * Returns the accent color used when rendering this node.
         *
         * @return hex color value
         */
        @Override
        public String getColor() { return "#8B5CF6"; }
        /**
         * Returns the palette group label for this processor.
         *
         * @return UI group name
         */
        @Override
        public String getGroup() { return "Processing"; }
        /**
         * Returns the default diagram width for this processor.
         *
         * @return width in pixels
         */
        @Override
        public int getDefaultWidth() { return 220; }
        /**
         * Returns the default diagram height for this processor.
         *
         * @return height in pixels
         */
        @Override
        public int getDefaultHeight() { return 140; }
        /**
         * Describes optional input ports for visual metadata consumers.
         *
         * @return configured input ports (may be empty)
         */
        @Override
        public InputPort[] getInputPorts() {
            return new InputPort[]{
                new InputPort("stylesheet", "XSLT stylesheet content (from body content)", PortType.XML, true)
            };
        }
        /**
         * Describes output ports exposed by this processor in tooling.
         *
         * @return configured output ports
         */
        @Override
        public OutputPort[] getOutputPorts() { return new OutputPort[0]; }
        /**
         * Returns the primary port type for this processor node.
         *
         * @return port type constant
         */
        @Override
        public PortType getPortType() { return PortType.XML; }
        /**
         * Returns hover text for design surfaces.
         *
         * @return tooltip summary
         */
        @Override
        public String getTooltip() {
            return "Defines the XSLT stylesheet content for XML transformations. Supports XSLT 1.0 and 2.0 transformations.";
        }
        /**
         * Returns editor shortcuts associated with this processor.
         *
         * @return shortcut definitions (may be empty)
         */
        @Override
        public KeyboardShortcut[] getKeyboardShortcuts() { return new KeyboardShortcut[0]; }
        /**
         * Returns accessibility hints for assistive tooling.
         *
         * @return accessibility metadata
         */
        @Override
        public AccessibilityMetadata getAccessibility() {
            return new AccessibilityMetadata(
                "XSLT Stylesheet Plugin",
                "Defines the XSLT stylesheet content for XML transformations. Supports XSLT 1.0 and 2.0 transformations.",
                new String[]{"Tab", "Enter"}
            );
        }
        /**
         * Returns external service links for integration metadata.
         *
         * @return linked service entries (empty when none)
         */
        @Override
        public LinkedServiceMetadata[] getLinkedServices() { return new LinkedServiceMetadata[0]; }
        /**
         * Returns parent element requirements for detail plugins.
         *
         * @return parent relationship, or {@code null} when standalone
         */
        @Override
        public ParentChildRelationship getParentRelationship() {
            return new ParentChildRelationship("xslt", true, "XSLT Transformation");
        }
        /**
         * Returns the visual-metadata child allow-list (not the XML body schema).
         * This implementation returns an empty array; nested body processors are
         * governed by {@link PluginConfigurationSchema#getAllowedSubElements()}.
         *
         * @return allowed child plugin ids (empty array here)
         */
        @Override
        public String[] getAllowedChildPlugins() { return new String[0]; }
    }
    
    /**
     * Configuration schema for StylesheetPlugin.
     */
    public static class StylesheetPluginConfigurationSchema implements PluginConfigurationSchema {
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
                    public String getName() { return "id"; }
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
                    public boolean isRequired() { return false; }
        /**
         * Returns the default attribute value when omitted.
         *
         * @return default value or {@code null} when none
         */
                    @Override
                    public String getDefaultValue() { return null; }
        /**
         * Returns human-readable documentation for this attribute.
         *
         * @return attribute description
         */
                    @Override
                    public String getDescription() {
                        return "Optional identifier for the stylesheet element";
                    }
        /**
         * Returns enumerated allowed values when the attribute is restricted.
         *
         * @return allowed values or {@code null} when unrestricted
         */
                    @Override
                    public String[] getAllowedValues() { return null; }
        /**
         * Returns the minimum numeric constraint, if applicable.
         *
         * @return min value or {@code null} when not constrained
         */
                    @Override
                    public Number getMinValue() { return null; }
        /**
         * Returns the maximum numeric constraint, if applicable.
         *
         * @return max value or {@code null} when not constrained
         */
                    @Override
                    public Number getMaxValue() { return null; }
        /**
         * Returns a validation pattern for string attributes, if any.
         *
         * @return pattern or {@code null} when not used
         */
                    @Override
                    public String getPattern() { return null; }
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
                if (attr.getName().equals(name)) return attr;
            }
            return null;
        }
        /**
         * Returns the metadata schema version string.
         *
         * @return metadata version
         */
        @Override
        public String getVersion() { return "2.3.0"; }
        /**
         * Reports whether this element may contain nested body processors or text.
         *
         * @return {@code true} when a body is allowed
         */
        @Override
        public boolean allowsBody() { return true; }
        /**
         * Returns required nested element names, if any.
         *
         * @return required sub-element names (may be empty)
         */
        @Override
        public String[] getRequiredSubElements() { return new String[0]; }
        /**
         * Returns allowed nested element names from the configuration schema.
         * An empty array means any core child processor may appear in the XML body.
         *
         * @return allowed sub-element names
         */
        @Override
        public String[] getAllowedSubElements() { return new String[0]; }
        /**
         * Returns optional XML attribute names.
         *
         * @return optional attribute names
         */
        @Override
        public String[] getOptionalAttributes() { return new String[]{"id"}; }
        /**
         * Returns required XML attribute names.
         *
         * @return required attribute names
         */
        @Override
        public String[] getRequiredAttributes() { return new String[0]; }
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
        return new StylesheetPluginMetadata();
    }

    /**
     * Returns the configuration schema for this processor.
     *
     * @return schema from plugin metadata
     */
    public PluginConfigurationSchema getConfigurationSchema() {
        return new StylesheetPluginMetadata().getConfigurationSchema();
    }

    /**
     * Accepts configuration; no plugin-specific initialization state is required.
     *
     * @param configuration parsed element configuration
     * @throws PluginException if initialization fails
     */
    @Override
    protected void doInitialize(PluginConfiguration configuration) throws PluginException {
        // Validate configuration first
        doValidateConfiguration(configuration);
        // Initialize plugin with configuration
    }

    /**
     * Validates configuration using the schema and plugin rules.
     *
     * @param configuration configuration to validate
     * @throws PluginValidationException when configuration is invalid
     */
    @Override
    protected void doValidateConfiguration(PluginConfiguration configuration) throws PluginValidationException {
        if (configuration == null) {
            throw new PluginValidationException("Configuration cannot be null");
        }
        // Validate using schema
        getConfigurationSchema().validate(configuration);
    }

    /**
     * Placeholder child of {@link XsltPlugin}; execution returns empty because
     * {@link XsltPlugin} reads stylesheet text from configuration.
     *
     * @param context active execution scope
     * @return {@link EmptyVariable#INSTANCE}
     * @throws InterruptedException when a nested processor is interrupted
     */
    @Override
    protected Variable doExecute(DynamicScopeContext context) throws InterruptedException {
        // Do nothing - this is a placeholder plugin
        return EmptyVariable.INSTANCE;
    }
}

















