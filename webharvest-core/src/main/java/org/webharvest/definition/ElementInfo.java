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

import java.util.*;

import org.webharvest.WHConstants;
import org.webharvest.utils.CommonUtil;

/**
 * Describes the suggested tags, attributes and related metadata for one configuration element.
 *
 * <p>The descriptor parses the legacy comma-separated tag and attribute declarations supplied
 * to its constructor. Returned sets and the dependent-processor array are the live backing
 * collections, not defensive copies.</p>
 *
 * @author Vladimir Nikic
 * @since 2.1.0
 */
public class ElementInfo {

    // properties containing suggested attribute values

    private String name;
    // private Class<? extends IElementDef> definitionClass;
    // private Class<? extends Processor> processorClass;
    private String validTags;

    private Set<String> tagsSet = new TreeSet<String>();
    private Set<String> requiredTagsSet = new TreeSet<String>();
    private Set<String> attsSet = new TreeSet<String>();
    private Set<String> requiredAttsSet = new TreeSet<String>();

    private Map<String, String[]> attValues = new HashMap<String, String[]>();

    // denotes any attribute belonging to specif namespace
    private Set<String> nsAttsSet = new TreeSet<String>();

    private boolean allTagsAllowed;

    private boolean isInternal;

    private Class[] dependantProcessors;

    /**
     * Creates element metadata from the legacy tag and attribute declaration strings.
     * Tag and attribute names are normalized to lower case. A leading {@code !} marks a
     * required tag or attribute; {@code p:*} and {@code v:*} declare parameter and variable
     * namespace attributes. Attribute value alternatives may be written in parentheses and
     * separated by semicolons.
     *
     * <p>The definition and processor class arguments are retained for source compatibility;
     * their former fields were removed in v2.2.x. The dependent-processor array is retained
     * directly and is not copied.</p>
     *
     * @param name element name used when rendering its template
     * @param definitionClass legacy definition class argument; currently ignored
     * @param processorClass legacy processor class argument; currently ignored
     * @param validTags comma-separated allowed tags, with {@code null} meaning all tags allowed
     * @param validAtts comma-separated attribute declarations, or {@code null} for no declarations
     * @param isInternal whether the element is internal to Web-Harvest
     * @param dependantProcessors processor classes associated with this element; retained by reference
     */
    public ElementInfo(String name,
                       Class definitionClass,  // v2.2.x: type removed (IElementDef deleted)
                       Class processorClass,  // v2.2.x: type removed (Processor deleted)
                       String validTags, String validAtts,
                       final boolean isInternal,
                       final Class[] dependantProcessors) {
        this.name = name;
        // v2.2.x: definitionClass field removed
        // this.definitionClass = definitionClass;
        // v2.2.x: processorClass field removed
        // this.processorClass = processorClass;
        this.validTags = validTags;

        this.allTagsAllowed = validTags == null;

        if (validTags != null) {
            StringTokenizer tokenizer = new StringTokenizer(validTags, ",");
            while (tokenizer.hasMoreTokens()) {
                String token = tokenizer.nextToken().toLowerCase();
                if (token.startsWith("!")) {
                    token = token.substring(1);
                    this.requiredTagsSet.add(token);
                }
                this.tagsSet.add(token);
            }
        }

        if (validAtts != null) {
            StringTokenizer tokenizer = new StringTokenizer(validAtts, ",");
            while (tokenizer.hasMoreTokens()) {
                String token = tokenizer.nextToken().toLowerCase();
                if ("p:*".equals(token)) {
                    nsAttsSet.add(WHConstants.XMLNS_PARAM);
                } else if ("v:*".equals(token)) {
                    nsAttsSet.add(WHConstants.XMLNS_VAR);
                } else {
                    boolean required = false;
                    if (token.startsWith("!")) {
                        token = token.substring(1);
                        required = true;
                    }
                    // check if attribute name is followed by possible values in brackets: attname(value1;value2;...;valueN)
                    int openBracketIndex = token.indexOf('(');
                    if (openBracketIndex > 0) {
                        int closedBracketIndex = token.indexOf(')', openBracketIndex + 1);
                        if (closedBracketIndex > openBracketIndex) {
                            String[] attValuesArray = CommonUtil.tokenize(token.substring(openBracketIndex + 1, closedBracketIndex), ";");
                            token = token.substring(0, openBracketIndex);
                            attValues.put(token, attValuesArray);
                        }
                    }
                    if (required) {
                        this.requiredAttsSet.add(token);
                    }
                }
                this.attsSet.add(token);
            }
        }

        this.isInternal = isInternal;
        this.dependantProcessors = dependantProcessors;
    }

    /**
     * @param onlyRequiredAtts only required attributes
     * @return Template with allowed attributes.
     */
    /**
     * Builds an XML element template containing either all declared attributes or only required ones.
     *
     * @param onlyRequiredAtts {@code true} to include only required attributes; {@code false} to include all declared attributes
     * @return template string for this element, including its closing tag or self-closing form
     */
    public String getTemplate(boolean onlyRequiredAtts) {
        StringBuilder result = new StringBuilder().append("<{0}").append(this.name);

        for (String att : (onlyRequiredAtts ? this.requiredAttsSet : this.attsSet)) {
            result.append(' ').append(att).append("=\"\"");
        }

        // if no valid subtags
        if (this.validTags != null && "".equals(this.validTags.trim())) {
            result.append("/>");
        } else {
            result.append("></{0}").append(name).append('>');
        }

        return result.toString();
    }

    /**
     * Returns the legacy definition class slot.
     *
     * @return always {@code null}; the definition-class field was removed in v2.2.x
     */
    public Class getDefinitionClass() {  // v2.2.x: type removed (IElementDef deleted)
        return null;  // v2.2.x: field removed
    }

    /**
     * Returns the legacy processor class slot.
     *
     * @return always {@code null}; the processor-class field was removed in v2.2.x
     */
    public Class getProcessorClass() {  // v2.2.x: type removed (Processor deleted)
        return null;  // v2.2.x: field removed
    }

    /**
     * Returns the configuration element name.
     *
     * @return element name supplied to the constructor
     */
    public String getName() {
        return name;
    }

    /**
     * Returns the set of declared allowed tag names.
     *
     * @return live mutable set of allowed tag names
     */
    public Set<String> getTagsSet() {
        return tagsSet;
    }

    /**
     * Returns the set of declared attribute names.
     *
     * @return live mutable set of attribute names
     */
    public Set<String> getAttsSet() {
        return attsSet;
    }

    /**
     * Returns the allowed value alternatives declared for an attribute, if any.
     *
     * @param attName attribute name to look up
     * @return the stored alternatives array, or {@code null} when no alternatives were declared
     */
    public String[] getAttValues(String attName) {
        return attValues.get(attName);
    }

    /**
     * Returns the set of attributes marked as required.
     *
     * @return live mutable set of required attribute names
     */
    public Set<String> getRequiredAttsSet() {
        return requiredAttsSet;
    }

    /**
     * Returns the set of namespace-qualified attribute groups declared for this element.
     *
     * @return live mutable set containing the parameter and/or variable namespace markers
     */
    public Set<String> getNsAttsSet() {
        return nsAttsSet;
    }

    /**
     * Returns the set of tag names marked as required.
     *
     * @return live mutable set of required tag names
     */
    public Set<String> getRequiredTagsSet() {
        return requiredTagsSet;
    }

    /**
     * Indicates whether the declaration allows every child tag.
     *
     * @return {@code true} when {@code validTags} was {@code null}; otherwise {@code false}
     */
    public boolean areAllTagsAllowed() {
        return allTagsAllowed;
    }

    /**
     * Indicates whether this element is marked as an internal Web-Harvest element.
     *
     * @return {@code true} when the element is internal; otherwise {@code false}
     */
    public boolean isInternal() {
        return isInternal;
    }

    /**
     * Returns the processor classes associated with this element.
     *
     * @return the original dependent-processor array retained by this descriptor, or {@code null}
     */
    public Class[] getDependantProcessors() {
        return dependantProcessors;
    }

}