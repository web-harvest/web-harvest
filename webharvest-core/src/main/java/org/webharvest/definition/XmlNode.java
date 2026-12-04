/*  Copyright (c) 2006-2025 the original author or authors.
    All rights reserved.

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
package org.webharvest.definition;

import java.io.IOException;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import java.io.Serializable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.StringTokenizer;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Legacy in-memory representation of an XML element and its content.
 *
 * <p>Each node stores its local name, qualified name and namespace URI, attributes
 * grouped by attribute namespace, child nodes indexed by {@link ElementName}, and
 * an ordered content list containing child nodes and flushed text fragments. Text
 * is buffered until a child is added or the node is explicitly flushed. Flushing
 * splits text at line breaks, trims each fragment, discards empty fragments and
 * joins retained fragments with line feeds in {@link #getText()}.</p>
 *
 * <p>The attribute maps and ordered content list are exposed as mutable collections.
 * This class is serializable; serialization flushes pending text before writing.</p>
 */
public class XmlNode implements Serializable {

    /**
     * Sentinel node with a {@code null} local name and namespace URI and a qualified name of {@code "*"}.
     */
    public static final XmlNode NULL = new XmlNode(null, "*", null, null);

    /** Logger used by legacy XML-node processing code. */
    protected static final Logger log = LoggerFactory.getLogger(XmlNode.class);

    // node name - corresponds to xml local name
    private String name;

    // node name - corresponds to xml qualified name
    private String qName;

    // namespace of the node
    private String uri;

    // parent element
    private XmlNode parent;

    // For each node, holds map of subnodes with the same name. Used to quickly access subnodes by name
    private Map<ElementName, ArrayList<XmlNode>> elements = new HashMap<ElementName, ArrayList<XmlNode>>();

    // map of attributes - for each uri key value is map of atribute name-value pairs
    private Map<String, Map<String, String>> attributes = new HashMap<String, Map<String, String>>();

    // all subelements in the form of linear list
    private List<Serializable> elementList = new ArrayList<Serializable>();

    // textBuff value
    private StringBuilder textBuff = new StringBuilder();

    // text buffer containing continuous text
    private transient StringBuilder tmpBuf = new StringBuilder();

    // location of element in the XML
    private int lineNumber;
    private int columnNumber;

    /**
     * Creates a node with the supplied XML names and namespace and optionally attaches it to a parent.
     *
     * <p>When {@code parent} is non-null, this constructor registers the new node with that parent.</p>
     *
     * @param name local XML element name
     * @param qName qualified XML element name
     * @param uri namespace URI associated with the element
     * @param parent parent node, or {@code null} when this node has no parent
     */
    protected XmlNode(String name, String qName, String uri, XmlNode parent) {
        super();

        this.name = name;
        this.qName = qName;
        this.uri = uri;
        this.parent = parent;

        if (parent != null) {
            parent.addElement(this);
        }
    }

    /**
     * Returns the local XML element name.
     *
     * @return local element name, or {@code null} for the {@link #NULL} sentinel
     */
    public String getName() {
        return name;
    }

    /**
     * Returns the qualified XML element name, including any prefix.
     *
     * @return qualified element name
     */
    public String getQName() {
        return qName;
    }

    /**
     * Returns the namespace URI associated with this element.
     *
     * @return namespace URI, or {@code null} when none was supplied
     */
    public String getUri() {
        return uri;
    }

    /**
     * Returns the normalized text accumulated from this node's text events.
     *
     * <p>Pending text is not included until it is flushed. Flushing trims line-separated
     * fragments, discards empty fragments and joins retained fragments with line feeds.</p>
     *
     * @return accumulated text, or {@code null} only if the internal text buffer is absent
     */
    public String getText() {
        return textBuff == null ? null : textBuff.toString();
    }

    /**
     * Adds or replaces an attribute value under the supplied namespace URI and local name.
     *
     * @param name attribute local name
     * @param uri namespace URI used to group the attribute
     * @param value attribute value to store
     */
    public void addAttribute(String name, String uri, String value) {
        Map<String, String> attsForUri = attributes.get(uri);
        if (attsForUri == null) {
            attsForUri = new HashMap<String, String>();
            attributes.put(uri, attsForUri);
        }

        attsForUri.put(name, value);
    }

    /**
     * Returns attributes associated with the supplied namespace URI.
     *
     * <p>If the URI has attributes, the returned map is the node's mutable backing map.
     * If no map exists for that URI, a new empty map is returned and is not attached to
     * this node.</p>
     *
     * @param uri namespace URI whose attributes are requested
     * @return mutable attribute map for the URI, or a new empty map when none are stored
     */
    public Map<String, String> getAttributes(String uri) {
        Map<String, String> attsForUri = attributes.get(uri);
        return attsForUri != null ? attsForUri : new HashMap<String, String>();
    }

    /**
     * Returns the value of an attribute identified by namespace URI and local name.
     *
     * @param uri namespace URI used to identify the attribute
     * @param attName attribute local name
     * @return attribute value, or {@code null} when the URI or attribute is not present
     */
    public String getAttribute(String uri, String attName) {
        Map<String, String> attsForUri = attributes.get(uri);
        return attsForUri != null ? attsForUri.get(attName) : null;
    }

    /**
     * Returns the value of an attribute in this node's own namespace URI.
     *
     * @param attName attribute local name
     * @return attribute value, or {@code null} when the attribute is not present
     */
    public String getAttribute(String attName) {
        return getAttribute(uri, attName);
    }

    /**
     * Adds a child node to this node and flushes any text currently buffered before it.
     *
     * <p>The child is indexed by its local name and namespace URI and appended to the
     * ordered content list. A child constructed with this node as its parent is already
     * registered and should not be added a second time.</p>
     *
     * @param elementNode child node to append
     */
    public void addElement(XmlNode elementNode) {
        flushText();

        ElementName elementName = new ElementName(elementNode.getName(), elementNode.getUri());

        ArrayList<XmlNode> subnodes = elements.get(elementName);
        if (subnodes == null) {
            subnodes = new ArrayList<XmlNode>();
            elements.put(elementName, subnodes);
        }
        subnodes.add(elementNode);

        elementList.add(elementNode);
    }

    /**
     * Appends text to the node's pending text buffer.
     *
     * <p>The text is not added to the ordered content list or {@link #getText()} until
     * {@link #flushText()} is called. Adding a child node also flushes pending text.</p>
     *
     * @param value text fragment to buffer
     */
    public void addElement(String value) {
        tmpBuf.append(value);
    }

    /**
     * Moves pending text into the ordered content list and accumulated text value.
     *
     * <p>The buffer is split at carriage-return and line-feed characters. Each resulting
     * fragment is trimmed; empty fragments are discarded. Retained fragments are added
     * individually to the ordered content list and joined with line feeds in the text
     * buffer. This method is package-private for parser and tree-building code.</p>
     */
    void flushText() {
        String value = tmpBuf.toString();
        if (!"".equals(value)) {
            StringTokenizer tokenizer = new StringTokenizer(value, "\n\r");
            while (tokenizer.hasMoreTokens()) {
                String token = tokenizer.nextToken().trim();
                if (token.length() != 0) {
                    elementList.add(token);
                    if (textBuff.length() > 0) {
                        textBuff.append('\n');
                    }
                    textBuff.append(token);
                }
            }
            tmpBuf.delete(0, tmpBuf.length());
        }
    }

    /**
     * Returns the first child node indexed by the supplied local-name/namespace pair.
     *
     * @param elementName child element name and namespace URI to look up
     * @return first matching child node, or {@code null} when no match exists
     */
    public XmlNode getFirstSubnode(ElementName elementName) {
        ArrayList<XmlNode> xmlNodes = elements.get(elementName);
        return xmlNodes != null && xmlNodes.size() > 0 ? xmlNodes.get(0) : null;
    }

    /**
     * Returns the child nodes indexed by the supplied local-name/namespace pair.
     *
     * <p>The returned list is a copy; changing it does not change this node's child index.</p>
     *
     * @param elementName child element name and namespace URI to look up
     * @return a mutable copy of the matching child-node list, or an empty list when no match exists
     */
    public List<XmlNode> getSubnodes(ElementName elementName) {
        ArrayList<XmlNode> nodes = elements.get(elementName);
        return nodes == null ? new ArrayList<XmlNode>() : new ArrayList<XmlNode>(nodes);
    }

    /**
     * Returns the ordered content list containing child nodes and flushed text fragments.
     *
     * <p>This is the mutable backing list. Pending text is absent until flushed.</p>
     *
     * @return mutable ordered content list
     */
    public List<Serializable> getElementList() {
        return elementList;
    }

    /**
     * Sets the source line and column associated with this node.
     *
     * @param lineNumber source line number to store
     * @param columnNumber source column number to store
     */
    public void setLocation(int lineNumber, int columnNumber) {
        this.lineNumber = lineNumber;
        this.columnNumber = columnNumber;
    }

    /**
     * Returns the source line number stored for this node.
     *
     * @return stored source line number, or {@code 0} if no location was set
     */
    public int getLineNumber() {
        return lineNumber;
    }

    /**
     * Returns the source column number stored for this node.
     *
     * @return stored source column number, or {@code 0} if no location was set
     */
    public int getColumnNumber() {
        return columnNumber;
    }

    /**
     * Flushes pending text before serialization so the serialized tree is complete.
     * The private serialization hooks preserve the legacy computed serialVersionUID.
     */
    private void writeObject(ObjectOutputStream output) throws IOException {
        flushText();
        output.defaultWriteObject();
    }

    /**
     * Restores the transient text buffer after deserialization.
     */
    private void readObject(ObjectInputStream input) throws IOException, ClassNotFoundException {
        input.defaultReadObject();
        tmpBuf = new StringBuilder();
    }

}