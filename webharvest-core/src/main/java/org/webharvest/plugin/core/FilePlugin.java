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

import com.google.inject.Inject;
import org.webharvest.exception.FileException;
import org.webharvest.exception.ScraperExecutionExitException;
import org.webharvest.ioc.WorkingDir;
import org.webharvest.plugin.AbstractPlugin;
// REMOVED in v2.2.x - BodyContentProvider no longer exists
// import org.webharvest.plugin.BodyContentProvider;
import org.webharvest.plugin.ExternalEffectDisposition;
import org.webharvest.plugin.ExternalEffectDispositionAware;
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
import org.webharvest.runtime.variables.ListVariable;
import org.webharvest.runtime.variables.NodeVariable;
import org.webharvest.runtime.variables.Types;
import org.webharvest.runtime.variables.Variable;

import java.util.ArrayList;
import java.util.List;
import org.webharvest.utils.CommonUtil;
import org.webharvest.utils.FileListIterator;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.io.FilenameFilter;
import java.io.IOException;
import java.io.OutputStream;
import java.io.InputStream;
import java.io.ByteArrayOutputStream;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.PosixFilePermission;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

/**
 * File I/O processor - read, write, append, and list files on the filesystem.
 * 
 * <p>
 * The {@code <file>} processor provides complete file system operations for both
 * text files and writing binary content. It supports reading text files, writing output, appending data,
 * and listing directory contents with filtering. Text files can be read; binary support currently covers writes, not reads.
 * </p>
 * 
 * <h2>Supported Operations</h2>
 * <ul>
 *   <li><strong>read:</strong> Read file content (text or binary)</li>
 *   <li><strong>write:</strong> Write content to file (missing parent directories are created when possible)</li>
 *   <li><strong>append:</strong> Append content to existing file</li>
 *   <li><strong>list:</strong> List directory contents with optional filtering</li>
 * </ul>
 * 
 * <h3>Binary Write Support (Bug #41 - Fixed in v2.2.0)</h3>
 * <p>
 * <strong>Issue:</strong> Binary files (images, PDFs, ZIPs, RAR) were corrupted when
 * saved because content was converted to String and back to bytes, causing encoding issues.
 * </p>
 * <p>
 * <strong>Fix:</strong> FilePlugin now uses {@link NodeVariable#toBinary()} method which
 * preserves original {@code byte[]} data without String conversion. This prevents
 * corruption of binary content downloaded via {@code <http>}.
 * </p>
 * <strong>Example - Download binary file:</strong>
 * <pre>{@code
 * &lt;?xml version="1.0" encoding="UTF-8"?&gt;
 * &lt;config xmlns="http://org.webharvest/schema/2.1/core"&gt;
 * &lt;!-- Download image --&gt;
 * &lt;def var="imageData"&gt;
 *   &lt;http url="https://example.com/image.jpg"/&gt;
 * &lt;/def&gt;
 * 
 * &lt;!-- Save as binary (no corruption!) --&gt;
 * &lt;file path="downloaded.jpg" action="write" type="binary"&gt;
 *   &lt;get-var var="imageData"/&gt;
 * &lt;/file&gt;
 * &lt;/config&gt;
 * }</pre>
 * 
 * <h3>Usage Examples</h3>
 * 
 * <h3>Example 1: Read text file</h3>
 * <pre>{@code
 * &lt;?xml version="1.0" encoding="UTF-8"?&gt;
 * &lt;config xmlns="http://org.webharvest/schema/2.1/core"&gt;
 * &lt;def var="config"&gt;
 *   &lt;file path="config.txt" action="read"/&gt;
 * &lt;/def&gt;
 * 
 * &lt;!-- File content is now in ${config} variable --&gt;
 * &lt;/config&gt;
 * }</pre>
 * 
 * <h3>Example 2: Write text file</h3>
 * <pre>{@code
 * &lt;?xml version="1.0" encoding="UTF-8"?&gt;
 * &lt;config xmlns="http://org.webharvest/schema/2.1/core"&gt;
 * &lt;file path="output.txt" action="write"&gt;
 *   This is the file content
 *   with multiple lines
 * &lt;/file&gt;
 * &lt;/config&gt;
 * }</pre>
 * 
 * <h3>Example 3: Write HTML from HTTP response</h3>
 * <pre>{@code
 * &lt;?xml version="1.0" encoding="UTF-8"?&gt;
 * &lt;config xmlns="http://org.webharvest/schema/2.1/core"&gt;
 * &lt;def var="htmlPage"&gt;
 *   &lt;http url="https://example.com"/&gt;
 * &lt;/def&gt;
 * 
 * &lt;file path="page.html" action="write" charset="UTF-8"&gt;
 *   ${htmlPage}
 * &lt;/file&gt;
 * &lt;/config&gt;
 * }</pre>
 * 
 * <h3>Example 4: Save JSON API response</h3>
 * <pre>{@code
 * &lt;?xml version="1.0" encoding="UTF-8"?&gt;
 * &lt;config xmlns="http://org.webharvest/schema/2.1/core"&gt;
 * &lt;file path="data/products.json" action="write"&gt;
 *   &lt;http url="https://api.example.com/products"&gt;
 *     &lt;http-header name="Accept"&gt;application/json&lt;/http-header&gt;
 *   &lt;/http&gt;
 * &lt;/file&gt;
 * &lt;/config&gt;
 * }</pre>
 * 
 * <h3>Example 5: Download binary file (image, PDF, ZIP)</h3>
 * <pre>{@code
 * &lt;?xml version="1.0" encoding="UTF-8"?&gt;
 * &lt;config xmlns="http://org.webharvest/schema/2.1/core"&gt;
 * &lt;file path="downloads/document.pdf" action="write" type="binary"&gt;
 *   &lt;http url="https://example.com/report.pdf"/&gt;
 * &lt;/file&gt;
 * 
 * &lt;!-- Works with images, ZIPs, executables, etc. --&gt;
 * &lt;file path="archive.zip" action="write" type="binary"&gt;
 *   &lt;http url="https://example.com/data.zip"/&gt;
 * &lt;/file&gt;
 * &lt;/config&gt;
 * }</pre>
 * 
 * <h3>Example 6: Append to log file</h3>
 * <pre>{@code
 * &lt;?xml version="1.0" encoding="UTF-8"?&gt;
 * &lt;config xmlns="http://org.webharvest/schema/2.1/core"&gt;
 * &lt;def var="urls"&gt;http://example.com/page1,http://example.com/page2&lt;/def&gt;
 * &lt;loop item="url" items="${urls}" delimiter="," index="i"&gt;
 *   
 *   &lt;def var="page"&gt;
 *     &lt;http url="${url}"/&gt;
 *   &lt;/def&gt;
 *   
 *   &lt;!-- Append each result to log --&gt;
 *   &lt;file path="scraping.log" action="append"&gt;
 *     Processed ${url} at ${_date}
 *   &lt;/file&gt;
 * &lt;/loop&gt;
 * &lt;/config&gt;
 * }</pre>
 * 
 * <h3>Example 7: List directory files</h3>
 * <pre>{@code
 * &lt;?xml version="1.0" encoding="UTF-8"?&gt;
 * &lt;config xmlns="http://org.webharvest/schema/2.1/core"&gt;
 * &lt;!-- List all files in directory --&gt;
 * &lt;def var="fileList"&gt;
 *   &lt;file path="downloads/" action="list"/&gt;
 * &lt;/def&gt;
 * 
 * &lt;!-- Process each file --&gt;
 * &lt;loop item="filename" items="${fileList}"&gt;
 *   &lt;file path="downloads/${filename}" action="read"/&gt;
 * &lt;/loop&gt;
 * &lt;/config&gt;
 * }</pre>
 * 
 * <h3>Example 8: List with filter (wildcard pattern)</h3>
 * <pre>{@code
 * &lt;?xml version="1.0" encoding="UTF-8"?&gt;
 * &lt;config xmlns="http://org.webharvest/schema/2.1/core"&gt;
 * &lt;!-- List only .xml files --&gt;
 * &lt;def var="xmlFiles"&gt;
 *   <file path="configs/" 
 *         action="list" 
 *         listfilter="*.xml"
 *         listfiles="true"
 *         listdirs="false"/>
 * &lt;/def&gt;
 * &lt;/config&gt;
 * }</pre>
 * 
 * <h3>Example 9: Recursive directory listing</h3>
 * <pre>{@code
 * &lt;?xml version="1.0" encoding="UTF-8"?&gt;
 * &lt;config xmlns="http://org.webharvest/schema/2.1/core"&gt;
 * &lt;!-- List all Java files recursively --&gt;
 * &lt;def var="javaFiles"&gt;
 *   <file path="src/" 
 *         action="list"
 *         listfilter="*.java"
 *         listrecursive="true"/>
 * &lt;/def&gt;
 * &lt;/config&gt;
 * }</pre>
 * 
 * <h3>File Paths</h3>
 * <p>
 * File paths can be:
 * </p>
 * <ul>
 *   <li><strong>Relative:</strong> Resolved against working directory (configurable via {@code -Dworkdir})</li>
 *   <li><strong>Absolute:</strong> Full path like {@code /home/user/data.txt} or {@code C:\data\file.txt}</li>
 *   <li><strong>Template variables:</strong> Paths support variable interpolation: {@code output/${filename}.txt}</li>
 * </ul>
 * 
 * <h3>Character Encoding</h3>
 * <p>
 * For text files, the {@code charset} attribute controls encoding. Default is UTF-8.
 * Common values: UTF-8, ISO-8859-1, Windows-1252, US-ASCII.
 * </p>
 * <p>
 * Binary files ignore the charset attribute.
 * </p>
 * 
 * <h3>Directory Requirements</h3>
 * <p>
 * Write and append call {@code File.mkdirs()} on the parent path before staging content.
 * Listing and reading still require the target path to exist.
 * </p>
 * 
 * <h3>List Filter Wildcards</h3>
 * <p>
 * The {@code listfilter} attribute supports command-prompt style wildcards:
 * </p>
 * <ul>
 *   <li><strong>*</strong> - Matches any characters (e.g., {@code *.xml} matches all XML files)</li>
 *   <li><strong>?</strong> - Matches single character (e.g., {@code file?.txt} matches file1.txt, fileA.txt)</li>
 *   <li><strong>.</strong> - Literal dot (automatically escaped)</li>
 * </ul>
 * 
 * <h3>Important Notes</h3>
 * <ul>
 *   <li><strong>Write safety:</strong> Write action overwrites existing files without warning</li>
 *   <li><strong>Append behavior:</strong> Creates file if it doesn't exist</li>
 *   <li><strong>Binary vs Text:</strong> Use {@code type="binary"} for images, ZIPs, PDFs to avoid corruption</li>
 *   <li><strong>Binary read:</strong> {@code action="read"} with {@code type="binary"} currently returns {@link EmptyVariable}</li>
 *   <li><strong>Performance:</strong> Large files are read entirely into memory - consider file size</li>
 *   <li><strong>Thread safety:</strong> Multiple threads can write to different files safely</li>
 * </ul>
 * 
 * <h3>Common Patterns</h3>
 * 
 * <h3>Pattern 1: Scrape and save HTML pages</h3>
 * <pre>{@code
 * &lt;?xml version="1.0" encoding="UTF-8"?&gt;
 * &lt;config xmlns="http://org.webharvest/schema/2.1/core"&gt;
 * &lt;def var="pageNums"&gt;1,2,3,4,5,6,7,8,9,10&lt;/def&gt;
 * &lt;loop item="pageNum" items="${pageNums}" index="i" maxloops="10"&gt;
 *   
 *   &lt;def var="html"&gt;
 *     &lt;http url="https://example.com/page/${pageNum}"/&gt;
 *   &lt;/def&gt;
 *   
 *   &lt;file path="pages/page-${pageNum}.html" action="write"&gt;
 *     ${html}
 *   &lt;/file&gt;
 * &lt;/loop&gt;
 * &lt;/config&gt;
 * }</pre>
 * 
 * <h3>Pattern 2: Download all images from a page</h3>
 * <pre>{@code
 * &lt;?xml version="1.0" encoding="UTF-8"?&gt;
 * &lt;config xmlns="http://org.webharvest/schema/2.1/core"&gt;
 * &lt;def var="imageUrls"&gt;
 *   &lt;xpath expression="//img/@src"&gt;
 *     &lt;html-to-xml&gt;
 *       &lt;http url="https://example.com"/&gt;
 *     &lt;/html-to-xml&gt;
 *   &lt;/xpath&gt;
 * &lt;/def&gt;
 * 
 * &lt;loop item="url" items="${imageUrls}" index="i"&gt;
 *   &lt;file path="images/image-${i}.jpg" action="write" type="binary"&gt;
 *     &lt;http url="${url}"/&gt;
 *   &lt;/file&gt;
 * &lt;/loop&gt;
 * &lt;/config&gt;
 * }</pre>
 * 
 * <h3>Pattern 3: Export to CSV file</h3>
 * <pre>{@code
 * &lt;?xml version="1.0" encoding="UTF-8"?&gt;
 * &lt;config xmlns="http://org.webharvest/schema/2.1/core"&gt;
 * &lt;!-- Write CSV header --&gt;
 * &lt;file path="products.csv" action="write"&gt;
 *   ID,Name,Price
 * &lt;/file&gt;
 * 
 * &lt;!-- Append each product --&gt;
 * &lt;loop item="product"&gt;
 *   &lt;xpath expression="//product"&gt;
 *     &lt;http url="https://api.example.com/products"/&gt;
 *   &lt;/xpath&gt;
 *   
 *   &lt;def var="id"&gt;&lt;xpath expression="@id"/&gt;&lt;/def&gt;
 *   &lt;def var="name"&gt;&lt;xpath expression="name/text()"/&gt;&lt;/def&gt;
 *   &lt;def var="price"&gt;&lt;xpath expression="price/text()"/&gt;&lt;/def&gt;
 *   
 *   &lt;file path="products.csv" action="append"&gt;
 *     ${id},${name},${price}
 *   &lt;/file&gt;
 * &lt;/loop&gt;
 * &lt;/config&gt;
 * }</pre>
 * 
 * <h3>Related Processors</h3>
 * <ul>
 *   <li>{@code <http>} - Download files from web</li>
 *   <li>{@code <def>} - Store file content in variables</li>
 *   <li>{@code <template>} - Generate dynamic file content</li>
 * </ul>
 * 
 * @author WebHarvest Team
 * @version 2.2.0
 * @since 1.0
 */
@CorePlugin(
    elementName = "file",
    description = "File plugin that provides file operations",
    version = "2.2.0",
    category = "Storage"
)
public class FilePlugin extends AbstractPlugin {
    @FunctionalInterface
    interface AppendOutputFactory {
        OutputStream open(Path target) throws IOException;
    }

    
    private static final Logger LOGGER = LoggerFactory.getLogger("org.webharvest.plugin.core.FilePlugin");
    
    @Inject
    @WorkingDir
    private String workingDir;

    /**
     * Supplies the runtime working directory when a host construction adapter
     * has not already injected one.
     *
     * @param workingDir non-blank runtime default directory
     * @throws IllegalArgumentException when the directory is null or blank
     */
    public void setWorkingDirIfAbsent(String workingDir) {
        if (this.workingDir == null) {
            if (workingDir == null || workingDir.trim().isEmpty()) {
                throw new IllegalArgumentException("Working directory cannot be null or blank");
            }
            this.workingDir = workingDir;
        }
    }

    /**
     * Metadata for FilePlugin.
     * 
     * <p>Standalone plugin - provides file system operations (read, write, append, list).</p>
     */
    public static class FilePluginMetadata implements VisualPluginMetadata {
            /**
                        * Returns the catalog identifier for this processor.
                        *
                        * @return stable plugin id
                        */
            @Override
            public String getId() {
                return "file";
            }

            /**
                        * Returns the display name shown in tooling.
                        *
                        * @return human-readable plugin name
                        */
            @Override
            public String getName() {
            return "File";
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
            return "Provides text file reads, writes, appends, and directory listing; binary support is currently limited to writes that preserve raw bytes. Character encoding applies to text operations.";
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
            CorePlugin annotation = FilePlugin.class.getAnnotation(CorePlugin.class);
            return annotation != null ? annotation.category() : "Storage";
        }

            /**
                        * Returns search tags associated with this processor.
                        *
                        * @return tag array (never {@code null})
                        */
            @Override
            public String[] getTags() {
            return new String[]{"core", "file", "filesystem", "read", "write", "list", "storage", "io"};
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
                return FilePlugin.class.getName();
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
                return "file";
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
            return new FilePluginConfigurationSchema();
        }
        
        // VisualPluginMetadata implementation
        /**
                * Returns the Font Awesome icon class for visual tooling.
                *
                * @return icon css classes
                */
        @Override
        public String getIcon() {
            return "fas fa-file";
        }
        
        /**
                * Returns the accent color used when rendering this node.
                *
                * @return hex color value
                */
        @Override
        public String getColor() {
            return "#6366F1"; // Indigo for file system operations
        }
        
        /**
                * Returns the palette group label for this processor.
                *
                * @return UI group name
                */
        @Override
        public String getGroup() {
            return "File System";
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
                * @return configured input ports (may be empty)
                */
        @Override
        public InputPort[] getInputPorts() {
            return new InputPort[]{
                new InputPort("content", "File content to write/append (from body content)", PortType.MIXED, false),
                new InputPort("path", "File or directory path (from path attribute)", PortType.STRING, true)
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
                new OutputPort("output", "File content (read) or file list (list action)", PortType.MIXED)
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
            return "Provides text file reads, writes, appends, and directory listing; binary support is currently limited to writes that preserve raw bytes. Character encoding applies to text operations.";
        }
        
        /**
                * Returns editor shortcuts associated with this processor.
                *
                * @return shortcut definitions (may be empty)
                */
        @Override
        public KeyboardShortcut[] getKeyboardShortcuts() {
            return new KeyboardShortcut[]{
                new KeyboardShortcut("Cmd+Shift+F", "Add File", false)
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
                "File Plugin",
                "Provides text file reads, writes, appends, directory listing, and binary writes; binary reads are not implemented.",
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
            return new String[0]; // Can contain any child plugins (for content generation)
        }
    }
    
    /**
     * Configuration schema for FilePlugin.
     */
    public static class FilePluginConfigurationSchema implements PluginConfigurationSchema {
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
                                        * Returns a description of this XML attribute's purpose.
                                        *
                                        * @return human-readable attribute description
                                        */
                    @Override
                    public String getDescription() {
                        return "Optional identifier for the file element";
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
                                        * Returns the attribute value type.
                                        *
                                        * @return attribute type
                                        */
                    @Override
                    public PluginConfigurationSchema.AttributeType getType() {
                        return PluginConfigurationSchema.AttributeType.STRING;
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
                        return "path";
                    }

                    /**
                                        * Returns a description of this XML attribute's purpose.
                                        *
                                        * @return human-readable attribute description
                                        */
                    @Override
                    public String getDescription() {
                        return "Path to the file or directory";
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
                                        * Returns the attribute value type.
                                        *
                                        * @return attribute type
                                        */
                    @Override
                    public PluginConfigurationSchema.AttributeType getType() {
                        return PluginConfigurationSchema.AttributeType.FILE_PATH;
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
                        return "action";
                    }

                    /**
                                        * Returns a description of this XML attribute's purpose.
                                        *
                                        * @return human-readable attribute description
                                        */
                    @Override
                    public String getDescription() {
                        return "File operation to perform (read, write, append, list)";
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
                                        * Returns the attribute value type.
                                        *
                                        * @return attribute type
                                        */
                    @Override
                    public PluginConfigurationSchema.AttributeType getType() {
                        return PluginConfigurationSchema.AttributeType.ENUM;
                    }

                    /**
                                        * Returns the default attribute value when omitted.
                                        *
                                        * @return default value or {@code null} when none
                                        */
                    @Override
                    public String getDefaultValue() {
                        return "read";
                    }

                    /**
                                        * Returns enumerated allowed values when the attribute is restricted.
                                        *
                                        * @return allowed values or {@code null} when unrestricted
                                        */
                    @Override
                    public String[] getAllowedValues() {
                        return new String[]{"read", "write", "append", "list"};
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
                        return "type";
                    }

                    /**
                                        * Returns a description of this XML attribute's purpose.
                                        *
                                        * @return human-readable attribute description
                                        */
                    @Override
                    public String getDescription() {
                        return "File type (text, binary)";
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
                                        * Returns the attribute value type.
                                        *
                                        * @return attribute type
                                        */
                    @Override
                    public PluginConfigurationSchema.AttributeType getType() {
                        return PluginConfigurationSchema.AttributeType.ENUM;
                    }

                    /**
                                        * Returns the default attribute value when omitted.
                                        *
                                        * @return default value or {@code null} when none
                                        */
                    @Override
                    public String getDefaultValue() {
                        return "text";
                    }

                    /**
                                        * Returns enumerated allowed values when the attribute is restricted.
                                        *
                                        * @return allowed values or {@code null} when unrestricted
                                        */
                    @Override
                    public String[] getAllowedValues() {
                        return new String[]{"text", "binary"};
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
                        return "charset";
                    }

                    /**
                                        * Returns a description of this XML attribute's purpose.
                                        *
                                        * @return human-readable attribute description
                                        */
                    @Override
                    public String getDescription() {
                        return "Character encoding for text files";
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
                                        * Returns the attribute value type.
                                        *
                                        * @return attribute type
                                        */
                    @Override
                    public PluginConfigurationSchema.AttributeType getType() {
                        return PluginConfigurationSchema.AttributeType.STRING;
                    }

                    /**
                                        * Returns the default attribute value when omitted.
                                        *
                                        * @return default value or {@code null} when none
                                        */
                    @Override
                    public String getDefaultValue() {
                        return "UTF-8";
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
                        return "listfilter";
                    }

                    /**
                                        * Returns a description of this XML attribute's purpose.
                                        *
                                        * @return human-readable attribute description
                                        */
                    @Override
                    public String getDescription() {
                        return "Filter pattern for listing files (supports * and ? wildcards)";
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
                                        * Returns the attribute value type.
                                        *
                                        * @return attribute type
                                        */
                    @Override
                    public PluginConfigurationSchema.AttributeType getType() {
                        return PluginConfigurationSchema.AttributeType.REGEX;
                    }

                    /**
                                        * Returns the default attribute value when omitted.
                                        *
                                        * @return default value or {@code null} when none
                                        */
                    @Override
                    public String getDefaultValue() {
                        return "";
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
                        return "listfiles";
                    }

                    /**
                                        * Returns a description of this XML attribute's purpose.
                                        *
                                        * @return human-readable attribute description
                                        */
                    @Override
                    public String getDescription() {
                        return "Whether to include files in listing";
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
                                        * Returns the attribute value type.
                                        *
                                        * @return attribute type
                                        */
                    @Override
                    public PluginConfigurationSchema.AttributeType getType() {
                        return PluginConfigurationSchema.AttributeType.BOOLEAN;
                    }

                    /**
                                        * Returns the default attribute value when omitted.
                                        *
                                        * @return default value or {@code null} when none
                                        */
                    @Override
                    public String getDefaultValue() {
                        return "true";
                    }

                    /**
                                        * Returns enumerated allowed values when the attribute is restricted.
                                        *
                                        * @return allowed values or {@code null} when unrestricted
                                        */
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
                },
                new PluginConfigurationSchema.AttributeDefinition() {
                    /**
                                        * Returns the XML attribute name.
                                        *
                                        * @return XML attribute name
                                        */
                    @Override
                    public String getName() {
                        return "listdirs";
                    }

                    /**
                                        * Returns a description of this XML attribute's purpose.
                                        *
                                        * @return human-readable attribute description
                                        */
                    @Override
                    public String getDescription() {
                        return "Whether to include directories in listing";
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
                                        * Returns the attribute value type.
                                        *
                                        * @return attribute type
                                        */
                    @Override
                    public PluginConfigurationSchema.AttributeType getType() {
                        return PluginConfigurationSchema.AttributeType.BOOLEAN;
                    }

                    /**
                                        * Returns the default attribute value when omitted.
                                        *
                                        * @return default value or {@code null} when none
                                        */
                    @Override
                    public String getDefaultValue() {
                        return "true";
                    }

                    /**
                                        * Returns enumerated allowed values when the attribute is restricted.
                                        *
                                        * @return allowed values or {@code null} when unrestricted
                                        */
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
                },
                new PluginConfigurationSchema.AttributeDefinition() {
                    /**
                                        * Returns the XML attribute name.
                                        *
                                        * @return XML attribute name
                                        */
                    @Override
                    public String getName() {
                        return "listrecursive";
                    }

                    /**
                                        * Returns a description of this XML attribute's purpose.
                                        *
                                        * @return human-readable attribute description
                                        */
                    @Override
                    public String getDescription() {
                        return "Whether to list files recursively";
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
                                        * Returns the attribute value type.
                                        *
                                        * @return attribute type
                                        */
                    @Override
                    public PluginConfigurationSchema.AttributeType getType() {
                        return PluginConfigurationSchema.AttributeType.BOOLEAN;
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
                                        * Returns enumerated allowed values when the attribute is restricted.
                                        *
                                        * @return allowed values or {@code null} when unrestricted
                                        */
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
                *
                * @return allowed sub-element names
                */
        @Override
        public String[] getAllowedSubElements() {
            return new String[0]; // Can contain any child plugins (for content generation)
        }

        /**
                * Returns optional XML attribute names.
                *
                * @return optional attribute names
                */
        @Override
        public String[] getOptionalAttributes() {
            return new String[]{"id", "action", "type", "charset", "listfilter", "listfiles", "listdirs", "listrecursive"};
        }

        /**
                * Returns required XML attribute names.
                *
                * @return required attribute names
                */
        @Override
        public String[] getRequiredAttributes() {
            return new String[]{"path"};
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
            
            // Validate required attributes
            String path = configuration.getProperty("path");
            if (path == null || path.trim().isEmpty()) {
                throw new PluginValidationException("Path attribute is required");
            }
            
            // Validate action
            String action = configuration.getProperty("action", "read");
            String[] allowedActions = {"read", "write", "append", "list"};
            boolean validAction = false;
            for (String allowed : allowedActions) {
                if (allowed.equalsIgnoreCase(action)) {
                    validAction = true;
                    break;
                }
            }
            if (!validAction) {
                throw new PluginValidationException("Invalid action: " + action + ". Allowed values: " + 
                    String.join(", ", allowedActions));
            }
            
            // Validate type
            String type = configuration.getProperty("type", "text");
            String[] allowedTypes = {"text", "binary"};
            boolean validType = false;
            for (String allowed : allowedTypes) {
                if (allowed.equalsIgnoreCase(type)) {
                    validType = true;
                    break;
                }
            }
            if (!validType) {
                throw new PluginValidationException("Invalid type: " + type + ". Allowed values: " + 
                    String.join(", ", allowedTypes));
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
        return new FilePluginMetadata();
    }

    /**
     * Returns the configuration schema for this processor element.
     *
     * @return configuration schema
     */
    public PluginConfigurationSchema getConfigurationSchema() {
        return new FilePluginMetadata().getConfigurationSchema();
    }

    /**
     * Dispatches read, write, append, or list actions for a path under the injected working directory.
     * Write and append evaluate body content; list returns newline-separated names; read returns
     * {@link org.webharvest.runtime.variables.NodeVariable} text or {@link EmptyVariable} when missing.
     * Binary read currently returns {@link EmptyVariable}.
     *
     * @param context execution scope for templates and body evaluation
     * @return file content, directory listing, or {@link EmptyVariable} on empty path or handled failures
     * @throws InterruptedException when interrupted during I/O or body execution
     * @throws org.webharvest.exception.FileException on write failures and some I/O errors
     * @throws org.webharvest.exception.ScraperExecutionExitException when body execution exits
     */
    protected Variable doExecute(DynamicScopeContext context) throws InterruptedException {
        LOGGER.info("FilePlugin.doExecute: START");
        PluginConfiguration config = getConfiguration();
        LOGGER.info("FilePlugin.doExecute: config={}", config);
        LOGGER.info("FilePlugin.doExecute: getting action property");
        
        // Get file configuration and expand templates
        String action = config.getProperty("action", "read");
        LOGGER.info("FilePlugin.doExecute: action={}", action);
        String path = BaseTemplater.evaluateToString(config.getProperty("path", ""), null, context);
        LOGGER.info("FilePlugin.doExecute: path={}", path);
        String type = config.getProperty("type", "text");
        LOGGER.debug("FilePlugin.doExecute: type=" + type);
        String charset = BaseTemplater.evaluateToString(config.getProperty("charset", context.getCharset()), null, context);
        LOGGER.debug("FilePlugin.doExecute: charset=" + charset);
        LOGGER.debug("FilePlugin.doExecute: getting listFilter property");
        String listFilter = BaseTemplater.evaluateToString(config.getProperty("listfilter", ""), null, context);
        LOGGER.debug("FilePlugin.doExecute: listFilter=" + listFilter);
        LOGGER.debug("FilePlugin.doExecute: getting listFiles property");
        boolean listFiles = CommonUtil.getBooleanValue(config.getProperty("listfiles", "true"), true);
        LOGGER.debug("FilePlugin.doExecute: listFiles=" + listFiles);
        LOGGER.debug("FilePlugin.doExecute: getting listDirs property");
        boolean listDirs = CommonUtil.getBooleanValue(config.getProperty("listdirs", "true"), true);
        LOGGER.debug("FilePlugin.doExecute: listDirs=" + listDirs);
        LOGGER.debug("FilePlugin.doExecute: getting listRecursive property");
        boolean listRecursive = CommonUtil.getBooleanValue(config.getProperty("listrecursive", "false"), false);
        LOGGER.debug("FilePlugin.doExecute: listRecursive=" + listRecursive);
        LOGGER.debug("FilePlugin.doExecute: about to enter try block");
        
        LOGGER.debug("File plugin - Action: " + action + ", Path: " + path + ", Type: " + type + ", Charset: " + charset);
        
        try {
            LOGGER.debug("FilePlugin.doExecute: inside try block");
            if (path.isEmpty()) {
                LOGGER.debug("FilePlugin.doExecute: path is empty, returning EmptyVariable");
                LOGGER.warn("No file path specified for file plugin");
                return EmptyVariable.INSTANCE;
            }
            LOGGER.debug("FilePlugin.doExecute: path is not empty, continuing");
            
            // Basic file operations based on action
            LOGGER.debug("FilePlugin.doExecute: about to enter switch statement for action=" + action);
            switch (action.toLowerCase()) {
                case "read":
                    LOGGER.debug("FilePlugin.doExecute: calling handleFileRead");
                    return handleFileRead(path, type, charset, context);
                case "write":
                    LOGGER.debug("FilePlugin.doExecute: calling handleFileWrite");
                    return handleFileWrite(path, type, charset, false, context);
                case "append":
                    return handleFileWrite(path, type, charset, true, context);
                case "list":
                    return handleFileList(path, listFilter, listFiles, listDirs, listRecursive, context);
                default:
                    LOGGER.warn("Unknown file action: " + action);
                    return EmptyVariable.INSTANCE;
            }
        } catch (ScraperExecutionExitException exit) {
            throw exit;
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw interrupted;
        } catch (FileException fileFailure) {
            rethrowExecutionExitIfPresent(fileFailure);
            throw fileFailure;
        } catch (Exception e) {
            rethrowExecutionExitIfPresent(e);
            LOGGER.error("Error during file operation", e);
            return EmptyVariable.INSTANCE;
        }
    }

    private Variable handleFileRead(String path, String type, String charset, DynamicScopeContext context)
            throws InterruptedException {
        try {
            checkInterrupted();
            File file = new File(workingDir, path);
            if (!file.exists()) {
                LOGGER.warn("File does not exist: " + file.getAbsolutePath());
                return EmptyVariable.INSTANCE;
            }

            if (type.equals("binary")) {
                // For binary files, return empty for now
                LOGGER.debug("Binary file read not implemented yet");
                return EmptyVariable.INSTANCE;
            }

            // Read in bounded chunks so cancellation is observed between filesystem reads.
            // A single provider read may still block and is not claimed to be interruptible.
            String content = new String(readFileInterruptibly(file.toPath()), charset);
            return new NodeVariable(content);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw interrupted;
        } catch (Exception e) {
            rethrowExecutionExitIfPresent(e);
            LOGGER.error("Error reading file: " + path, e);
            return EmptyVariable.INSTANCE;
        }
    }

    private static byte[] readFileInterruptibly(Path path) throws IOException, InterruptedException {
        try (InputStream input = Files.newInputStream(path);
             ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[8192];
            int count;
            while (true) {
                checkInterrupted();
                count = input.read(buffer);
                if (count < 0) {
                    break;
                }
                if (count > 0) {
                    output.write(buffer, 0, count);
                }
            }
            checkInterrupted();
            return output.toByteArray();
        }
    }

    private static void checkInterrupted() throws InterruptedException {
        if (Thread.currentThread().isInterrupted()) {
            throw new InterruptedException("File operation interrupted");
        }
    }

    private Variable handleFileWrite(String path, String type, String charset, boolean append, DynamicScopeContext context)
            throws InterruptedException {
        ExternalEffectDisposition writeDisposition = ExternalEffectDisposition.NOT_STARTED;
        try {
            if (workingDir == null) {
                workingDir = System.getProperty("user.dir");
            }
            File file = new File(workingDir, path);
        LOGGER.debug("FilePlugin.handleFileWrite: workingDir=" + workingDir);
        LOGGER.debug("FilePlugin.handleFileWrite: file=" + file.getAbsolutePath());
            if (!file.getParentFile().exists()) {
                file.getParentFile().mkdirs();
            }
            
            // Bug #41 Fix: Get content from body, preserving binary data
            Variable bodyContent = null;
            try {
                // Execute child elements directly in the same context
                bodyContent = super.executeBody(context);
                LOGGER.debug("FilePlugin.handleFileWrite: bodyContent type=" + 
                    (bodyContent != null ? bodyContent.getClass().getName() : "null"));
                
                if (bodyContent == null || bodyContent instanceof EmptyVariable) {
                    LOGGER.warn("FilePlugin: bodyContent is null or EmptyVariable!");
                    LOGGER.debug("FilePlugin.handleFileWrite: bodyContent is null or EmptyVariable");
                }
            } catch (ScraperExecutionExitException exit) {
                throw exit;
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                throw interrupted;
            } catch (Exception e) {
                rethrowExecutionExitIfPresent(e);
                throw new FileException("Failed to generate file content for: " + path, e);
            }
            
            // Bug #41 Fix: Write binary or text data
            if (type.equals("binary")) {
                // Bug #41 Fix: For binary files, use toBinary() to avoid String corruption
                byte[] bytes;
                if (bodyContent != null && bodyContent instanceof NodeVariable) {
                    // Use toBinary() - preserves byte[] without String conversion
                    bytes = ((NodeVariable) bodyContent).toBinary(charset);
                    LOGGER.info("FilePlugin: Writing binary data, {} bytes", bytes.length);
                } else {
                    // Fallback for non-NodeVariable
                    String content = bodyContent != null ? bodyContent.toString(charset) : "";
                    bytes = content.getBytes(charset);
                }
                
                writeFileContent(file.toPath(), bytes, append);
                writeDisposition = ExternalEffectDisposition.CONFIRMED;
            } else {
                // For text files, convert to String first
                String content = "";
                if (bodyContent != null && !(bodyContent instanceof EmptyVariable)) {
                    content = bodyContent.toString(charset);
                    LOGGER.info("FilePlugin: Content to write: [{}]", content);
                    LOGGER.debug("FilePlugin.handleFileWrite: content=" + content);
                } else {
                    // Try to get raw text from child elements as XML
                    LOGGER.info("FilePlugin.handleFileWrite: Trying XML conversion");
                    content = getChildElementsAsRawText();
                    LOGGER.info("FilePlugin.handleFileWrite: XML conversion result: [{}]", content);
                    LOGGER.debug("FilePlugin.handleFileWrite: XML conversion result=" + content);
                }
                
                // If the content contains template variables (${...}), process them
                if (content.contains("${")) {
                    try {
                        Variable processedContent = BaseTemplater.evaluateToVariable(content, null, context);
                        content = processedContent.toString(charset);
                        LOGGER.debug("FilePlugin.handleFileWrite: processed template content=" + content);
                    } catch (Exception e) {
                        rethrowExecutionExitIfPresent(e);
                        InterruptedException interruption = findInterruptedException(e);
                        if (interruption != null) {
                            Thread.currentThread().interrupt();
                            throw interruption;
                        }
                        if (Thread.currentThread().isInterrupted()) {
                            InterruptedException interrupted =
                                    new InterruptedException("File template evaluation interrupted");
                            interrupted.initCause(e);
                            throw interrupted;
                        }
                        LOGGER.debug("FilePlugin.handleFileWrite: Error processing template: " + e.getMessage());
                        LOGGER.warn("Error processing template content: " + e.getMessage());
                    }
                }
                
                writeFileContent(file.toPath(), content.getBytes(charset), append);
                writeDisposition = ExternalEffectDisposition.CONFIRMED;
            }
            
            LOGGER.debug("File written successfully: " + file.getAbsolutePath());
            return EmptyVariable.INSTANCE;
        } catch (ScraperExecutionExitException exit) {
            addFileDispositionEvidence(exit, writeDisposition);
            throw exit;
        } catch (InterruptedException interrupted) {
            addFileDispositionEvidence(interrupted, writeDisposition);
            Thread.currentThread().interrupt();
            throw interrupted;
        } catch (FileWriteIOException fileFailure) {
            rethrowExecutionExitIfPresent(fileFailure);
            throw new FilePluginException("Failed to write file: " + path,
                    fileFailure.getExternalEffectDisposition(), fileFailure);
        } catch (FilePluginException fileFailure) {
            rethrowExecutionExitIfPresent(fileFailure);
            throw fileFailure;
        } catch (FileException fileFailure) {
            rethrowExecutionExitIfPresent(fileFailure);
            throw new FilePluginException("Failed to write file: " + path,
                    writeDisposition, fileFailure);
        } catch (Exception e) {
            rethrowExecutionExitIfPresent(e);
            InterruptedException interruption = findInterruptedException(e);
            if (interruption != null || Thread.currentThread().isInterrupted()) {
                if (interruption == null) {
                    interruption = new InterruptedException("File write interrupted");
                    interruption.initCause(e);
                }
                addFileDispositionEvidence(interruption, writeDisposition);
                Thread.currentThread().interrupt();
                throw interruption;
            }
            LOGGER.error("Error writing file: " + path, e);
            throw new FilePluginException("Failed to write file: " + path,
                    writeDisposition, e);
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

    /**
     * Finds an interruption wrapped by a script-engine or templating exception.
     *
     * @param failure failure raised while evaluating template content
     * @return the nested interruption, or {@code null} when the failure is unrelated
     */
    private static InterruptedException findInterruptedException(Throwable failure) {
        Throwable current = failure;
        while (current != null) {
            if (current instanceof InterruptedException) {
                return (InterruptedException) current;
            }
            current = current.getCause();
        }
        return null;
    }

    /**
     * Attaches the observed file-effect state to a control-flow exception without
     * replacing the original cancellation or execution-exit signal.
     *
     * @param controlFlow original interruption or execution-exit signal
     * @param disposition best-known state of the target file operation
     */
    static void addFileDispositionEvidence(Throwable controlFlow,
            ExternalEffectDisposition disposition) {
        for (Throwable suppressed : controlFlow.getSuppressed()) {
            if (suppressed instanceof ExternalEffectDispositionAware
                    && ((ExternalEffectDispositionAware) suppressed).getExternalEffectDisposition() != null) {
                return;
            }
        }
        controlFlow.addSuppressed(new FilePluginException(
                "File write effect disposition: " + disposition, disposition, null));
    }

    /**
     * Converts an interrupted filesystem provider call into the plugin's cancellation
     * signal while retaining the uncertainty of an in-place append.
     *
     * @param failure provider I/O failure
     * @param message cancellation context
     * @return interruption when the provider failure represents cancellation, otherwise {@code null}
     */
    private static InterruptedException interruptionFromFileFailure(IOException failure, String message) {
        if (!(failure instanceof java.io.InterruptedIOException) && !Thread.currentThread().isInterrupted()) {
            return null;
        }
        InterruptedException interrupted = new InterruptedException(message);
        interrupted.initCause(failure);
        addFileDispositionEvidence(interrupted, ExternalEffectDisposition.UNKNOWN);
        Thread.currentThread().interrupt();
        return interrupted;
    }

    /**
     * Plugin-facing file failure carrying the best-known effect state. Kept private
     * so the existing FileException API and serialized form remain unchanged.
     */
    private static final class FilePluginException extends FileException
            implements ExternalEffectDispositionAware {
        private static final long serialVersionUID = 1L;
        private final ExternalEffectDisposition disposition;

        private FilePluginException(String message, ExternalEffectDisposition disposition, Throwable cause) {
            super(message, cause);
            this.disposition = disposition;
        }

        @Override
        public ExternalEffectDisposition getExternalEffectDisposition() {
            return disposition;
        }
    }

    /**
     * Checked failure used by the low-level writer to carry the outcome to the
     * plugin boundary without changing the existing FileException hierarchy.
     */
    private static final class FileWriteIOException extends IOException
            implements ExternalEffectDispositionAware {
        private static final long serialVersionUID = 1L;
        private final ExternalEffectDisposition disposition;

        private FileWriteIOException(String message, ExternalEffectDisposition disposition, Throwable cause) {
            super(message, cause);
            this.disposition = disposition;
        }

        @Override
        public ExternalEffectDisposition getExternalEffectDisposition() {
            return disposition;
        }
    }

    /**
     * Writes replacement content through a sibling temporary file and an atomic move.
     * Append operations remain in-place and may be partially applied if the filesystem
     * reports an I/O failure after bytes have been written.
     *
     * @throws InterruptedException if cancellation is observed before publishing a replacement
     *         or while an in-place append is in progress
     */
    static void writeFileContent(Path target, byte[] content, boolean append)
            throws IOException, InterruptedException {
        writeFileContent(target, content, append, FilePlugin::openAppendOutputStream);
    }

    static void writeFileContent(Path target, byte[] content, boolean append,
            AppendOutputFactory appendOutputFactory) throws IOException, InterruptedException {
        if (Thread.currentThread().isInterrupted()) {
            throw new InterruptedException("Interrupted before file write");
        }

        // FileOutputStream follows symbolic links, including links whose final target
        // does not exist yet. Resolve the link chain before staging so publication updates
        // the linked path rather than replacing the link itself.
        Path absoluteTarget = resolveSymbolicLinkTarget(target);
        Path parent = absoluteTarget.getParent();
        if (parent == null) {
            throw new IOException("Target has no parent directory: " + target);
        }
        if (!Files.isDirectory(parent)) {
            throw new NoSuchFileException(parent.toString());
        }
        parent = parent.toRealPath();
        absoluteTarget = parent.resolve(absoluteTarget.getFileName());

        if (append) {
            if (appendOutputFactory == null) {
                throw new IllegalArgumentException("Append output factory cannot be null");
            }
            OutputStream opened;
            try {
                opened = appendOutputFactory.open(absoluteTarget);
            } catch (IOException openFailure) {
                InterruptedException interruption = interruptionFromFileFailure(openFailure,
                        "File append interrupted while opening the target");
                if (interruption != null) {
                    throw interruption;
                }
                // Opening in APPEND mode may create the target before the provider
                // reports a failure, so the resulting target state is inconclusive.
                throw new FileWriteIOException("Failed to open file for append: " + target,
                        ExternalEffectDisposition.UNKNOWN, openFailure);
            }

            boolean writeCompleted = false;
            try (OutputStream output = opened) {
                try {
                    output.write(content);
                    writeCompleted = true;
                } catch (IOException writeFailure) {
                    InterruptedException interruption = interruptionFromFileFailure(writeFailure,
                            "File append interrupted after opening the target");
                    if (interruption != null) {
                        throw interruption;
                    }
                    throw new FileWriteIOException("Failed while appending to file: " + target,
                            ExternalEffectDisposition.FAILED, writeFailure);
                }
            } catch (FileWriteIOException writeFailure) {
                throw writeFailure;
            } catch (IOException closeFailure) {
                InterruptedException interruption = interruptionFromFileFailure(closeFailure,
                        "File append interrupted while closing the target");
                if (interruption != null) {
                    throw interruption;
                }
                throw new FileWriteIOException("Failed to close appended file: " + target,
                        writeCompleted ? ExternalEffectDisposition.UNKNOWN : ExternalEffectDisposition.FAILED,
                        closeFailure);
            }
            return;
        }

        String fileName = absoluteTarget.getFileName().toString();
        Set<PosixFilePermission> existingPermissions = null;
        try {
            existingPermissions = Files.getPosixFilePermissions(absoluteTarget, LinkOption.NOFOLLOW_LINKS);
        } catch (NoSuchFileException targetDoesNotExist) {
            // New files retain the filesystem's normal create-file permissions.
        } catch (UnsupportedOperationException nonPosixFileSystem) {
            // The provider does not expose POSIX permissions; its inherited defaults apply.
        }

        // CREATE_NEW preserves normal create-file permission semantics (unlike the
        // deliberately restrictive default permissions of Files.createTempFile).
        Path temporary = parent.resolve("." + fileName + "." + UUID.randomUUID() + ".tmp");
        boolean created = false;
        boolean published = false;
        try {
            try (OutputStream output = Files.newOutputStream(temporary,
                    StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE)) {
                created = true;
                output.write(content);
            }

            if (existingPermissions != null) {
                Files.setPosixFilePermissions(temporary, existingPermissions);
            }

            // File I/O is not guaranteed to react to Thread.interrupt(). Do not publish
            // the staged bytes if cancellation arrived while the temporary file was written.
            if (Thread.currentThread().isInterrupted()) {
                throw new InterruptedException("Interrupted before publishing file replacement");
            }

            try {
                Files.move(temporary, absoluteTarget,
                        StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException unsupported) {
                throw new FileWriteIOException("Atomic replacement is not supported for target: " + target,
                        ExternalEffectDisposition.NOT_STARTED, unsupported);
            } catch (IOException moveFailure) {
                // A provider can report failure after the atomic move took effect;
                // do not claim that the old target is still present.
                throw new FileWriteIOException("Unable to establish atomic replacement outcome for: " + target,
                        ExternalEffectDisposition.UNKNOWN, moveFailure);
            }
            published = true;
        } finally {
            if (created && !published) {
                try {
                    Files.deleteIfExists(temporary);
                } catch (IOException cleanupFailure) {
                    LOGGER.warn("Failed to remove staged file: {}", temporary, cleanupFailure);
                }
            }
        }
    }

    private static OutputStream openAppendOutputStream(Path target) throws IOException {
        return Files.newOutputStream(target, StandardOpenOption.CREATE, StandardOpenOption.WRITE,
                StandardOpenOption.APPEND);
    }

    private static Path resolveSymbolicLinkTarget(Path target) throws IOException {
        Path candidate = target.toAbsolutePath().normalize();
        Set<Path> visitedLinks = new HashSet<>();
        while (Files.isSymbolicLink(candidate)) {
            if (!visitedLinks.add(candidate)) {
                throw new IOException("Symbolic link cycle for file target: " + target);
            }
            Path linkTarget = Files.readSymbolicLink(candidate);
            Path linkParent = candidate.getParent();
            if (!linkTarget.isAbsolute() && linkParent == null) {
                throw new IOException("Relative symbolic link has no parent directory: " + candidate);
            }
            candidate = (linkTarget.isAbsolute() ? linkTarget : linkParent.resolve(linkTarget))
                .toAbsolutePath().normalize();
        }
        return candidate;
    }

    private Variable handleFileList(String path, String listFilter, boolean listFiles, boolean listDirs,
            boolean listRecursive, DynamicScopeContext context) throws InterruptedException {
        try {
            checkInterrupted();
            File file = new File(workingDir, path);
            if (!file.exists()) {
                LOGGER.warn("Directory does not exist: " + file.getAbsolutePath());
                return EmptyVariable.INSTANCE;
            }

            if (!file.isDirectory()) {
                LOGGER.warn("Path is not a directory: " + file.getAbsolutePath());
                return EmptyVariable.INSTANCE;
            }

            List<String> fileList = new ArrayList<>();
            collectFiles(file, listFilter, listFiles, listDirs, listRecursive, fileList);

            if (fileList.isEmpty()) {
                return EmptyVariable.INSTANCE;
            }

            StringBuilder result = new StringBuilder();
            for (String fileName : fileList) {
                checkInterrupted();
                result.append(fileName).append("\n");
            }

            return new NodeVariable(result.toString());
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw interrupted;
        } catch (Exception e) {
            rethrowExecutionExitIfPresent(e);
            LOGGER.error("Error listing files: " + path, e);
            return EmptyVariable.INSTANCE;
        }
    }

    private void collectFiles(File dir, String listFilter, boolean listFiles, boolean listDirs,
            boolean listRecursive, List<String> fileList) throws InterruptedException {
        checkInterrupted();
        File[] files = dir.listFiles();
        if (files == null) {
            return;
        }

        CommandPromptFilenameFilter filenameFilter = new CommandPromptFilenameFilter(listFilter);

        for (File file : files) {
            checkInterrupted();
            if (file.isDirectory()) {
                if (listDirs && filenameFilter.accept(dir, file.getName())) {
                    fileList.add(file.getName() + "/");
                }
                if (listRecursive) {
                    collectFiles(file, listFilter, listFiles, listDirs, true, fileList);
                }
            } else if (file.isFile() && listFiles && filenameFilter.accept(dir, file.getName())) {
                fileList.add(file.getName());
            }
        }
    }

    /**
     * Initializes runtime state from configuration.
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
        // Validate using schema
        getConfigurationSchema().validate(configuration);
    }

    /**
     * Appends binary data from multiple variables into a single result.
     * This method is used for binary file operations.
     * 
     * @param body the variable containing binary data to append
     * @return a NodeVariable containing the concatenated binary data
     */
    public NodeVariable appendBinary(Variable body) {
        if (body == null) {
            return new NodeVariable("");
        }

        byte[] result = null;

        for (Object var : body.toList()) {
            final Variable currVariable = (Variable) var;
            byte bytes[] = currVariable.toBinary();
            if (bytes != null) {
                if (result == null) {
                    result = bytes;
                } else {
                    byte[] newResult = new byte[result.length + bytes.length];
                    System.arraycopy(result, 0, newResult, 0, result.length);
                    System.arraycopy(bytes, 0, newResult, result.length,
                            bytes.length);
                    result = newResult;
                }
            }
        }

        return new NodeVariable(result);
    }

    /**
     * Command prompt style filename filter for file listing operations.
     * Supports wildcards: * (any characters), ? (single character), . (literal dot)
     */
    private class CommandPromptFilenameFilter implements FilenameFilter {
        Pattern pattern = Pattern.compile(".*");

        private CommandPromptFilenameFilter(String filter) {
            if (!CommonUtil.isEmpty(filter)) {
                StringBuilder buffer = new StringBuilder();
                for (int i = 0; i < filter.length(); i++) {
                    char ch = filter.charAt(i);
                    switch (ch) {
                    case '.':
                        buffer.append("\\.");
                        break;
                    case '*':
                        buffer.append(".*");
                        break;
                    case '?':
                        buffer.append(".");
                        break;
                    default:
                        buffer.append(ch);
                        break;
                    }
                }
                try {
                    pattern = Pattern.compile(buffer.toString());
                } catch (PatternSyntaxException e) {
                    pattern = Pattern.compile("");
                }
            }
        }

        public boolean accept(File dir, String name) {
            return pattern.matcher(name).matches();
        }
    }
    
    private String getChildElementsAsRawText() {
        // v2.2.x ULTRA-LEAN: Use _textContent property from PluginConfiguration
        String textContent = getConfiguration().getProperty("_textContent");
        if (textContent != null && !textContent.trim().isEmpty()) {
            LOGGER.info("FilePlugin.getChildElementsAsRawText: Found text content: [{}]", textContent);
            return textContent;
        }
        
        LOGGER.debug("FilePlugin.getChildElementsAsRawText: No text content available");
        return "";
    }
}