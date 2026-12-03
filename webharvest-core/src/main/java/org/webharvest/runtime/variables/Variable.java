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

import java.util.Collection;
import java.util.Iterator;
import java.util.List;

/**
 * Base abstraction for values exposed by WebHarvest runtime expressions and plugins.
 *
 * <p>Concrete variables define how their wrapped value is represented as text, bytes,
 * a list, or an iterator, and whether that value is empty. The conversion methods
 * below provide the common contract used by runtime consumers.</p>
 */
public abstract class Variable {

    /**
     * Converts this variable to bytes using the concrete implementation's default character encoding.
     *
     * @return the byte representation of this variable
     */
    abstract public byte[] toBinary();

    /**
     * Converts this variable to bytes using the requested character encoding where applicable.
     *
     * @param charset character encoding name, or {@code null} to use the implementation default
     * @return the byte representation of this variable
     */
    abstract public byte[] toBinary(String charset);

    /**
     * Converts this variable to its textual representation.
     *
     * @return the textual representation of this variable
     */
    @Override
    abstract public String toString();

    /**
     * Converts this variable to text, using the requested character encoding for binary-backed values.
     *
     * @param charset character encoding name, or {@code null} to use the implementation default
     * @return the textual representation of this variable
     */
    abstract public String toString(String charset);

    /**
     * Exposes this variable as a list of variables according to the concrete implementation's conversion rules.
     *
     * @return the list representation of this variable
     */
    abstract public List<Variable> toList();

    /**
     * Determines whether this variable represents an empty value.
     *
     * @return {@code true} when the concrete implementation considers the value empty
     */
    abstract public boolean isEmpty();

    /**
     * Returns the object represented by this variable without converting it to text or bytes.
     *
     * @return the wrapped value; may be {@code null} when the implementation represents no value
     */
    abstract public Object getWrappedObject();

    /**
     * Converts this variable to a boolean. Boolean values are returned unchanged;
     * null becomes {@code false}; textual values are true only for
     * {@code "true"}, {@code "yes"}, or {@code "1"} (case-insensitive).
     *
     * @return {@code true} for a true Boolean or one of the accepted textual values; {@code false} otherwise
     */
    public boolean toBoolean() {
        Object wrappedObject = getWrappedObject();
        if (wrappedObject == null) {
            return false;
        } else if (wrappedObject instanceof Boolean) {
            return (Boolean) wrappedObject;
        } else {
            String strValue = toString().trim();
            return "true".equalsIgnoreCase(strValue) || "yes".equalsIgnoreCase(strValue) || "1".equalsIgnoreCase(strValue);
        }
    }

    /**
     * Converts this variable to an integer value. A null wrapped value becomes {@code 0};
     * numbers and booleans are converted directly, while other values are parsed from trimmed text.
     *
     * @return integer value
     * @throws NumberFormatException if the textual representation is not a valid integer
     */
    public int toInt() {
        Object wrappedObject = getWrappedObject();
        if (wrappedObject == null) {
            return 0;
        } else if (wrappedObject instanceof Number) {
            return ((Number) wrappedObject).intValue();
        } else if (wrappedObject instanceof Boolean) {
            return ((Boolean) wrappedObject).booleanValue() ? 1 : 0;
        } else {
            return Integer.parseInt(toString().trim());
        }
    }

    /**
     * Converts this variable to a long value. A null wrapped value becomes {@code 0L};
     * numbers and booleans are converted directly, while other values are parsed from trimmed text.
     *
     * @return long value
     * @throws NumberFormatException if the textual representation is not a valid long
     */
    public long toLong() {
        Object wrappedObject = getWrappedObject();
        if (wrappedObject == null) {
            return 0L;
        } else if (wrappedObject instanceof Number) {
            return ((Number) wrappedObject).longValue();
        } else if (wrappedObject instanceof Boolean) {
            return ((Boolean) wrappedObject).booleanValue() ? 1L : 0L;
        } else {
            return Long.parseLong(toString().trim());
        }
    }

    /**
     * Converts this variable to a double value. A null wrapped value becomes {@code 0.0};
     * numbers and booleans are converted directly, while other values are parsed from trimmed text.
     *
     * @return double value
     * @throws NumberFormatException if the textual representation is not a valid double
     */
    public double toDouble() {
        Object wrappedObject = getWrappedObject();
        if (wrappedObject == null) {
            return 0d;
        } else if (wrappedObject instanceof Number) {
            return ((Number) wrappedObject).doubleValue();
        } else if (wrappedObject instanceof Boolean) {
            return ((Boolean) wrappedObject).booleanValue() ? 1d : 0d;
        } else {
            return Double.parseDouble(toString().trim());
        }
    }

    /**
     * Converts the wrapped value to an object array. Null becomes an empty array, an existing
     * {@code Object[]} is returned unchanged, a {@link Collection} is copied to an array, and
     * any other wrapped object becomes a single-element array.
     *
     * @return array representation of the wrapped value
     */
    public Object[] toArray() {
        Object wrappedObject = getWrappedObject();
        if (wrappedObject == null) {
            return new Object[]{};
        } else if (wrappedObject instanceof Object[]) {
            return (Object[]) wrappedObject;
        } else if (wrappedObject instanceof Collection) {
            final Collection collection = (Collection) wrappedObject;
            return collection.toArray(new Object[collection.size()]);
        } else {
            return new Object[]{wrappedObject};
        }
    }

    /**
     * Exposes this variable as an iterator over its variable elements.
     *
     * @return an iterator over the elements represented by this variable
     */
    public abstract Iterator toIterator();
}