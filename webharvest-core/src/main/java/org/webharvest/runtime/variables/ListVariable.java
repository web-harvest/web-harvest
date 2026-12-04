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
package org.webharvest.runtime.variables;

import org.apache.commons.io.output.ByteArrayOutputStream;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Iterator;
import java.util.List;

/**
 * A variable backed by an ordered list of other variables.
 *
 * <p>The default string representation joins non-empty element values with line feeds.
 * The list accessors and iterators expose the backing list; mutating it directly does not
 * invalidate the cached string representation. Use {@link #addVariable(Variable)} for
 * cache-aware additions.</p>
 */
public class ListVariable extends Variable implements Iterable {

    private List<Variable> list;

    private String cachedStringRepresentation = null;

    /** Creates an empty list variable. */
    public ListVariable() {
        this.list = new ArrayList<Variable>();
    }

    /**
     * Creates a list variable from the supplied values.
     * Existing {@link Variable} instances are retained; other values are wrapped in
     * {@link NodeVariable}. Empty values are omitted, and a {@code null} iterable is treated as empty.
     *
     * @param list source values to wrap
     */
    public ListVariable(Iterable list) {
        this.list = new ArrayList<Variable>();

        if (list != null) {
            for (Object object : list) {
                final Variable var = (object instanceof Variable) ? (Variable) object : new NodeVariable(object);
                if (!var.isEmpty()) {
                    this.list.add(var);
                }
            }
        }
    }

    /**
     * Returns the non-empty element values joined with line-feed characters.
     * The computed representation is cached until {@link #addVariable(Variable)} is called.
     *
     * @return joined string representation of the list
     */
    public String toString() {
        if (cachedStringRepresentation == null) {
            StringBuilder buffer = new StringBuilder();
            for (Variable var : list) {
                final String value = var.toString();
                if (value.length() != 0) {
                    if (buffer.length() != 0) {
                        buffer.append('\n');
                    }
                    buffer.append(value);
                }
            }
            cachedStringRepresentation = buffer.toString();
        }
        return cachedStringRepresentation;
    }

    /**
     * Returns the non-empty element values joined with the supplied delimiter.
     * Each element is converted using the requested charset.
     *
     * @param charset charset used when converting each element
     * @param delimiter separator inserted between non-empty element values
     * @return joined string representation of the list
     */
    public String toString(String charset, String delimiter) {
        final StringBuilder buffer = new StringBuilder();
        for (Variable var : list) {
            final String value = var.toString(charset);
            if (value.length() != 0) {
                if (buffer.length() != 0) {
                    buffer.append(delimiter);
                }
                buffer.append(value);
            }
        }
        return buffer.toString();
    }

    /**
     * Returns the non-empty element values joined with line feeds using the requested charset.
     *
     * @param charset charset used when converting each element
     * @return joined string representation of the list
     */
    public String toString(String charset) {
        return toString(charset, "\n");
    }

    /**
     * Concatenates the binary representation of each element without adding separators.
     * A {@code null} charset delegates to each element's default binary conversion.
     *
     * @param charset charset used for elements that support charset-specific conversion,
     *                or {@code null} for their default conversion
     * @return concatenated element bytes
     */
    public byte[] toBinary(String charset) {
        final ByteArrayOutputStream baos = new ByteArrayOutputStream();
        for (Variable currVar : list) {
            byte[] curr = (charset == null ? currVar.toBinary() : currVar.toBinary(charset));
            if (curr == null) {
                continue;
            }
            baos.write(curr);
        }
        return baos.toByteArray();
    }

    /**
     * Concatenates the binary representation of each element using its default conversion.
     * No separator is inserted between elements.
     *
     * @return concatenated element bytes
     */
    public byte[] toBinary() {
        return toBinary(null);
    }

    /**
     * Returns the mutable backing list of variables.
     * Direct modifications do not invalidate the cached string representation.
     *
     * @return backing list
     */
    public List<Variable> toList() {
        return list;
    }

    /**
     * Reports whether every variable in the list has an empty value.
     *
     * @return {@code true} when the list is empty or all contained variables are empty
     */
    public boolean isEmpty() {
        for (Variable var : list) {
            if (!var.isEmpty()) {
                return false;
            }
        }
        return true;
    }

    /**
     * Adds a variable and invalidates the cached string representation.
     * A nested {@link ListVariable} is flattened into this list; {@code null} is stored as
     * {@link EmptyVariable#INSTANCE}.
     *
     * @param variable variable to append, or {@code null} to append an empty value
     */
    public void addVariable(Variable variable) {
        // in order string value needs to be recached
        cachedStringRepresentation = null;

        if (variable instanceof ListVariable) {
            list.addAll(((ListVariable) variable).getList());
        } else {
            list.add(variable == null ? EmptyVariable.INSTANCE : variable);
        }
    }

    /**
     * Returns the mutable backing collection of variables.
     * Direct modifications do not invalidate the cached string representation.
     *
     * @return backing collection
     */
    public Collection<Variable> getList() {
        return this.list;
    }

    /**
     * Checks whether an element has the same string representation as the supplied object.
     *
     * @param item object whose string representation is searched for
     * @return {@code true} if an element has the same string representation
     * @throws NullPointerException if {@code item} is {@code null}
     */
    public boolean contains(Object item) {
        final String itemAsString = item.toString();
        for (Variable currVar : list) {
            if (currVar != null && currVar.toString().equals(itemAsString)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Returns the mutable backing list as the wrapped object.
     * Direct modifications do not invalidate the cached string representation.
     *
     * @return backing list
     */
    public Object getWrappedObject() {
        return this.list;
    }

    /** {@inheritDoc} */
    @Override public Iterator toIterator() {
        return list.iterator();
    }

    /**
     * Returns the variable at the specified zero-based position.
     *
     * @param index zero-based element position
     * @return variable at {@code index}
     * @throws IndexOutOfBoundsException if {@code index} is outside the list bounds
     */
    public Variable get(int index) {
        return list.get(index);
    }

    /** {@inheritDoc} */
    @Override
    public Iterator iterator() {
        return list.iterator();
    }
}